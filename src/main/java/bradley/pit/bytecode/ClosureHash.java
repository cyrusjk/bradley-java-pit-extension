/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.bytecode;

import java.nio.charset.StandardCharsets;
import java.lang.reflect.Array;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.Handle;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/**
 * Computes a method's closure-aware content hash (P6.2): the enclosing method's canonical
 * instruction stream folded with the transitive content of everything it references. A change to a
 * referenced project method, or to a referenced dependency jar's bytes, changes the hash; a change
 * to an unreferenced method or an uninstantiated subtype does not.
 *
 * <p>The walk is bounded. Project classes are resolved through {@code projectClasses} and walked at
 * method granularity (recursively, so a transitive callee change propagates). Dependency classes are
 * resolved through {@code jarHash} and contribute their jar's content hash as a leaf — the walk does
 * not recurse into a jar's own transitive dependencies. Virtual dispatch is resolved with Class
 * Hierarchy Analysis by default (a call folds in every subtype, instantiated or not — sound against
 * dependency injection and reflection); an {@link RtaPolicy} opts specific types into Rapid Type
 * Analysis (fold only {@code new}-ed subtypes). Cycles are collapsed into strongly-connected
 * components so any member's change invalidates every member symmetrically, and the result is
 * order-independent.
 */
public final class ClosureHash {

    private ClosureHash() {}

    private static String toDotted(String internal) {
        return internal.replace('/', '.');
    }

    /**
     * Computes the closure-aware content hash of a method.
     *
     * @param projectClasses resolves a project class name to its class bytes; returns {@code null}
     *     for any name that is not a project class (a dependency or unresolvable)
     * @param jarHash resolves a dependency class name to the content hash of the jar that contains
     *     it; returns {@code null} for any name it cannot place
     * @param projectClassNames the dotted names of every project class, used to enumerate a
     *     receiver's subtypes when a virtual call's concrete type is opaque (CHA fallback)
     * @param className the enclosing class of the method to hash (a project class)
     * @param methodName the method's name
     * @param methodDesc the method's descriptor
     * @return the closure-aware content hash of the method
     */
    public static String compute(
            Function<String, byte[]> projectClasses,
            Function<String, String> jarHash,
            Set<String> projectClassNames,
            String className,
            String methodName,
            String methodDesc) {
        return compute(projectClasses, jarHash, projectClassNames, RtaPolicy.cha(),
                className, methodName, methodDesc);
    }

    /**
     * Computes the closure-aware content hash of a method, resolving virtual dispatch per
     * {@code rtaPolicy} (CHA by default; RTA where the policy asserts closed-world).
     */
    public static String compute(
            Function<String, byte[]> projectClasses,
            Function<String, String> jarHash,
            Set<String> projectClassNames,
            RtaPolicy rtaPolicy,
            String className,
            String methodName,
            String methodDesc) {
        return new Walker(projectClasses, jarHash, projectClassNames, rtaPolicy)
                .hashOf(new MethodKey(className, methodName, methodDesc));
    }

