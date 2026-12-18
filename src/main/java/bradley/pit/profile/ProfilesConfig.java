/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.profile;

import bradley.pit.report.ReportConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The profiles file of contract P8.5: named per-environment runs on the P8.2/P3.3 TOML grammar.
 * Every profile lives in a {@code [profiles.<name>]} table (or a {@code [profiles.<name>.<table>]}
 * subtable); inside it, {@code mutators} is the required comma-separated member list and every
 * other key is a P8.2/P3.3 config key validated by {@link ReportConfig}. Errors name the offending
 * line in the profiles file.
 */
public final class ProfilesConfig {

    private static final String PREFIX = "profiles.";

    /** One named profile: its mutator members and its config overlay. */
    public static final class Profile {
        private final List<String> mutators;
        private final ReportConfig config;

        private Profile(List<String> mutators, ReportConfig config) {
            this.mutators = List.copyOf(mutators);
            this.config = config;
        }

        public List<String> mutators() {
            return mutators;
        }

        public ReportConfig config() {
            return config;
        }
    }

    private final Map<String, Profile> profiles;

    private ProfilesConfig(Map<String, Profile> profiles) {
        this.profiles = profiles;
    }

    /** Parses and validates a profiles file (contract P8.5); an unreadable file names the path. */
    public static ProfilesConfig load(Path file) {
        try {
            return parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalArgumentException("cannot read Bradley profiles file " + file, e);
        }
    }

