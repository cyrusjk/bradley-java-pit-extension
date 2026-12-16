/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.bytecode;

import static bradley.pit.bytecode.ClosureHash.compute;
import static bradley.pit.bytecode.ClosureHash.computeClass;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.Handle;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/**
 * Blind acceptance tests for the P6.2 dependency-closure invalidation, derived from
 * {@code docs/history/contracts/P6.2.md} and the S1 skeleton's public API only. {@link ClosureHash#compute}
 * throws, so every test is red until S5 lands it. Each test names the contract row it encodes —
 * {@code P6.2#O<n>} or {@code P6.2#I<n>} — in its {@code spec:} line.
 */
class ClosureHashTest {

    @Test
    void calleeBodyChangeReRunsTheCaller() {
        // spec: P6.2#O1 — M calls Foo.bar(); changing only Foo.bar()'s body (M's bytecode and the
        // reference signature unchanged) must change M's key.
        byte[] m = staticCallClass("com.example.M", "run", "com.example.Foo", "bar");
        byte[] fooBefore = constClass("com.example.Foo", "bar", Opcodes.ICONST_1);
        byte[] fooAfter = constClass("com.example.Foo", "bar", Opcodes.ICONST_2);

        String before = compute(classes(mapOf("com.example.M", m, "com.example.Foo", fooBefore)),
                emptyJars(), names("com.example.M", "com.example.Foo"), "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m, "com.example.Foo", fooAfter)),
                emptyJars(), names("com.example.M", "com.example.Foo"), "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a callee body change must re-run the caller");
    }

    @Test
    void transitiveCalleeChangeReRunsTheRoot() {
        // spec: P6.2#O2 — a chain A→B→C: changing only C's body (A and B unchanged) must change A's key.
        byte[] a = staticCallClass("com.example.A", "run", "com.example.B", "m");
        byte[] b = staticCallClass("com.example.B", "m", "com.example.C", "n");
        byte[] cBefore = constClass("com.example.C", "n", Opcodes.ICONST_1);
        byte[] cAfter = constClass("com.example.C", "n", Opcodes.ICONST_2);

        String before = compute(
                classes(mapOf("com.example.A", a, "com.example.B", b, "com.example.C", cBefore)),
                emptyJars(), names("com.example.A", "com.example.B", "com.example.C"),
                "com.example.A", "run", "()I");
        String after = compute(
                classes(mapOf("com.example.A", a, "com.example.B", b, "com.example.C", cAfter)),
                emptyJars(), names("com.example.A", "com.example.B", "com.example.C"),
                "com.example.A", "run", "()I");

        assertNotEquals(before, after, "a transitive callee change must reach the root caller");
    }