    /**
     * Computes the closure-aware content hash of a whole class: the hash of the sorted set of its
     * methods' closure hashes. Used for the test fingerprint (P6.3), where a test class's content is
     * every method folded with the fixtures and helpers it references. A change to any method — or
     * to anything any method references — changes the class hash.
     */
    public static String computeClass(
            Function<String, byte[]> projectClasses,
            Function<String, String> jarHash,
            Set<String> projectClassNames,
            RtaPolicy rtaPolicy,
            String className) {
        byte[] bytes = projectClasses.apply(className);
        if (null == bytes) {
            throw new IllegalStateException("no class bytes for " + className);
        }
        List<String> methodHashes = new ArrayList<>();
        new ClassReader(bytes)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public MethodVisitor visitMethod(
                                    int access, String name, String desc, String signature,
                                    String[] exceptions) {
                                methodHashes.add(compute(projectClasses, jarHash, projectClassNames,
                                        rtaPolicy, className, name, desc));
                                return null;
                            }
                        },
                        ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        Collections.sort(methodHashes);
        return sha256(String.join("\n", methodHashes));
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16))
                        .append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /** Walks a method's reference closure and hashes it, order-independently and cycle-safely. */
    private static final class Walker {

        private static final String CLINIT_NAME = "<clinit>";
        private static final String VOID_DESC = "()V";

        private final Function<String, byte[]> projectClasses;
        private final Function<String, String> jarHash;
        private final Set<String> projectClassNames;
        private final RtaPolicy rtaPolicy;

        /** Per-walk nonce for unresolvable dependencies: forces a re-run instead of a stale reuse. */
        private final String unresolvedNonce;

        private final Map<MethodKey, NodeInfo> info = new HashMap<>();
        private final Set<MethodKey> nodes = new HashSet<>();
        private final Set<String> instantiatedTypes = new HashSet<>();
        private final Map<MethodKey, Set<MethodKey>> edges = new HashMap<>();
        private final Map<String, Set<String>> subtypeCache = new HashMap<>();
        // Parsed per-class metadata, cached for the walk: avoids re-reading/re-parsing the same
        // class bytes for every subtype/declaring-class query.
        private final Map<String, ClassInfo> classInfos = new HashMap<>();
        private final Map<String, Set<String>> supertypeCache = new HashMap<>();
        private final Map<String, Boolean> projectNames = new HashMap<>();

        // Tarjan state, reset per hashOf() call.
        private int index;
        private final Deque<MethodKey> stack = new ArrayDeque<>();
        private final Map<MethodKey, Integer> indexOf = new HashMap<>();
        private final Map<MethodKey, Integer> lowlink = new HashMap<>();
        private final Map<MethodKey, Boolean> onStack = new HashMap<>();
        private final List<List<MethodKey>> sccs = new ArrayList<>();

        Walker(Function<String, byte[]> projectClasses, Function<String, String> jarHash,
                Set<String> projectClassNames, RtaPolicy rtaPolicy) {
            this.projectClasses = projectClasses;
            this.jarHash = jarHash;
            this.projectClassNames = projectClassNames;
            this.rtaPolicy = rtaPolicy;
            this.unresolvedNonce = java.util.UUID.randomUUID().toString();
        }

        String hashOf(MethodKey root) {
            buildGraph(root);
            strongConnectAll();
            Map<MethodKey, String> content = new HashMap<>();
            for (List<MethodKey> scc : sccs) {
                String sccContent = contentOf(scc, content);
                for (MethodKey member : scc) {
                    content.put(member, sccContent);
                }
            }
            return content.get(root);
        }

        /**
         * Discovers every reachable project method and every {@code new}-ed type, iterating to a
         * fixpoint so a type instantiated in a late-discovered method still informs earlier virtual
         * calls. Edges (and therefore the {@code new}-type set) only grow, so this terminates.
         */
        private void buildGraph(MethodKey root) {
            nodes.add(root);
            boolean changed = true;
            while (changed) {
                changed = false;
                Deque<MethodKey> worklist = new ArrayDeque<>(nodes);
                Set<MethodKey> seen = new HashSet<>();
                while (!worklist.isEmpty()) {
                    MethodKey key = worklist.pop();
                    if (!seen.add(key)) {
                        continue;
                    }
                    NodeInfo node = infoFor(key);
                    for (String type : node.newTypes) {
                        if (instantiatedTypes.add(type)) {
                            changed = true;
                        }
                    }
                    for (Reference ref : node.references) {
                        for (MethodKey target : projectTargets(ref)) {
                            if (nodes.add(target)) {
                                changed = true;
                                worklist.add(target);
                            }
                            edges.computeIfAbsent(key, k -> new HashSet<>()).add(target);
                        }
                    }
                }
            }
        }

        /** The declared target plus, for virtual calls, every subtype's method (CHA edges: all are
         * walked so their {@code new} sites and content are known; the RTA-vs-CHA choice is made in
         * {@link #addContributions} after the fixpoint). Field references fold in the owner's
         * {@code <clinit>}. */
        private List<MethodKey> projectTargets(Reference ref) {
            List<MethodKey> targets = new ArrayList<>();
            if (isProject(ref.owner)) {
                if (isField(ref.opcode)) {
                    if (declaresClinit(ref.owner)) {
                        targets.add(clinitKey(ref.owner));
                    }
                } else {
                    // Resolve where the method is actually declared: an inherited (non-overridden)
                    // call such as Enum.name() or Object.toString() is NOT declared on ref.owner, so
                    // a bare MethodKey(ref.owner, ...) would fail "method not found". The declaring
                    // class may be a project supertype (fold it), or a JDK/dependency supertype
                    // (folded — or skipped — in addContributions, not walked here).
                    String declaringClass = findDeclaringClass(ref.owner, ref.name, ref.desc);
                    if (declaringClass != null) {
                        targets.add(new MethodKey(declaringClass, ref.name, ref.desc));
                    }
                    // JLS 12.4.1: invoking a static method, or constructing (new → <init>), triggers
                    // the owner's class initialisation, so a <clinit> side effect must invalidate too —
                    // not only a field reference. Folding it for every such call is sound (the class
                    // is always initialised) and costs nothing when the owner declares no <clinit>.
                    if (declaresClinit(ref.owner)
                            && (ref.opcode == Opcodes.INVOKESTATIC || "<init>".equals(ref.name))) {
                        targets.add(clinitKey(ref.owner));
                    }
                    if (isVirtual(ref.opcode)) {
                        for (String type : allSubtypes(ref.owner)) {
                            if (!type.equals(ref.owner)) {
                                String declaring = findDeclaringClass(type, ref.name, ref.desc);
                                if (declaring != null) {
                                    targets.add(new MethodKey(declaring, ref.name, ref.desc));
                                }
                            }
                        }
                    }
                }
            } else if (!isJdk(ref.owner) && isVirtual(ref.opcode)) {
                // A virtual call declared on a dependency type still dispatches to project subtypes
                // (a project class implementing a library interface); discover them so their content
                // is computed and folded, matching the dependency-owner branch of addContributions.
                for (String type : allSubtypes(ref.owner)) {
                    String declaring = findDeclaringClass(type, ref.name, ref.desc);
                    if (declaring != null) {
                        targets.add(new MethodKey(declaring, ref.name, ref.desc));
                    }
                }
            }
            return targets;
        }

        /**
         * Hashes one strongly-connected component: its members' streams plus every reference that
         * leaves the component. Members of the same cycle therefore share one content hash, so a
         * change to any member invalidates every member (and their callers) symmetrically.
         */
        private String contentOf(List<MethodKey> scc, Map<MethodKey, String> content) {
            Set<MethodKey> members = new HashSet<>(scc);
            List<String> parts = new ArrayList<>();
            for (MethodKey member : scc) {
                parts.add("S:" + infoFor(member).stream);
                parts.add("A:" + infoFor(member).annotations);
            }
            for (MethodKey member : scc) {
                for (Reference ref : infoFor(member).references) {
                    addContributions(ref, members, content, parts);
                }
            }
            Collections.sort(parts);
            return sha256(String.join("\n", parts));
        }

        private void addContributions(
                Reference ref, Set<MethodKey> members, Map<MethodKey, String> content, List<String> parts) {
            if (isProject(ref.owner)) {
                if (isField(ref.opcode)) {
                    if (declaresClinit(ref.owner)) {
                        addMethod(clinitKey(ref.owner), members, content, parts);
                    }
                    return;
                }
                String declaringClass = findDeclaringClass(ref.owner, ref.name, ref.desc);
                if (declaringClass != null) {
                    addMethod(new MethodKey(declaringClass, ref.name, ref.desc), members, content, parts);
                } else {
                    // Inherited from a non-project supertype: a JDK method (Enum.name,
                    // Object.toString) contributes nothing (I7); a dependency base contributes its
                    // jar hash, so an impl change in the base still invalidates.
                    String dep = dependencySupertype(ref.owner);
                    if (dep != null) {
                        addDependencyJar(dep, parts);
                    }
                }
                if (declaresClinit(ref.owner)
                        && (ref.opcode == Opcodes.INVOKESTATIC || "<init>".equals(ref.name))) {
                    addMethod(clinitKey(ref.owner), members, content, parts);
                }
                if (isVirtual(ref.opcode)) {
                    foldVirtualSubtypes(ref, members, content, parts);
                }
            } else if (!isJdk(ref.owner)) {
                addDependencyJar(ref.owner, parts);
                // A virtual call declared on a dependency type can still dispatch to a project
                // subtype (a project class implementing a library interface or extending a library
                // base); fold every project subtype so a change to its override invalidates this
                // caller (Invariant 1). The dependency's own subtypes stay leaves via its jar hash.
                if (isVirtual(ref.opcode)) {
                    foldVirtualSubtypes(ref, members, content, parts);
                }
            }
            // A JDK reference (java./javax./jdk./sun.) contributes nothing and is never an error (I7).
        }

        /** Folds every resolved subtype of a virtual call's declared type (CHA default, RTA when the
         * type is RTA-safe): each subtype's override of {@code ref} plus any dependency supertype it
         * extends. */
        private void foldVirtualSubtypes(
                Reference ref, Set<MethodKey> members, Map<MethodKey, String> content, List<String> parts) {
            Set<String> all = allSubtypes(ref.owner);
            Set<String> resolved;
            if (rtaPolicy.isRtaSafe(ref.owner)) {
                // RTA: only the instantiated subtypes (the type is asserted closed-world).
                resolved = new HashSet<>();
                for (String type : all) {
                    if (instantiatedTypes.contains(type)) {
                        resolved.add(type);
                    }
                }
            } else {
                // CHA default: every subtype, instantiated or not — sound against DI and
                // reflection, where a receiver may be an impl with no static `new`.
                resolved = all;
            }
            for (String type : resolved) {
                if (!type.equals(ref.owner)) {
                    String declaring = findDeclaringClass(type, ref.name, ref.desc);
                    if (declaring != null) {
                        addMethod(new MethodKey(declaring, ref.name, ref.desc), members, content, parts);
                    }
                    // The concrete impl may live in a dependency supertype (a project class
                    // extending a dependency base): fold that dependency's jar so a change to it
                    // invalidates (Invariant 1).
                    String dep = dependencySupertype(type);
                    if (dep != null) {
                        addDependencyJar(dep, parts);
                    }
                }
            }
        }

        private void addMethod(
                MethodKey target, Set<MethodKey> members, Map<MethodKey, String> content, List<String> parts) {
            if (members.contains(target)) {
                return; // internal edge: the member's own stream already carries this content
            }
            parts.add("M:" + content.get(target));
        }

        private NodeInfo infoFor(MethodKey key) {
            return info.computeIfAbsent(key, this::extract);
        }

        private NodeInfo extract(MethodKey key) {
            byte[] bytes = projectClasses.apply(key.className);
            if (null == bytes) {
                throw new IllegalStateException("no class bytes for " + key.className);
            }
            String stream = InstructionStream.extract(bytes, key.methodName, key.methodDesc);
            RefCollector collector = new RefCollector();
            new ClassReader(bytes)
                    .accept(
                            new ClassVisitor(Opcodes.ASM9) {
                                @Override
                                public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                                    // Class-level annotations are part of a method's semantic context
                                    // (e.g. @RunWith on a test class) and fold into every method.
                                    return collector.annotation(desc);
                                }
                                @Override
                                public MethodVisitor visitMethod(
                                        int access, String name, String desc, String signature,
                                        String[] exceptions) {
                                    if (name.equals(key.methodName) && desc.equals(key.methodDesc)) {
                                        return collector;
                                    }
                                    return null;
                                }
                            },
                            ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return new NodeInfo(stream, collector.references, collector.newTypes,
                    collector.renderAnnotations());
        }

        private boolean isProject(String dottedName) {
            return projectNames.computeIfAbsent(
                    dottedName, name -> null != projectClasses.apply(name));
        }

        /** A class's parsed metadata: supertype, interfaces and declared method signatures. */
        private @Nullable ClassInfo classInfo(String dottedClass) {
            if (classInfos.containsKey(dottedClass)) {
                return classInfos.get(dottedClass);
            }
            byte[] bytes = projectClasses.apply(dottedClass);
            ClassInfo info = null == bytes ? null : ClassInfo.parse(bytes);
            classInfos.put(dottedClass, info);
            return info;
        }

        /** Every dotted supertype/interface of {@code dottedClass}, transitively (excluding Object). */
        private Set<String> supertypes(String dottedClass) {
            Set<String> cached = supertypeCache.get(dottedClass);
            if (null != cached) {
                return cached;
            }
            Set<String> out = new HashSet<>();
            ClassInfo info = classInfo(dottedClass);
            if (null != info) {
                if (info.dottedSuper != null && !"java.lang.Object".equals(info.dottedSuper)) {
                    out.add(info.dottedSuper);
                    out.addAll(supertypes(info.dottedSuper));
                }
                for (String itf : info.dottedInterfaces) {
                    out.add(itf);
                    out.addAll(supertypes(itf));
                }
            }
            supertypeCache.put(dottedClass, out);
            return out;
        }

        /** Every project class that is a subtype of {@code dottedOwner} (cached per owner). */
        private Set<String> allSubtypes(String dottedOwner) {
            return subtypeCache.computeIfAbsent(dottedOwner, owner -> {
                Set<String> subtypes = new HashSet<>();
                for (String candidate : projectClassNames) {
                    if (isSubtype(candidate, owner)) {
                        subtypes.add(candidate);
                    }
                }
                return subtypes;
            });
        }

        /** The {@code <clinit>()V} method key for {@code dottedOwner}. */
        private static MethodKey clinitKey(String dottedOwner) {
            return new MethodKey(dottedOwner, CLINIT_NAME, VOID_DESC);
        }

        /** Whether a project owner declares a {@code <clinit>()V} (a static field's initialiser). */
        private boolean declaresClinit(String dottedOwner) {
            ClassInfo info = classInfo(dottedOwner);
            return null != info && info.declares(CLINIT_NAME, VOID_DESC);
        }

        private boolean isSubtype(String dottedClass, String dottedTarget) {
            return dottedClass.equals(dottedTarget) || supertypes(dottedClass).contains(dottedTarget);
        }

        /** The dotted class that declares {@code name}{@code desc} walking up from {@code dottedClass}. */
        private String findDeclaringClass(String dottedClass, String name, String desc) {
            ClassInfo info = classInfo(dottedClass);
            if (null == info) {
                return null;
            }
            if (info.declares(name, desc)) {
                return dottedClass;
            }
            if (info.dottedSuper != null && !"java.lang.Object".equals(info.dottedSuper)) {
                String found = findDeclaringClass(info.dottedSuper, name, desc);
                if (found != null) {
                    return found;
                }
            }
            for (String itf : info.dottedInterfaces) {
                String found = findDeclaringClass(itf, name, desc);
                if (found != null) {
                    return found;
                }
            }
            return null;
        }

        /** The first dependency class in {@code dottedClass}'s supertype chain (a superclass or
         * interface that is not a project class and not the JDK), or null if the chain stays within
         * project/JDK classes. Used to fold a dependency jar when a project subtype's method may be
         * implemented by a dependency it extends (the walk cannot read dependency bytes). */
        private String dependencySupertype(String dottedClass) {
            ClassInfo info = classInfo(dottedClass);
            if (null == info) {
                return null;
            }
            if (info.dottedSuper != null && !"java.lang.Object".equals(info.dottedSuper)) {
                String dottedSuper = info.dottedSuper;
                if (isProject(dottedSuper)) {
                    String found = dependencySupertype(dottedSuper);
                    if (found != null) {
                        return found;
                    }
                } else if (!isJdk(dottedSuper)) {
                    return dottedSuper;
                }
            }
            for (String dottedItf : info.dottedInterfaces) {
                if (isProject(dottedItf)) {
                    String found = dependencySupertype(dottedItf);
                    if (found != null) {
                        return found;
                    }
                } else if (!isJdk(dottedItf)) {
                    return dottedItf;
                }
            }
            return null;
        }

        /** Folds a dependency's jar hash, failing loudly (never silently dropping) if unresolvable. */
        private void addDependencyJar(String dependency, List<String> parts) {
            String jar = jarHash.apply(dependency);
            if (null == jar) {
                // Unresolvable (e.g. a JDK module class under javax.*): fold a per-run nonce so the
                // mutant re-runs rather than silently reusing a stale verdict, never a crash (P6.2).
                parts.add("U:" + unresolvedNonce);
                return;
            }
            parts.add("J:" + jar);
        }

        // Tarjan's algorithm. SCCs are emitted dependencies-first (reverse topological order of the
        // condensation), so a reference's target content is always already computed.
        private void strongConnectAll() {
            for (MethodKey key : nodes) {
                if (!indexOf.containsKey(key)) {
                    strongConnect(key);
                }
            }
        }

        private void strongConnect(MethodKey key) {
            indexOf.put(key, index);
            lowlink.put(key, index);
            index++;
            stack.push(key);
            onStack.put(key, true);
            Set<MethodKey> targets = edges.getOrDefault(key, Collections.emptySet());
            for (MethodKey target : targets) {
                if (!indexOf.containsKey(target)) {
                    strongConnect(target);
                    lowlink.put(key, Math.min(lowlink.get(key), lowlink.get(target)));
                } else if (onStack.get(target)) {
                    lowlink.put(key, Math.min(lowlink.get(key), indexOf.get(target)));
                }
            }
            if (lowlink.get(key).intValue() == indexOf.get(key).intValue()) {
                List<MethodKey> scc = new ArrayList<>();
                MethodKey member;
                do {
                    member = stack.pop();
                    onStack.put(member, false);
                    scc.add(member);
                } while (!member.equals(key));
                sccs.add(scc);
            }
        }

        private static boolean isVirtual(int opcode) {
            return opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKEINTERFACE;
        }

        private static boolean isField(int opcode) {
            return opcode == Opcodes.GETFIELD
                    || opcode == Opcodes.GETSTATIC
                    || opcode == Opcodes.PUTFIELD
                    || opcode == Opcodes.PUTSTATIC;
        }

        private static boolean isJdk(String dottedName) {
            // javax.* is deliberately NOT here: it is Java EE/Jakarta (third-party), not core Java.
            // A javax.* reference resolves through jarHash like any dependency. The handful of JDK
            // classes under javax.* (javax.crypto, javax.net, javax.sql, javax.swing, javax.xml) are
            // the accepted edge — they fail to resolve and re-run rather than silently reuse.
            // Array descriptors (e.g. [L...; from an enum switch's values().clone()) are JVM
            // synthetic types: the component is folded through the value/creation reference, so
            // the array itself contributes nothing and must not leak into the random nonce.
            return dottedName.startsWith("java.")
                    || dottedName.startsWith("jdk.")
                    || dottedName.startsWith("sun.")
                    || dottedName.startsWith("[");
        }
    }

    /** A class's parsed metadata: dotted supertype, dotted interfaces and declared method keys. */
    private static final class ClassInfo {

        private final @Nullable String dottedSuper;
        private final List<String> dottedInterfaces;
        private final Set<String> methods;

        private ClassInfo(
                @Nullable String dottedSuper, List<String> dottedInterfaces, Set<String> methods) {
            this.dottedSuper = dottedSuper;
            this.dottedInterfaces = dottedInterfaces;
            this.methods = methods;
        }

        static ClassInfo parse(byte[] bytes) {
            String[] superName = new String[1];
            List<String> interfaces = new ArrayList<>();
            Set<String> methods = new HashSet<>();
            new ClassReader(bytes)
                    .accept(
                            new ClassVisitor(Opcodes.ASM9) {
                                @Override
                                public void visit(
                                        int version, int access, String name, String signature,
                                        String parent, String[] itfs) {
                                    superName[0] = parent;
                                    if (null != itfs) {
                                        for (String itf : itfs) {
                                            interfaces.add(toDotted(itf));
                                        }
                                    }
                                }

                                @Override
                                public MethodVisitor visitMethod(
                                        int access, String name, String desc, String signature,
                                        String[] exceptions) {
                                    methods.add(name + "\u0000" + desc);
                                    return null;
                                }
                            },
                            ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return new ClassInfo(
                    null == superName[0] ? null : toDotted(superName[0]), interfaces, methods);
        }

        boolean declares(String name, String desc) {
            return methods.contains(name + "\u0000" + desc);
        }
    }

    /** A method's identity: dotted class name, method name and descriptor. */
    private static final class MethodKey {

        private final String className;
        private final String methodName;
        private final String methodDesc;

        MethodKey(String className, String methodName, String methodDesc) {
            this.className = className;
            this.methodName = methodName;
            this.methodDesc = methodDesc;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof MethodKey)) {
                return false;
            }
            MethodKey that = (MethodKey) other;
            return className.equals(that.className)
                    && methodName.equals(that.methodName)
                    && methodDesc.equals(that.methodDesc);
        }

        @Override
        public int hashCode() {
            return Objects.hash(className, methodName, methodDesc);
        }
    }

    /** A method-call reference site: opcode and the (dotted) owner, name and descriptor. */
    private static final class Reference {

        private final int opcode;
        private final String owner;
        private final String name;
        private final String desc;

        Reference(int opcode, String owner, String name, String desc) {
            this.opcode = opcode;
            this.owner = owner;
            this.name = name;
            this.desc = desc;
        }
    }

    /** A method's instruction stream plus its raw references and {@code new}-ed types. */
    private static final class NodeInfo {

        private final String stream;
        private final List<Reference> references;
        private final List<String> newTypes;
        private final String annotations;

        NodeInfo(String stream, List<Reference> references, List<String> newTypes, String annotations) {
            this.stream = stream;
            this.references = references;
            this.newTypes = newTypes;
            this.annotations = annotations;
        }
    }

    /** Collects a method's call sites and {@code new} sites from its bytecode. */
    private static final class RefCollector extends MethodVisitor {

        private final List<Reference> references = new ArrayList<>();
        private final List<String> newTypes = new ArrayList<>();
        private final List<String> annotations = new ArrayList<>();

        RefCollector() {
            super(Opcodes.ASM9);
        }

        /** A class-level annotation, folded into every method's content. */
        AnnotationVisitor annotation(String desc) {
            return new AnnotationCollector(annotations, "@" + desc + ".");
        }

        @Override
        public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
            return new AnnotationCollector(annotations, "@" + desc + ".");
        }

        @Override
        public AnnotationVisitor visitParameterAnnotation(int parameter, String desc, boolean visible) {
            return new AnnotationCollector(annotations, "@" + desc + "[" + parameter + "].");
        }

        /** The canonical annotation content: sorted so it is order-independent. */
        String renderAnnotations() {
            Collections.sort(annotations);
            return String.join("\n", annotations);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
            // Constructors are folded too: `new Foo()` invokes Foo.<init>, and a constructor-body
            // change (e.g. an initial field value) must invalidate the caller (Invariant 1).
            references.add(new Reference(opcode, toDotted(owner), name, desc));
        }

        @Override
        public void visitFieldInsn(int opcode, String owner, String name, String desc) {
            references.add(new Reference(opcode, toDotted(owner), name, desc));
        }

        @Override
        public void visitInvokeDynamicInsn(String name, String desc, Handle bsm, Object... args) {
            // args[1] is the implementation Handle: the synthetic lambda method, or the method a
            // method reference points at. The LambdaMetafactory and the functional interface (both
            // JDK) are deliberately not folded (I7). A constructor reference (<init>) instantiates.
            if (args.length > 1 && args[1] instanceof Handle) {
                Handle impl = (Handle) args[1];
                String owner = toDotted(impl.getOwner());
                if ("<init>".equals(impl.getName())) {
                    newTypes.add(owner);
                } else {
                    // Honour the handle's tag: a virtual method reference (obj::method, List::size)
                    // must stay virtual so overrides are folded; forcing INVOKESTATIC loses them.
                    references.add(new Reference(handleOpcode(impl.getTag()), owner, impl.getName(), impl.getDesc()));
                }
            }
        }

        @Override
        public void visitTypeInsn(int opcode, String type) {
            if (opcode == Opcodes.NEW) {
                newTypes.add(toDotted(type));
            }
        }

        /** Maps a {@link Handle} tag to the call opcode it represents, preserving virtual-ness. */
        private static int handleOpcode(int tag) {
            switch (tag) {
                case Opcodes.H_INVOKEINTERFACE:
                    return Opcodes.INVOKEINTERFACE;
                case Opcodes.H_INVOKESPECIAL:
                    return Opcodes.INVOKESPECIAL;
                case Opcodes.H_INVOKESTATIC:
                    return Opcodes.INVOKESTATIC;
                default:
                    return Opcodes.INVOKEVIRTUAL; // H_INVOKEVIRTUAL (and defensively anything else)
            }
        }
    }

    /** Collects an annotation's members into canonical {@code name=value} strings, order-independent. */
    private static final class AnnotationCollector extends AnnotationVisitor {

        private final List<String> sink;
        private final String prefix;
        private int index;

        AnnotationCollector(List<String> sink, String prefix) {
            super(Opcodes.ASM9);
            this.sink = sink;
            this.prefix = prefix;
        }

        /** A member name, or (for array elements, which arrive with a null name) a positional key. */
        private String key(String name) {
            if (name != null) {
                return prefix + name;
            }
            String positional = prefix + index + "]";
            index++;
            return positional;
        }

        @Override
        public void visit(String name, Object value) {
            sink.add(key(name) + "=" + renderValue(value));
        }

        @Override
        public void visitEnum(String name, String desc, String value) {
            sink.add(key(name) + "=" + desc + "#" + value);
        }

        @Override
        public AnnotationVisitor visitAnnotation(String name, String desc) {
            return new AnnotationCollector(sink, key(name) + ".");
        }

        @Override
        public AnnotationVisitor visitArray(String name) {
            return new AnnotationCollector(sink, key(name) + "[");
        }

        private static String renderValue(Object value) {
            if (value instanceof Type) {
                return ((Type) value).getDescriptor();
            }
            if (value instanceof String) {
                return "\"" + value + "\"";
            }
            if (value != null && value.getClass().isArray()) {
                StringBuilder sb = new StringBuilder("[");
                int length = Array.getLength(value);
                for (int i = 0; i < length; i++) {
                    if (i > 0) {
                        sb.append(", ");
                    }
                    sb.append(renderValue(Array.get(value, i)));
                }
                return sb.append("]").toString();
            }
            return String.valueOf(value);
        }
    }
}