    static ProfilesConfig parse(String text) {
        String[] rawLines = text.split("\n", -1);
        Map<String, List<String>> mutators = new LinkedHashMap<>();
        Map<String, Integer> firstLine = new LinkedHashMap<>();
        Map<String, List<Entry>> bodies = new LinkedHashMap<>();
        Set<String> headersSeen = new HashSet<>();
        String current = null;
        String inner = "";
        for (int i = 0; i < rawLines.length; i++) {
            int lineNo = i + 1;
            String line = stripComment(rawLines[i]).trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("[")) {
                String[] header = parseHeader(line, lineNo);
                current = header[0];
                inner = header[1];
                if (!headersSeen.add(line)) {
                    throw invalid(lineNo, "duplicate profile table '" + line + "'");
                }
                firstLine.putIfAbsent(current, lineNo);
                mutators.putIfAbsent(current, null);
                bodies.putIfAbsent(current, new ArrayList<>());
                if (!inner.isEmpty()) {
                    bodies.get(current).add(new Entry(lineNo, "[" + inner + "]"));
                }
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                throw invalid(lineNo, "expected 'key = value'");
            }
            String key = line.substring(0, eq).trim();
            String rawValue = line.substring(eq + 1).trim();
            if (null == current) {
                throw invalid(lineNo, "unknown key '" + key + "' outside a [profiles.<name>] table");
            }
            if (inner.isEmpty() && "mutators".equals(key)) {
                if (null != mutators.get(current)) {
                    throw invalid(lineNo, "duplicate mutators key in profile '" + current + "'");
                }
                mutators.put(current, members(rawValue, current, lineNo));
            } else {
                bodies.get(current).add(new Entry(lineNo, line));
            }
        }
        Map<String, Profile> profiles = new LinkedHashMap<>();
        for (Map.Entry<String, List<Entry>> e : bodies.entrySet()) {
            String name = e.getKey();
            List<String> members = mutators.get(name);
            if (null == members) {
                throw invalid(firstLine.get(name),
                        "profile '" + name + "' defines no mutators key");
            }
            String[] configLines = new String[rawLines.length];
            java.util.Arrays.fill(configLines, "");
            for (Entry entry : e.getValue()) {
                configLines[entry.lineNo() - 1] = entry.content();
            }
            ReportConfig config = ReportConfig.parse(String.join("\n", configLines));
            profiles.put(name, new Profile(members, config));
        }
        return new ProfilesConfig(profiles);
    }

    /** Returns {profile name, subtable-or-empty} for a {@code [profiles.<name>(.<table>)]} header. */
    private static String[] parseHeader(String line, int lineNo) {
        if (!line.endsWith("]")) {
            throw invalid(lineNo, "malformed table header");
        }
        String header = line.substring(1, line.length() - 1).trim();
        if (!header.startsWith(PREFIX)) {
            throw invalid(lineNo, "unknown table '" + header + "'");
        }
        String rest = header.substring(PREFIX.length());
        if (rest.isEmpty()) {
            throw invalid(lineNo, "expected a profile name after 'profiles.'");
        }
        int dot = rest.indexOf('.');
        String name = dot < 0 ? rest : rest.substring(0, dot);
        String inner = dot < 0 ? "" : rest.substring(dot + 1);
        if (name.isEmpty() || name.chars().anyMatch(
                c -> Character.isWhitespace(c) || ',' == c || '.' == c)) {
            throw invalid(lineNo,
                    "profile name '" + name + "' must be a single token (no whitespace, comma or dot)");
        }
        if (dot >= 0 && inner.isEmpty()) {
            throw invalid(lineNo, "expected a config table after 'profiles." + name + ".'");
        }
        return new String[] {name, inner};
    }

    private static List<String> members(String raw, String profile, int lineNo) {
        String value = stringValue(raw, "mutators", lineNo);
        List<String> members = new ArrayList<>();
        for (String member : value.split(",", -1)) {
            String trimmed = member.trim();
            if (trimmed.isEmpty()) {
                throw invalid(lineNo, "empty member in profile '" + profile + "'");
            }
            members.add(trimmed);
        }
        return List.copyOf(members);
    }

    /** A non-blank quoted string value, on the P8.2 grammar. */
    private static String stringValue(String raw, String key, int lineNo) {
        if (raw.length() < 2) {
            throw invalid(lineNo, "expected quoted string for '" + key + "'");
        }
        char quote = raw.charAt(0);
        if ('"' != quote && '\'' != quote) {
            throw invalid(lineNo, "expected quoted string for '" + key + "', got: " + raw);
        }
        if (raw.charAt(raw.length() - 1) != quote) {
            throw invalid(lineNo, "unterminated string for '" + key + "'");
        }
        String body = raw.substring(1, raw.length() - 1);
        if (body.isBlank()) {
            throw invalid(lineNo, "'" + key + "' must not be blank");
        }
        return body;
    }

    private static String stripComment(String line) {
        char quote = 0;
        int i = 0;
        while (i < line.length()) {
            char c = line.charAt(i);
            i++;
            if (0 != quote) {
                if ('"' == quote && '\\' == c) {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if ('"' == c || '\'' == c) {
                quote = c;
            } else if ('#' == c) {
                return line.substring(0, i - 1);
            }
        }
        return line;
    }

    private static IllegalArgumentException invalid(int lineNo, String message) {
        return new IllegalArgumentException("profiles line " + lineNo + ": " + message);
    }

    /** The defined profile names, in declaration order. */
    public List<String> profileNames() {
        return List.copyOf(profiles.keySet());
    }

    /** The named profile, or {@code null} when no such profile is defined. */
    public @Nullable Profile profile(String name) {
        return profiles.get(name);
    }

    /**
     * The defined profile names present in a configured {@code --mutators} selection, in selection
     * order. The selection may be {@code null} (no mutators configured).
     */
    public List<String> profileNamesIn(@Nullable Collection<String> configuredMutators) {
        if (null == configuredMutators) {
            return new ArrayList<>();
        }
        List<String> selected = new ArrayList<>();
        for (String name : configuredMutators) {
            if (profiles.containsKey(name)) {
                selected.add(name);
            }
        }
        return selected;
    }

    private static final class Entry {
        private final int lineNo;
        private final String content;

        private Entry(int lineNo, String content) {
            this.lineNo = lineNo;
            this.content = content;
        }

        int lineNo() {
            return lineNo;
        }

        String content() {
            return content;
        }
    }
}