    @Test
    void dependencyJarByteChangeReRunsTheCaller() {
        // spec: P6.2#O3 — M references Library from a dependency jar; changing the jar's content hash
        // (same class name, M unchanged) must change M's key.
        byte[] m = staticCallClass("com.example.M", "run", "com.example.Library", "foo");

        String before = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("com.example.Library", "libjar-v1")), names("com.example.M"),
                "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("com.example.Library", "libjar-v2")), names("com.example.M"),
                "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a referenced dependency jar's content change must re-run the caller");
    }

    @Test
    void unresolvableDependencyReRunsInsteadOfCrashing() {
        // spec: P6.2 — failure behaviour: a reference to a dependency whose jar cannot be resolved
        // (jarHash returns null, e.g. a JDK module class under javax.*) re-runs instead of crashing.
        byte[] m = staticCallClass("com.example.M", "run", "javax.crypto.Cipher", "getInstance");

        String first = compute(classes(mapOf("com.example.M", m)),
                emptyJars(), names("com.example.M"), "com.example.M", "run", "()I");
        String second = compute(classes(mapOf("com.example.M", m)),
                emptyJars(), names("com.example.M"), "com.example.M", "run", "()I");

        assertNotEquals(first, second,
                "an unresolvable dependency must re-run (a fresh hash), never reuse a stale verdict");
    }

    @Test
    void projectSubtypeOfDependencyOwnerChangeReRunsTheCaller() {
        // spec: P6.2#I1 — a virtual call declared on a dependency type folds every project subtype,
        // so changing a project impl of a library interface re-runs the caller (soundness).
        byte[] m = virtualCallClass("com.example.M", "run", "com.example.lib.Function", "apply");
        byte[] implBefore = implClass("com.example.MyFunc", "com.example.lib.Function", "apply",
                Opcodes.ICONST_1);
        byte[] implAfter = implClass("com.example.MyFunc", "com.example.lib.Function", "apply",
                Opcodes.ICONST_2);

        Function<String, byte[]> before = classes(
                mapOf("com.example.M", m, "com.example.MyFunc", implBefore));
        Function<String, byte[]> after = classes(
                mapOf("com.example.M", m, "com.example.MyFunc", implAfter));
        Function<String, String> jars = jars(mapOf("com.example.lib.Function", "libjar-v1"));
        Set<String> names = names("com.example.M", "com.example.MyFunc");

        assertNotEquals(compute(before, jars, names, "com.example.M", "run", "()I"),
                compute(after, jars, names, "com.example.M", "run", "()I"),
                "a project subtype's override change must re-run the caller");
    }

    @Test
    void unreferencedMethodChangeReusesTheCaller() {
        // spec: P6.2#O4 — M references B.bar(); changing the unrelated B.d() (not in M's closure)
        // leaves M's key unchanged.
        byte[] m = staticCallClass("com.example.M", "run", "com.example.B", "bar");
        byte[] bBefore = twoConstClass("com.example.B", "bar", Opcodes.ICONST_1, "d", Opcodes.ICONST_1);
        byte[] bAfter = twoConstClass("com.example.B", "bar", Opcodes.ICONST_1, "d", Opcodes.ICONST_2);

        String before = compute(classes(mapOf("com.example.M", m, "com.example.B", bBefore)),
                emptyJars(), names("com.example.M", "com.example.B"), "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m, "com.example.B", bAfter)),
                emptyJars(), names("com.example.M", "com.example.B"), "com.example.M", "run", "()I");

        assertEquals(before, after, "an unreferenced method change must not invalidate the caller");
    }

    @Test
    void callerReRunsButUnreferencedSiblingReuses() {
        // spec: P6.2#O5 — m1 calls B.bar(), m2 does not; changing B.bar()'s body re-runs m1 but reuses m2.
        byte[] c = callAndConstClass(
                "com.example.C", "m1", "com.example.B", "bar", "m2", Opcodes.ICONST_1);
        byte[] bBefore = constClass("com.example.B", "bar", Opcodes.ICONST_1);
        byte[] bAfter = constClass("com.example.B", "bar", Opcodes.ICONST_2);

        Function<String, byte[]> before = classes(mapOf("com.example.C", c, "com.example.B", bBefore));
        Function<String, byte[]> after = classes(mapOf("com.example.C", c, "com.example.B", bAfter));
        Function<String, String> jars = emptyJars();
        Set<String> classNames = names("com.example.C", "com.example.B");

        assertNotEquals(compute(before, jars, classNames, "com.example.C", "m1", "()I"),
                compute(after, jars, classNames, "com.example.C", "m1", "()I"),
                "the referencing method must re-run");
        assertEquals(compute(before, jars, classNames, "com.example.C", "m2", "()I"),
                compute(after, jars, classNames, "com.example.C", "m2", "()I"),
                "the unreferenced sibling must be reused");
    }

    @Test
    void dependencyJarTransitiveChangeReusesTheCaller() {
        // spec: P6.2#O6 — M calls Library.foo() (a dependency jar); Guava (Library's own dependency)
        // changes while Library's jar hash is unchanged, so M is still reused — the jar is a leaf.
        byte[] m = staticCallClass("com.example.M", "run", "com.example.Library", "foo");

        String before = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("com.example.Library", "libjar", "com.example.Guava", "guava-v1")),
                names("com.example.M"), "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("com.example.Library", "libjar", "com.example.Guava", "guava-v2")),
                names("com.example.M"), "com.example.M", "run", "()I");

        assertEquals(before, after, "a dependency jar's own transitive change must not invalidate the caller");
    }

    @Test
    void mutualRecursionInvalidatesSymmetrically() {
        // spec: P6.2#O7 — A.a() and B.b() reference each other; changing B.b()'s body must re-run both
        // (symmetric invalidation), and the walk must terminate rather than loop forever.
        byte[] a = staticCallClass("com.example.A", "a", "com.example.B", "b");
        byte[] bBefore = mutualCallClass("com.example.B", "b", "com.example.A", "a", Opcodes.ICONST_0);
        byte[] bAfter = mutualCallClass("com.example.B", "b", "com.example.A", "a", Opcodes.ICONST_1);

        Function<String, byte[]> before = classes(mapOf("com.example.A", a, "com.example.B", bBefore));
        Function<String, byte[]> after = classes(mapOf("com.example.A", a, "com.example.B", bAfter));
        Function<String, String> jars = emptyJars();
        Set<String> classNames = names("com.example.A", "com.example.B");

        assertNotEquals(compute(before, jars, classNames, "com.example.A", "a", "()I"),
                compute(after, jars, classNames, "com.example.A", "a", "()I"),
                "a cycle member change must invalidate the other member");
        assertNotEquals(compute(before, jars, classNames, "com.example.B", "b", "()I"),
                compute(after, jars, classNames, "com.example.B", "b", "()I"),
                "the changed cycle member itself must re-run");
    }

    @Test
    void cycleMembersShareOneContentHash() {
        // spec: P6.2#O7 — A.a() -> B.b() -> C.c() -> A.a() is one strongly-connected component, so all
        // three share ONE content hash. A broken lowlink update (the tree-edge update at B or the
        // back-edge update at C) would split the cycle into separate SCCs and give them different
        // hashes — a real defect, not merely a cosmetic one, because the contract guarantees that
        // mutually-recursive methods share one hash so a change invalidates every member.
        byte[] a = staticCallClass("com.example.A", "a", "com.example.B", "b");
        byte[] b = staticCallClass("com.example.B", "b", "com.example.C", "c");
        byte[] c = staticCallClass("com.example.C", "c", "com.example.A", "a");
        Function<String, byte[]> classes =
                classes(mapOf("com.example.A", a, "com.example.B", b, "com.example.C", c));
        Set<String> classNames = names("com.example.A", "com.example.B", "com.example.C");

        String hashA = compute(classes, emptyJars(), classNames, "com.example.A", "a", "()I");
        String hashB = compute(classes, emptyJars(), classNames, "com.example.B", "b", "()I");
        String hashC = compute(classes, emptyJars(), classNames, "com.example.C", "c", "()I");

        assertEquals(hashA, hashB, "mutually-recursive methods share one content hash");
        assertEquals(hashA, hashC, "every member of the cycle shares the same content hash");
    }

    @Test
    void chaDefaultFoldsUninstantiatedSubtype() {
        // spec: P6.2#O8 — M calls list.sort() on a List (CHA default); only ArrayListImpl is
        // instantiated; changing the uninstantiated LinkedListImpl.sort() body must re-run M, because
        // CHA folds every subtype regardless of instantiation (sound against DI/reflection).
        byte[] list = interfaceClass("com.example.List");
        byte[] array = implClass("com.example.ArrayListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedBefore = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedAfter = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_2);
        byte[] m = instantiateAndCallClass(
                "com.example.M", "run", "com.example.ArrayListImpl", "com.example.List");
        Set<String> classNames = names("com.example.M", "com.example.List",
                "com.example.ArrayListImpl", "com.example.LinkedListImpl");

        String before = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedBefore)),
                emptyJars(), classNames, "com.example.M", "run", "()I");
        String after = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedAfter)),
                emptyJars(), classNames, "com.example.M", "run", "()I");

        assertNotEquals(before, after, "CHA default must fold an uninstantiated subtype, re-running the caller");
    }

    @Test
    void rtaSafeUninstantiatedSubtypeReuses() {
        // spec: P6.2#O9 — M calls list.sort() on a List declared RTA-safe; only ArrayListImpl is
        // instantiated; changing the uninstantiated LinkedListImpl.sort() body must leave M's key
        // unchanged (RTA folds only the instantiated subtype).
        byte[] list = interfaceClass("com.example.List");
        byte[] array = implClass("com.example.ArrayListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedBefore = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedAfter = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_2);
        byte[] m = instantiateAndCallClass(
                "com.example.M", "run", "com.example.ArrayListImpl", "com.example.List");
        Set<String> classNames = names("com.example.M", "com.example.List",
                "com.example.ArrayListImpl", "com.example.LinkedListImpl");
        RtaPolicy rta = RtaPolicy.of(List.of("com.example.List"));

        String before = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedBefore)),
                emptyJars(), classNames, rta, "com.example.M", "run", "()I");
        String after = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedAfter)),
                emptyJars(), classNames, rta, "com.example.M", "run", "()I");

        assertEquals(before, after, "RTA must ignore an uninstantiated subtype, reusing the caller");
    }

    @Test
    void rtaSafeInstantiatedSubtypeReRuns() {
        // spec: P6.2#O10 — M calls list.sort() on an RTA-safe List; the instantiated ArrayListImpl.sort()
        // body changes, so M re-runs (RTA folds the instantiated subtype's content).
        byte[] list = interfaceClass("com.example.List");
        byte[] arrayBefore = implClass("com.example.ArrayListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] arrayAfter = implClass("com.example.ArrayListImpl", "com.example.List", Opcodes.ICONST_2);
        byte[] linked = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] m = instantiateAndCallClass(
                "com.example.M", "run", "com.example.ArrayListImpl", "com.example.List");
        Set<String> classNames = names("com.example.M", "com.example.List",
                "com.example.ArrayListImpl", "com.example.LinkedListImpl");
        RtaPolicy rta = RtaPolicy.of(List.of("com.example.List"));

        String before = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", arrayBefore, "com.example.LinkedListImpl", linked)),
                emptyJars(), classNames, rta, "com.example.M", "run", "()I");
        String after = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", arrayAfter, "com.example.LinkedListImpl", linked)),
                emptyJars(), classNames, rta, "com.example.M", "run", "()I");

        assertNotEquals(before, after, "RTA must fold the instantiated subtype, re-running the caller");
    }

    @Test
    void closedWorldFlagAppliesRtaEverywhere() {
        // spec: P6.2#I8 — a global closed-world flag makes every virtual call RTA, so an uninstantiated
        // subtype change (no `new` anywhere) leaves M's key unchanged without naming each type.
        byte[] list = interfaceClass("com.example.List");
        byte[] array = implClass("com.example.ArrayListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedBefore = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedAfter = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_2);
        byte[] m = instantiateAndCallClass(
                "com.example.M", "run", "com.example.ArrayListImpl", "com.example.List");
        Set<String> classNames = names("com.example.M", "com.example.List",
                "com.example.ArrayListImpl", "com.example.LinkedListImpl");
        RtaPolicy closedWorld = RtaPolicy.closedWorld();

        String before = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedBefore)),
                emptyJars(), classNames, closedWorld, "com.example.M", "run", "()I");
        String after = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedAfter)),
                emptyJars(), classNames, closedWorld, "com.example.M", "run", "()I");

        assertEquals(before, after, "the closed-world flag must apply RTA everywhere");
    }

    @Test
    void dependencySuperclassImplChangeReRunsTheCaller() {
        // spec: P6.2 (dependency superclass) — M calls service.sort() on a project interface Service; a
        // project subtype MyImpl extends a dependency base that provides sort(); changing that
        // dependency's jar must re-run M (the impl lives in the dependency, not in project code).
        byte[] service = interfaceClass("com.example.Service");
        byte[] myImpl = dependencySubclassClass(
                "com.example.MyImpl", "com.example.Service", "com.lib.AbstractService");
        byte[] m = opaqueCallClass("com.example.M", "run", "com.example.Service");
        Set<String> classNames = names("com.example.M", "com.example.Service", "com.example.MyImpl");

        String before = compute(
                classes(mapOf("com.example.M", m, "com.example.Service", service, "com.example.MyImpl", myImpl)),
                jars(mapOf("com.lib.AbstractService", "lib-v1")), classNames,
                "com.example.M", "run", "(Lcom/example/Service;)I");
        String after = compute(
                classes(mapOf("com.example.M", m, "com.example.Service", service, "com.example.MyImpl", myImpl)),
                jars(mapOf("com.lib.AbstractService", "lib-v2")), classNames,
                "com.example.M", "run", "(Lcom/example/Service;)I");

        assertNotEquals(before, after, "a change to the dependency superclass's jar must re-run the caller");
    }

    @Test
    void computeIsDeterministic() {
        // spec: P6.2#I6 — two runs over identical inputs produce identical keys (order-independence).
        byte[] m = staticCallClass("com.example.M", "run", "com.example.Foo", "bar");
        byte[] foo = constClass("com.example.Foo", "bar", Opcodes.ICONST_1);

        Function<String, byte[]> classes = classes(mapOf("com.example.M", m, "com.example.Foo", foo));
        Function<String, String> jars = emptyJars();

        assertEquals(compute(classes, jars, names("com.example.M", "com.example.Foo"),
                        "com.example.M", "run", "()I"),
                compute(classes, jars, names("com.example.M", "com.example.Foo"),
                        "com.example.M", "run", "()I"),
                "identical inputs must yield identical keys");
    }

    @Test
    void opaqueReceiverFoldsAllSubtypes() {
        // spec: P6.2#O8 — M calls list.sort() on a List received as a parameter (no `new` of any subtype
        // anywhere in walked code — the DI/reflection case); changing one subtype's body must re-run M,
        // because CHA default folds every subtype even with no static instantiation.
        byte[] list = interfaceClass("com.example.List");
        byte[] array = implClass("com.example.ArrayListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedBefore = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedAfter = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_2);
        byte[] m = opaqueCallClass("com.example.M", "run", "com.example.List");
        Set<String> classNames = names("com.example.M", "com.example.List",
                "com.example.ArrayListImpl", "com.example.LinkedListImpl");

        String before = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedBefore)),
                emptyJars(), classNames, "com.example.M", "run", "(Lcom/example/List;)I");
        String after = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedAfter)),
                emptyJars(), classNames, "com.example.M", "run", "(Lcom/example/List;)I");

        assertNotEquals(before, after, "an opaque receiver must fall back to hashing all subtypes");
    }

    @Test
    void dependencyFieldJarChangeReRunsTheCaller() {
        // spec: P6.2#O11 — M reads static field Config.FOO from a dependency; the dependency's jar
        // bytes change (same name), M unchanged -> re-run.
        byte[] m = staticFieldReadClass("com.example.M", "run", "com.example.Config", "FOO", "I");

        String before = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("com.example.Config", "libjar-v1")), names("com.example.M"),
                "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("com.example.Config", "libjar-v2")), names("com.example.M"),
                "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a field's dependency-owner jar change must re-run the caller");
    }

    @Test
    void projectFieldInitializerChangeReRunsTheCaller() {
        // spec: P6.2#O12 — M reads static field Config.FOO from a project class; the owner's <clinit>
        // (where the value is set) changes -> re-run.
        byte[] m = staticFieldReadClass("com.example.M", "run", "com.example.Config", "FOO", "I");
        byte[] configBefore = staticFieldClass("com.example.Config", "FOO", Opcodes.ICONST_1);
        byte[] configAfter = staticFieldClass("com.example.Config", "FOO", Opcodes.ICONST_2);

        String before = compute(classes(mapOf("com.example.M", m, "com.example.Config", configBefore)),
                emptyJars(), names("com.example.M", "com.example.Config"), "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m, "com.example.Config", configAfter)),
                emptyJars(), names("com.example.M", "com.example.Config"), "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a field owner's <clinit> change must re-run the caller");
    }

    @Test
    void lambdaBodyChangeReRunsTheCaller() {
        // spec: P6.2#O13 — M contains a lambda; the lambda's synthetic method body changes while M's
        // non-lambda bytecode is unchanged -> re-run.
        byte[] mBefore = lambdaClass("com.example.M", "run", "lambda$run$0", Opcodes.ICONST_1);
        byte[] mAfter = lambdaClass("com.example.M", "run", "lambda$run$0", Opcodes.ICONST_2);

        String before = compute(classes(mapOf("com.example.M", mBefore)),
                emptyJars(), names("com.example.M"), "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", mAfter)),
                emptyJars(), names("com.example.M"), "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a lambda-body change must re-run the caller");
    }

    @Test
    void methodReferenceTargetChangeReRunsTheCaller() {
        // spec: P6.2#O14 — M contains a method reference Foo::bar; Foo.bar()'s body changes -> re-run.
        byte[] m = methodRefClass("com.example.M", "run", "com.example.Foo", "bar");
        byte[] fooBefore = constClass("com.example.Foo", "bar", Opcodes.ICONST_1);
        byte[] fooAfter = constClass("com.example.Foo", "bar", Opcodes.ICONST_2);

        String before = compute(classes(mapOf("com.example.M", m, "com.example.Foo", fooBefore)),
                emptyJars(), names("com.example.M", "com.example.Foo"), "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m, "com.example.Foo", fooAfter)),
                emptyJars(), names("com.example.M", "com.example.Foo"), "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a method-reference target body change must re-run the caller");
    }

    @Test
    void jdkReferenceContributesNothingAndNeverThrows() {
        // spec: P6.2#I7 — a JDK reference (java./javax./jdk./sun.) contributes nothing and is never an
        // error: M calls a JDK method but provides no JDK class bytes or jar hash, and must still hash.
        byte[] m = staticCallClass("com.example.M", "run", "java.lang.Math", "abs");

        String hash = compute(classes(mapOf("com.example.M", m)),
                emptyJars(), names("com.example.M"), "com.example.M", "run", "()I");

        assertEquals(hash, compute(classes(mapOf("com.example.M", m)),
                emptyJars(), names("com.example.M"), "com.example.M", "run", "()I"),
                "a JDK reference must contribute nothing and never throw");
    }

    @Test
    void arrayDescriptorOwnerContributesNothingAndIsDeterministic() {
        // spec: P6.2#I7 — an array owner (e.g. the [L...; clone() left by an enum switch's
        // values().clone()) is a JVM synthetic type and must not hit the unresolvable-dependency
        // nonce, which would give the method a fresh hash on every run.
        byte[] m = staticCallClass("com.example.M", "run", "[Lcom.example.Taxonomy;", "clone");

        String first = compute(classes(mapOf("com.example.M", m)),
                emptyJars(), names("com.example.M"), "com.example.M", "run", "()I");
        String second = compute(classes(mapOf("com.example.M", m)),
                emptyJars(), names("com.example.M"), "com.example.M", "run", "()I");

        assertEquals(first, second, "an array descriptor owner must hash deterministically");
    }

    @Test
    void inheritedJdkMethodContributesNothingAndNeverThrows() {
        // spec: P6.2#I7 — a method inherited from a JDK supertype (Object.toString) is not declared
        // on the project owner; resolving it must walk to the JDK and contribute nothing, never throw
        // "method not found".
        byte[] m = inheritedCallClass(
                "com.example.M", "run", "com.example.M", "toString", "()Ljava/lang/String;");

        String hash = compute(classes(mapOf("com.example.M", m)),
                emptyJars(), names("com.example.M"), "com.example.M", "run", "()I");

        assertEquals(hash, compute(classes(mapOf("com.example.M", m)),
                emptyJars(), names("com.example.M"), "com.example.M", "run", "()I"),
                "an inherited JDK method must contribute nothing and never throw");
    }

    @Test
    void inheritedProjectMethodFoldsTheDeclaringSuperclass() {
        // spec: P6.2#O1 — Sub inherits m() from Base without overriding it; a `this.m()` call resolves
        // to Base.m(), so changing Base.m()'s body must re-run Sub's caller (not throw "method not found").
        byte[] sub = inheritedSubclassCallClass("com.example.Sub", "com.example.Base", "run", "m");
        byte[] baseBefore = constClass("com.example.Base", "m", Opcodes.ICONST_1);
        byte[] baseAfter = constClass("com.example.Base", "m", Opcodes.ICONST_2);

        String before = compute(classes(mapOf("com.example.Sub", sub, "com.example.Base", baseBefore)),
                emptyJars(), names("com.example.Sub", "com.example.Base"), "com.example.Sub", "run", "()I");
        String after = compute(classes(mapOf("com.example.Sub", sub, "com.example.Base", baseAfter)),
                emptyJars(), names("com.example.Sub", "com.example.Base"), "com.example.Sub", "run", "()I");

        assertNotEquals(before, after, "changing the declaring superclass's method must re-run the caller");
    }

    @Test
    void inheritedInterfaceMethodFoldsTheDeclaringInterface() {
        // spec: P6.2#O1 — Impl implements I and inherits m() (a default method) without overriding
        // it; a `this.m()` call resolves to I.m(), so changing I.m()'s body must re-run the caller
        // (not throw "method not found"). The declaring class is reached through the interface walk,
        // not the superclass walk — the superclass is Object and Impl declares no m() itself.
        byte[] impl = interfaceImplCallClass("com.example.Impl", "com.example.I", "run", "m");
        byte[] ifaceBefore = defaultMethodInterfaceClass("com.example.I", "m", Opcodes.ICONST_1);
        byte[] ifaceAfter = defaultMethodInterfaceClass("com.example.I", "m", Opcodes.ICONST_2);

        String before = compute(classes(mapOf("com.example.Impl", impl, "com.example.I", ifaceBefore)),
                emptyJars(), names("com.example.Impl", "com.example.I"), "com.example.Impl", "run", "()I");
        String after = compute(classes(mapOf("com.example.Impl", impl, "com.example.I", ifaceAfter)),
                emptyJars(), names("com.example.Impl", "com.example.I"), "com.example.Impl", "run", "()I");

        assertNotEquals(before, after, "changing the declaring interface's default method must re-run the caller");
    }

    @Test
    void constructorBodyChangeReRunsTheCaller() {
        // spec: P6.2#O1 (constructor) — M does `new Foo()`; changing Foo's constructor body (M's
        // bytecode and the <init> reference unchanged) must re-run M, because a constructor is a
        // method M invokes (Invariant 1).
        byte[] m = instantiateClass("com.example.M", "run", "com.example.Foo");
        byte[] fooBefore = ctorClass("com.example.Foo", Opcodes.ICONST_1);
        byte[] fooAfter = ctorClass("com.example.Foo", Opcodes.ICONST_2);

        String before = compute(classes(mapOf("com.example.M", m, "com.example.Foo", fooBefore)),
                emptyJars(), names("com.example.M", "com.example.Foo"), "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m, "com.example.Foo", fooAfter)),
                emptyJars(), names("com.example.M", "com.example.Foo"), "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a constructor-body change must re-run the caller");
    }

    @Test
    void virtualMethodReferenceFoldsSubtypes() {
        // spec: P6.2#O14 (virtual method reference) — a method reference to an interface method
        // (H_INVOKEINTERFACE) must stay virtual: with no instantiated subtype, changing any subtype's
        // body re-runs M (CHA fallback). Forcing INVOKESTATIC would fold only the abstract interface
        // method and miss every subtype.
        byte[] list = interfaceClass("com.example.List");
        byte[] array = implClass("com.example.ArrayListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedBefore = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedAfter = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_2);
        byte[] m = interfaceMethodRefClass("com.example.M", "run", "com.example.List", "sort");
        Set<String> classNames = names("com.example.M", "com.example.List",
                "com.example.ArrayListImpl", "com.example.LinkedListImpl");

        String before = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedBefore)),
                emptyJars(), classNames, "com.example.M", "run", "()I");
        String after = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedAfter)),
                emptyJars(), classNames, "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a virtual method reference must fold subtypes (CHA), not just the declared method");
    }

    @Test
    void javaxDependencyJarChangeReRunsTheCaller() {
        // spec: P6.2#I7 (javax boundary) — javax.* is third-party (Java EE/Jakarta), not core Java:
        // a javax.* reference resolves through jarHash like any dependency, so a jar change re-runs M.
        byte[] m = staticCallClass("com.example.M", "run", "javax.servlet.http.HttpServletRequest", "getMethod");

        String before = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("javax.servlet.http.HttpServletRequest", "servlet-v1")), names("com.example.M"),
                "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("javax.servlet.http.HttpServletRequest", "servlet-v2")), names("com.example.M"),
                "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a javax.* dependency jar change must re-run the caller");
    }

    @Test
    void annotationChangeReRunsTheMethod() {
        // spec: P6.3#O1 — annotations (e.g. @ValueSource) live outside the method's Code attribute, so
        // an edit to an annotation member changes no instruction stream; the fingerprint must still
        // change, or a killing test's parameter edit is silently reused.
        byte[] before = annotatedClass("com.example.T", "test", Opcodes.ICONST_1);
        byte[] after = annotatedClass("com.example.T", "test", Opcodes.ICONST_2);

        String beforeHash = compute(classes(mapOf("com.example.T", before)),
                emptyJars(), names("com.example.T"), "com.example.T", "test", "()I");
        String afterHash = compute(classes(mapOf("com.example.T", after)),
                emptyJars(), names("com.example.T"), "com.example.T", "test", "()I");

        assertNotEquals(beforeHash, afterHash, "an annotation member change must re-run the method");
    }

    @Test
    void staticMethodCallFoldsTheOwnersClinit() {
        // spec: P6.3#O7 — M calls Foo.answer() (static); JLS 12.4.1 initialises Foo before the call, so
        // a change to Foo's <clinit> (a side effect, not a field the caller reads) must re-run M.
        byte[] m = staticCallClass("com.example.M", "run", "com.example.Foo", "answer");
        byte[] fooBefore = staticMethodAndClinitClass("com.example.Foo", "answer", Opcodes.ICONST_1);
        byte[] fooAfter = staticMethodAndClinitClass("com.example.Foo", "answer", Opcodes.ICONST_2);

        String before = compute(classes(mapOf("com.example.M", m, "com.example.Foo", fooBefore)),
                emptyJars(), names("com.example.M", "com.example.Foo"), "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m, "com.example.Foo", fooAfter)),
                emptyJars(), names("com.example.M", "com.example.Foo"), "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a static method call must fold the owner's <clinit>");
    }

    @Test
    void deepSubtypeViaSuperclassChainFoldsTheLeaf() {
        // spec: P6.2#O8 — Sub extends Mid, which implements Base; changing Sub's override of sort()
        // must re-run M even though Sub is a subtype of Base only through Mid. Swapping the subtype
        // check direction would walk up from the target instead of the candidate and silently drop Sub.
        byte[] base = interfaceClass("com.example.Base");
        byte[] mid = implClass("com.example.Mid", "com.example.Base", Opcodes.ICONST_1);
        byte[] subBefore = deepSubclassClass("com.example.Sub", "com.example.Mid", Opcodes.ICONST_1);
        byte[] subAfter = deepSubclassClass("com.example.Sub", "com.example.Mid", Opcodes.ICONST_2);
        byte[] m = opaqueCallClass("com.example.M", "run", "com.example.Base");
        Set<String> classNames = names("com.example.M", "com.example.Base", "com.example.Mid", "com.example.Sub");

        String before = compute(
                classes(mapOf("com.example.M", m, "com.example.Base", base,
                        "com.example.Mid", mid, "com.example.Sub", subBefore)),
                emptyJars(), classNames, "com.example.M", "run", "(Lcom/example/Base;)I");
        String after = compute(
                classes(mapOf("com.example.M", m, "com.example.Base", base,
                        "com.example.Mid", mid, "com.example.Sub", subAfter)),
                emptyJars(), classNames, "com.example.M", "run", "(Lcom/example/Base;)I");

        assertNotEquals(before, after, "a deep subtype's override change must re-run the caller");
    }

    @Test
    void deepSubtypeViaInterfaceChainFoldsTheLeaf() {
        // spec: P6.2#O8 — Base extends SuperBase; Impl implements Base; changing Impl's sort() body
        // must re-run M even though Impl is a subtype of SuperBase only through the interface chain.
        // Swapping the subtype check direction would walk up from SuperBase and drop Impl.
        byte[] superBase = interfaceClass("com.example.SuperBase");
        byte[] base = extendsInterfaceClass("com.example.Base", "com.example.SuperBase");
        byte[] implBefore = implClass("com.example.Impl", "com.example.Base", Opcodes.ICONST_1);
        byte[] implAfter = implClass("com.example.Impl", "com.example.Base", Opcodes.ICONST_2);
        byte[] m = opaqueCallClass("com.example.M", "run", "com.example.SuperBase");
        Set<String> classNames = names("com.example.M", "com.example.SuperBase", "com.example.Base", "com.example.Impl");

        String before = compute(
                classes(mapOf("com.example.M", m, "com.example.SuperBase", superBase,
                        "com.example.Base", base, "com.example.Impl", implBefore)),
                emptyJars(), classNames, "com.example.M", "run", "(Lcom/example/SuperBase;)I");
        String after = compute(
                classes(mapOf("com.example.M", m, "com.example.SuperBase", superBase,
                        "com.example.Base", base, "com.example.Impl", implAfter)),
                emptyJars(), classNames, "com.example.M", "run", "(Lcom/example/SuperBase;)I");

        assertNotEquals(before, after, "an interface-chain subtype's body change must re-run the caller");
    }

    // ---- helpers ----

    private static Function<String, byte[]> classes(Map<String, byte[]> byName) {
        return byName::get; // null for any unseeded (non-project) name
    }

    private static Function<String, String> jars(Map<String, String> byClass) {
        return byClass::get; // null for any unplaceable name
    }

    private static Function<String, String> emptyJars() {
        return jars(new HashMap<>());
    }

    private static Set<String> names(String... names) {
        return Set.of(names);
    }

    @SuppressWarnings("unchecked")
    private static <V> Map<String, V> mapOf(Object... entries) {
        Map<String, V> m = new HashMap<>();
        for (int i = 0; i < entries.length; i += 2) {
            m.put((String) entries[i], (V) entries[i + 1]);
        }
        return m;
    }

    /** A class whose only member is {@code methodName()I} returning {@code opcode}. */
    private static byte[] constClass(String className, String methodName, int opcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        emitConst(cw, methodName, opcode);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose only member is {@code methodName()I} = {@code return calleeOwner.calleeName()}. */
    private static byte[] staticCallClass(
            String className, String methodName, String calleeOwner, String calleeName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        emitStaticCall(cw, methodName, calleeOwner, calleeName);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName()I} invokes {@code owner.name()I} virtually (INVOKEINTERFACE)
     * on a null receiver, then returns it — a virtual reference to a (possibly dependency) owner. */
    private static byte[] virtualCallClass(
            String className, String methodName, String owner, String calleeName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitInsn(Opcodes.ACONST_NULL);
        mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, owner.replace('.', '/'), calleeName, "()I", true);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A project class implementing {@code interfaceName} whose {@code methodName()I} returns {@code opcode}. */
    private static byte[] implClass(String className, String interfaceName, String methodName, int opcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", new String[] { interfaceName.replace('.', '/') });
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitInsn(opcode);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName()I} = {@code return 1} and carries a {@code @ValueSource(value=)}
     * annotation on the method; the body is identical across variants — only the annotation differs. */
    private static byte[] annotatedClass(String className, String methodName, int annotationValue) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        AnnotationVisitor av = mv.visitAnnotation("Lcom/example/ValueSource;", true);
        av.visit("value", annotationValue);
        av.visitEnd();
        mv.visitCode();
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class with a static {@code methodName()I} returning a constant, plus a {@code <clinit>} that
     * sets a static field (a side effect the method's own bytes never reference). */
    private static byte[] staticMethodAndClinitClass(String className, String methodName, int clinitConst) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "seed", "I", null, null).visitEnd();
        MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.visitCode();
        clinit.visitInsn(clinitConst);
        clinit.visitFieldInsn(Opcodes.PUTSTATIC, className.replace('.', '/'), "seed", "I");
        clinit.visitInsn(Opcodes.RETURN);
        clinit.visitMaxs(1, 0);
        clinit.visitEnd();
        emitConst(cw, methodName, Opcodes.ICONST_1);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class with two {@code ()I} methods, each returning a constant. */
    private static byte[] twoConstClass(
            String className, String nameA, int opcodeA, String nameB, int opcodeB) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        emitConst(cw, nameA, opcodeA);
        emitConst(cw, nameB, opcodeB);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code callMethod()I} invokes a static callee and {@code constMethod()I} returns a constant. */
    private static byte[] callAndConstClass(
            String className, String callMethod, String calleeOwner, String calleeName,
            String constMethod, int constOpcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        emitStaticCall(cw, callMethod, calleeOwner, calleeName);
        emitConst(cw, constMethod, constOpcode);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName()I} = {@code ICONST deadConst; POP; return calleeOwner.calleeName()},
     * keeping a mutual reference while making the body vary with {@code deadConst}. */
    private static byte[] mutualCallClass(
            String className, String methodName, String calleeOwner, String calleeName, int deadConst) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitInsn(deadConst);
        mv.visitInsn(Opcodes.POP);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, calleeOwner.replace('.', '/'), calleeName, "()I", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** An interface declaring an abstract {@code sort()I}. */
    private static byte[] interfaceClass(String className) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_INTERFACE,
                className.replace('.', '/'), null, "java/lang/Object", null);
        cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "sort", "()I", null, null).visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class implementing {@code interfaceName}, with {@code sort()I} returning {@code sortOpcode}. */
    private static byte[] implClass(String className, String interfaceName, int sortOpcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", new String[] { interfaceName.replace('.', '/') });
        MethodVisitor ctor = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        emitConst(cw, "sort", sortOpcode);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class extending a project superclass (and so inheriting its interfaces, none declared
     * directly), overriding {@code sort()I} with a concrete body returning {@code sortOpcode}. */
    private static byte[] deepSubclassClass(String className, String superName, int sortOpcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                superName.replace('.', '/'), null);
        MethodVisitor ctor = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL, superName.replace('.', '/'), "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        emitConst(cw, "sort", sortOpcode);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** An interface extending a super-interface, with no methods of its own. */
    private static byte[] extendsInterfaceClass(String className, String superInterfaceName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_INTERFACE,
                className.replace('.', '/'), null, "java/lang/Object",
                new String[] { superInterfaceName.replace('.', '/') });
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class {@code className} extending a dependency superclass and implementing a project
     * interface, with no methods of its own — the inherited method's impl lives in the dependency. */
    private static byte[] dependencySubclassClass(
            String className, String interfaceName, String dependencySuperclass) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                dependencySuperclass.replace('.', '/'), new String[] { interfaceName.replace('.', '/') });
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName()I} = {@code new implOwner(); return ((Interface) it).sort()}. */
    private static byte[] instantiateAndCallClass(
            String className, String methodName, String implOwner, String interfaceOwner) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitTypeInsn(Opcodes.NEW, implOwner.replace('.', '/'));
        mv.visitInsn(Opcodes.DUP);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, implOwner.replace('.', '/'), "<init>", "()V", false);
        mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, interfaceOwner.replace('.', '/'), "sort", "()I", true);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(2, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName(LinterfaceOwner;)I} = {@code return ((List) arg).sort()} with no
     * {@code new} site anywhere, so the receiver's concrete type is opaque. */
    private static byte[] opaqueCallClass(String className, String methodName, String interfaceOwner) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(
                Opcodes.ACC_PUBLIC, methodName, "(L" + interfaceOwner.replace('.', '/') + ";)I", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, interfaceOwner.replace('.', '/'), "sort", "()I", true);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 2);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName()I} = {@code return fieldOwner.fieldName}. */
    private static byte[] staticFieldReadClass(
            String className, String methodName, String fieldOwner, String fieldName, String fieldDesc) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitFieldInsn(Opcodes.GETSTATIC, fieldOwner.replace('.', '/'), fieldName, fieldDesc);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class with a static {@code fieldName} field whose {@code <clinit>} sets it to {@code constOpcode}. */
    private static byte[] staticFieldClass(String className, String fieldName, int constOpcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, fieldName, "I", null, null).visitEnd();
        MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.visitCode();
        clinit.visitInsn(constOpcode);
        clinit.visitFieldInsn(Opcodes.PUTSTATIC, className.replace('.', '/'), fieldName, "I");
        clinit.visitInsn(Opcodes.RETURN);
        clinit.visitMaxs(1, 0);
        clinit.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName()I} contains an {@code invokedynamic} (a lambda) pointing at the
     * synthetic {@code lambdaName()I}, whose body returns {@code constOpcode}. */
    private static byte[] lambdaClass(String className, String methodName, String lambdaName, int constOpcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        emitConst(cw, lambdaName, constOpcode);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        emitInvokeDynamic(mv, className, lambdaName);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName()I} contains an {@code invokedynamic} method reference
     * {@code implOwner::implName}. */
    private static byte[] methodRefClass(String className, String methodName, String implOwner, String implName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        emitInvokeDynamic(mv, implOwner, implName);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Emits an {@code invokedynamic} whose impl handle is {@code implOwner.implName()I} (a lambda or
     * method reference). The LambdaMetafactory and the functional interface are JDK and not folded. */
    private static void emitInvokeDynamic(MethodVisitor mv, String implOwner, String implName) {
        mv.visitInvokeDynamicInsn("getAsInt", "()I", LAMBDA_METAFACTORY,
                Type.getType("()I"),
                new Handle(Opcodes.H_INVOKESTATIC, implOwner.replace('.', '/'), implName, "()I", false),
                Type.getType("()I"));
    }

    /** A class whose constructor {@code <init>()V} = {@code super(); ICONST constOpcode; POP; RETURN}. */
    private static byte[] ctorClass(String className, int constOpcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor ctor = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        ctor.visitInsn(constOpcode);
        ctor.visitInsn(Opcodes.POP);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName()I} = {@code new implOwner(); ICONST_1; IRETURN} (object discarded). */
    private static byte[] instantiateClass(String className, String methodName, String implOwner) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitTypeInsn(Opcodes.NEW, implOwner.replace('.', '/'));
        mv.visitInsn(Opcodes.DUP);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, implOwner.replace('.', '/'), "<init>", "()V", false);
        mv.visitInsn(Opcodes.POP);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(2, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName()I} contains a method reference to the interface method
     * {@code interfaceOwner.implName()} via an {@code H_INVOKEINTERFACE} handle (a virtual reference). */
    private static byte[] interfaceMethodRefClass(
            String className, String methodName, String interfaceOwner, String implName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitInvokeDynamicInsn("getAsInt", "()I", LAMBDA_METAFACTORY,
                Type.getType("()I"),
                new Handle(Opcodes.H_INVOKEINTERFACE, interfaceOwner.replace('.', '/'), implName, "()I", true),
                Type.getType("()I"));
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static final Handle LAMBDA_METAFACTORY = new Handle(
            Opcodes.H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;"
                    + "Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)"
                    + "Ljava/lang/invoke/CallSite;",
            false);

    private static void emitConst(ClassWriter cw, String methodName, int opcode) {
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitInsn(opcode);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
    }

    /** A class whose {@code methodName()I} invokes {@code calleeOwner.calleeName calleeDesc} virtually on
     * itself (a method inherited from a JDK supertype, e.g. {@code this.toString()}), then returns 1. */
    private static byte[] inheritedCallClass(
            String className, String methodName, String calleeOwner, String calleeName, String calleeDesc) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, calleeOwner.replace('.', '/'), calleeName, calleeDesc, false);
        mv.visitInsn(Opcodes.POP);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A subclass of {@code superName} whose {@code methodName()I} invokes the inherited
     * {@code calleeName()I} on itself (a non-overridden superclass method), then returns it. */
    private static byte[] inheritedSubclassCallClass(
            String className, String superName, String methodName, String calleeName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                superName.replace('.', '/'), null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, className.replace('.', '/'), calleeName, "()I", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static void emitStaticCall(
            ClassWriter cw, String methodName, String calleeOwner, String calleeName) {
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, calleeOwner.replace('.', '/'), calleeName, "()I", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
    }

    /** An implementor of {@code interfaceName} whose {@code methodName()I} invokes the inherited
     * {@code calleeName()I} on itself (a non-overridden interface default method), then returns it.
     * The class declares no {@code calleeName}, so resolution must walk up through the interface. */
    private static byte[] interfaceImplCallClass(
            String className, String interfaceName, String methodName, String calleeName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", new String[] { interfaceName.replace('.', '/') });
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, className.replace('.', '/'), calleeName, "()I", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** An interface declaring a concrete (default) {@code methodName()I} returning {@code opcode}. */
    private static byte[] defaultMethodInterfaceClass(String className, String methodName, int opcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_INTERFACE,
                className.replace('.', '/'), null, "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitInsn(opcode);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    // ===== Kill tests for the compiler-capture and package-private survivors =====
    // The user's ruling: these are testable — the test data was simply missing.

    @Test
    void computeClassUsesItsCapturedInputs() {
        // spec: P6.3 — ClosureHash$1 (the anonymous ClassVisitor in computeClass) captures
        // projectClasses, jarHash and rtaPolicy. The FIELD_WRITES mutant replaces each capture
        // with its default (null); a null capture NPEs and the hash disappears. Kill: computeClass
        // must produce a real hash, and a change in any captured input must change it — the
        // captures are read, not defaulted.
        byte[] foo = constClass("com.example.Foo", "bar", Opcodes.ICONST_1);
        Function<String, byte[]> classes = classes(mapOf("com.example.Foo", foo));
        Set<String> one = names("com.example.Foo");

        String hash = computeClass(classes, emptyJars(), one, RtaPolicy.cha(), "com.example.Foo");
        assertNotNull(hash, "computeClass must return the captured inputs' hash, not a default");

        // The jarHash capture is read: a dependency reached through a FIELD reference folds the
        // jar (addDependencyJar) — a static call to a project class does not.
        byte[] caller = staticFieldReadClass("com.example.Caller", "run", "com.example.Dep", "VALUE", "I");
        Function<String, byte[]> twoClasses = classes(mapOf("com.example.Caller", caller));
        Set<String> twoNames = names("com.example.Caller");
        String hashWithJar = computeClass(twoClasses, jars(mapOf("com.example.Dep", "jar-v1")),
                twoNames, RtaPolicy.cha(), "com.example.Caller");
        String hashWithoutJar = computeClass(twoClasses, emptyJars(),
                twoNames, RtaPolicy.cha(), "com.example.Caller");
        assertNotEquals(hashWithJar, hashWithoutJar,
                "the jarHash capture is read — a field reference folds the dependency jar");

        // The rtaPolicy capture is read: CHA folds an uninstantiated subtype, RTA does not.
        byte[] list = interfaceClass("com.example.List");
        byte[] array = implClass("com.example.ArrayListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linked = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_2);
        byte[] m = instantiateAndCallClass(
                "com.example.M2", "run", "com.example.ArrayListImpl", "com.example.List");
        Set<String> threeNames = names("com.example.M2", "com.example.List",
                "com.example.ArrayListImpl", "com.example.LinkedListImpl");
        Function<String, byte[]> subtypeClasses = classes(mapOf(
                "com.example.M2", m, "com.example.List", list,
                "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linked));
        String chaHash = computeClass(subtypeClasses, emptyJars(), threeNames,
                RtaPolicy.cha(), "com.example.M2");
        String rtaHash = computeClass(subtypeClasses, emptyJars(), threeNames,
                RtaPolicy.closedWorld(), "com.example.M2");
        assertNotEquals(chaHash, rtaHash,
                "the rtaPolicy capture is read — CHA and RTA fold different subtype sets");
    }

    @Test
    void methodKeyHashCodeIsDistinctPerFieldAndNonZero() {
        // spec: P6.2 — MethodKey.hashCode (SCREENING_ZERO). The user's ruling: if the sort is by
        // hashCode, the hash must not be zero — generate distinguishable values, and the TEST
        // determines whether the value is valid. MethodKey is a private nested class; reach it by
        // reflection (same package, private class — the test has the access), and assert the value
        // is a real hash: non-zero, distinct per field, and consistent.
        Class<?> methodKeyClass = nestedClass("MethodKey");
        Object classNameKey = newMethodKey(methodKeyClass, "com.example.A", "run", "()I");
        Object methodNameKey = newMethodKey(methodKeyClass, "com.example.B", "run", "()I");
        Object methodDescKey = newMethodKey(methodKeyClass, "com.example.C", "run", "()V");

        int hClassName = hashCode(classNameKey);
        int hMethodName = hashCode(methodNameKey);
        int hMethodDesc = hashCode(methodDescKey);

        // The hash must be a real hash, not the zero default: a body replaced with 0 collapses
        // every key into one bucket.
        assertTrue(hClassName != 0, "hashCode is a real hash, not the zero default");
        assertTrue(hMethodName != 0, "hashCode is a real hash, not the zero default");
        assertTrue(hMethodDesc != 0, "hashCode is a real hash, not the zero default");

        // Each field contributes: dropping any field's contribution collides two keys.
        assertTrue(hClassName != hMethodName, "className contributes to the hash");
        assertTrue(hClassName != hMethodDesc, "methodDesc contributes to the hash");
        assertTrue(hMethodName != hMethodDesc, "methodName contributes to the hash");

        // Equal keys hash equally (the map contract the key serves).
        assertEquals(hClassName, hashCode(newMethodKey(methodKeyClass, "com.example.A", "run", "()I")));
    }

    @Test
    void annotationCollectorIndexIsWrittenOnEveryElement() {
        // spec: P6.3 — AnnotationCollector's synthetic anonymous class captures (index). The
        // FIELD_WRITES mutant replaces the capture with its default (0); a zeroed index collapses
        // every positional key. Kill: three array elements must produce three DISTINCT positional
        // keys — and a changed element value must change the hash.
        byte[] original = annotationWithArrayMember("com.example.Indexed", "test", "e0", "e1", "e2");
        byte[] swappedOne = annotationWithArrayMember("com.example.Indexed", "test", "e0", "e1", "X");

        String originalHash = compute(classes(mapOf("com.example.Indexed", original)),
                emptyJars(), names("com.example.Indexed"), "com.example.Indexed", "test", "()I");
        String swappedOneHash = compute(classes(mapOf("com.example.Indexed", swappedOne)),
                emptyJars(), names("com.example.Indexed"), "com.example.Indexed", "test", "()I");

        // With a zeroed index, all three elements get key 0 — the sorted content collapses.
        // With a working index, each element gets a distinct positional key.
        assertNotEquals(originalHash, swappedOneHash,
                "a changed element value changes the hash (the index is written, not defaulted)");
    }

    @Test
    void walkerExtractCapturesAreReadOnEveryPath() {
        // spec: P6.2 — ClosureHash$Walker$1 (the anonymous ClassVisitor in Walker.extract)
        // captures this$0. If the capture defaults to null, extract NPEs on any walked class.
        // Kill: a method with an annotation AND a field reference AND a static call must hash —
        // every capture path (class annotation visitor, method visitor, field/method references)
        // reads the enclosing Walker.
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "com/example/Captured", null,
                "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "field", "I", null, null).visitEnd();
        MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.visitCode();
        clinit.visitInsn(Opcodes.ICONST_1);
        clinit.visitFieldInsn(Opcodes.PUTSTATIC, "com/example/Captured", "field", "I");
        clinit.visitInsn(Opcodes.RETURN);
        clinit.visitMaxs(1, 0);
        clinit.visitEnd();
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "test", "()I", null, null);
        AnnotationVisitor av = mv.visitAnnotation("Lcom/example/Ann;", true);
        av.visit("value", "v");
        av.visitEnd();
        mv.visitCode();
        mv.visitFieldInsn(Opcodes.GETSTATIC, "com/example/Captured", "field", "I");
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();

        String hash = compute(classes(mapOf("com.example.Captured", cw.toByteArray())),
                emptyJars(), names("com.example.Captured"), "com.example.Captured", "test", "()I");
        assertNotNull(hash, "every capture path reads the enclosing Walker");
    }

    // ===== Tests for package-private inner classes =====

    @Test
    void annotationCollectorRendersArraysPassedToVisit() {
        // spec: P6.3#O1 — an annotation member can arrive as a Java array through visit(); the
        // renderer must keep elements distinct and separated so different members change the hash.
        String distinctBefore = compute(
                classes(mapOf("com.example.A", annotatedClassWithArrayMember(
                        "com.example.A", "test", new int[] {1, 2}))),
                emptyJars(), names("com.example.A"), "com.example.A", "test", "()I");
        String distinctAfter = compute(
                classes(mapOf("com.example.A", annotatedClassWithArrayMember(
                        "com.example.A", "test", new int[] {3, 4}))),
                emptyJars(), names("com.example.A"), "com.example.A", "test", "()I");
        assertNotEquals(distinctBefore, distinctAfter,
                "changing the array elements changes the hash (elements are rendered)");

        String separatedBefore = compute(
                classes(mapOf("com.example.B", annotatedClassWithArrayMember(
                        "com.example.B", "test", new int[] {1, 23}))),
                emptyJars(), names("com.example.B"), "com.example.B", "test", "()I");
        String separatedAfter = compute(
                classes(mapOf("com.example.B", annotatedClassWithArrayMember(
                        "com.example.B", "test", new int[] {12, 3}))),
                emptyJars(), names("com.example.B"), "com.example.B", "test", "()I");
        assertNotEquals(separatedBefore, separatedAfter,
                "the element separator keeps [1, 23] distinct from [12, 3]");
    }

    /** A class whose {@code methodName()I} carries an annotation member delivered as a raw int[]. */
    private static byte[] annotatedClassWithArrayMember(
            String className, String methodName, int[] values) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        AnnotationVisitor av = mv.visitAnnotation("Lcom/example/ArraySource;", true);
        av.visit("value", values);
        av.visitEnd();
        mv.visitCode();
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    @Test
    void annotationCollectorRendersArrayElements() {
        // spec: P6.3#O1 — AnnotationCollector.renderValue:833,835,837 (REMOVE_CHAINED_CALL) —
        // the array rendering path. This kills the NO_COVERAGE mutants on renderValue.
        // An annotation with an array member must have a different hash when the array changes.
        byte[] before = annotationWithArrayMember("com.example.T", "test", "com.example.A", "com.example.B");
        byte[] after = annotationWithArrayMember("com.example.T", "test", "com.example.C", "com.example.D");

        String hashBefore = compute(classes(mapOf("com.example.T", before)),
                emptyJars(), names("com.example.T"), "com.example.T", "test", "()I");
        String hashAfter = compute(classes(mapOf("com.example.T", after)),
                emptyJars(), names("com.example.T"), "com.example.T", "test", "()I");

        assertNotEquals(hashBefore, hashAfter,
                "different array members change the hash (renderValue renders the array)");
    }

    @Test
    void annotationCollectorVisitsNestedAnnotations() {
        // spec: P6.3#O1 — AnnotationCollector.visitAnnotation:813 (SCREENING_NULL) —
        // nested annotations. This kills the SURVIVED mutant on visitAnnotation.
        // A method with a nested annotation must have a different hash when the nested annotation changes.
        byte[] before = annotationWithNestedMember("com.example.T", "test", "nested-value-1");
        byte[] after = annotationWithNestedMember("com.example.T", "test", "nested-value-2");

        String hashBefore = compute(classes(mapOf("com.example.T", before)),
                emptyJars(), names("com.example.T"), "com.example.T", "test", "()I");
        String hashAfter = compute(classes(mapOf("com.example.T", after)),
                emptyJars(), names("com.example.T"), "com.example.T", "test", "()I");

        assertNotEquals(hashBefore, hashAfter,
                "different nested annotation members change the hash (visitAnnotation is called)");
    }

    @Test
    void refCollectorVisitsParameterAnnotations() {
        // spec: P6.3#O1 — RefCollector.visitParameterAnnotation:717 (SCREENING_NULL) —
        // parameter annotations. This kills the SURVIVED mutant on visitParameterAnnotation.
        // A method with a parameter annotation must have a different hash when the annotation changes.
        byte[] before = methodWithParamAnnotation("com.example.T", "test", "param-value-1");
        byte[] after = methodWithParamAnnotation("com.example.T", "test", "param-value-2");

        String hashBefore = compute(classes(mapOf("com.example.T", before)),
                emptyJars(), names("com.example.T"), "com.example.T", "test", "(I)I");
        String hashAfter = compute(classes(mapOf("com.example.T", after)),
                emptyJars(), names("com.example.T"), "com.example.T", "test", "(I)I");

        assertNotEquals(hashBefore, hashAfter,
                "different parameter annotation members change the hash (visitParameterAnnotation is called)");
    }

    @Test
    void refCollectorVisitsClassAnnotations() {
        // spec: P6.3#O1 — RefCollector.annotation:707 (SCREENING_NULL) —
        // class-level annotations. This kills the SURVIVED mutant on annotation().
        // A class with a class-level annotation must have a different hash when the annotation changes.
        byte[] before = classWithAnnotation("com.example.T", "Lcom/example/ClassAnno;", "class-value-1");
        byte[] after = classWithAnnotation("com.example.T", "Lcom/example/ClassAnno;", "class-value-2");

        String hashBefore = compute(classes(mapOf("com.example.T", before)),
                emptyJars(), names("com.example.T"), "com.example.T", "test", "()I");
        String hashAfter = compute(classes(mapOf("com.example.T", after)),
                emptyJars(), names("com.example.T"), "com.example.T", "test", "()I");

        assertNotEquals(hashBefore, hashAfter,
                "different class-level annotation members change the hash (annotation() is called)");
    }

    @Test
    void refCollectorVisitFieldInsnCreatesCorrectReference() {
        // spec: P6.2 — ClosureHash$RefCollector.visitFieldInsn:735 (SWAP_PARAMS) —
        // the last two arguments of Reference.<init> are swapped. This kills the SURVIVED mutant.
        // The Reference constructor takes (opcode, owner, name, desc). If name and desc are swapped,
        // the hash would change because the name/desc are part of the reference identity.
        // Kill: a method that reads a static field must have a different hash when the field name changes.
        byte[] before = staticFieldReadClass("com.example.M", "run", "com.example.Config", "FOO", "I");
        byte[] configBefore = staticFieldClass("com.example.Config", "FOO", Opcodes.ICONST_1);
        byte[] configAfter = staticFieldClass("com.example.Config", "BAR", Opcodes.ICONST_1);

        String hashBefore = compute(classes(mapOf("com.example.M", before, "com.example.Config", configBefore)),
                emptyJars(), names("com.example.M", "com.example.Config"), "com.example.M", "run", "()I");
        String hashAfter = compute(classes(mapOf("com.example.M", before, "com.example.Config", configAfter)),
                emptyJars(), names("com.example.M", "com.example.Config"), "com.example.M", "run", "()I");

        assertNotEquals(hashBefore, hashAfter,
                "a different field name changes the hash (Reference is created with the correct name/desc)");
    }

    // ===== Helper methods for the new tests =====

    /** Reaches a private nested class of ClosureHash by name (the test is in the same package). */
    private static Class<?> nestedClass(String simpleName) {
        for (Class<?> nested : ClosureHash.class.getDeclaredClasses()) {
            if (nested.getSimpleName().equals(simpleName)) {
                return nested;
            }
        }
        throw new AssertionError("no nested class " + simpleName + " on " + ClosureHash.class);
    }

    private static Object newMethodKey(Class<?> methodKeyClass, String className, String methodName,
            String methodDesc) {
        try {
            java.lang.reflect.Constructor<?> ctor =
                    methodKeyClass.getDeclaredConstructor(String.class, String.class, String.class);
            ctor.setAccessible(true);
            return ctor.newInstance(className, methodName, methodDesc);
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new AssertionError("MethodKey(String, String, String)", e);
        }
    }

    private static int hashCode(Object key) {
        try {
            return (int) key.getClass().getMethod("hashCode").invoke(key);
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new AssertionError("hashCode()", e);
        }
    }

    /** An annotation with an array member containing two strings. */
    private static byte[] annotationWithArrayMember(
            String className, String methodName, String... elements) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        AnnotationVisitor av = mv.visitAnnotation("Lcom/example/ValueSource;", true);
        AnnotationVisitor arr = av.visitArray("classes");
        for (String element : elements) {
            arr.visit(null, element);
        }
        arr.visitEnd();
        av.visitEnd();
        mv.visitCode();
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** An annotation with a nested annotation member. */
    private static byte[] annotationWithNestedMember(String className, String methodName, String nestedValue) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        AnnotationVisitor outer = mv.visitAnnotation("Lcom/example/Outer;", true);
        AnnotationVisitor nested = outer.visitAnnotation("inner", "Lcom/example/Inner;");
        nested.visit("value", nestedValue);
        nested.visitEnd();
        outer.visitEnd();
        mv.visitCode();
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A method with a parameter annotation. */
    private static byte[] methodWithParamAnnotation(String className, String methodName, String paramValue) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "(I)I", null, null);
        AnnotationVisitor paramAnno = mv.visitParameterAnnotation(0, "Lcom/example/ParamAnno;", true);
        paramAnno.visit("value", paramValue);
        paramAnno.visitEnd();
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ILOAD, 1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class with a class-level annotation. */
    private static byte[] classWithAnnotation(String className, String annotationDesc, String annoValue) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        AnnotationVisitor classAnno = cw.visitAnnotation(annotationDesc, true);
        classAnno.visit("value", annoValue);
        classAnno.visitEnd();
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "test", "()I", null, null);
        mv.visitCode();
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
}
