/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.sets;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The sets file of contract P8.4: named mutation sets on the P8.2/P3.3 TOML grammar — a
 * {@code [sets]} table (or dotted {@code sets.} keys), each key a set name, each value a quoted
 * string of comma-separated member names. A malformed file fails loudly with an
 * {@link IllegalArgumentException} naming the offending line or key. Sets are read once, at the
 * moment the mutator registry is built; declaration order is preserved.
 */
public final class MutatorSetsConfig {

    private static final String TABLE = "sets";
    private static final String PREFIX = "sets.";

    private final Map<String, List<String>> sets;

    private MutatorSetsConfig(Map<String, List<String>> sets) {
        this.sets = sets;
    }

    /** Parses and validates a sets file (contract P8.4); an unreadable file names the path. */
    public static MutatorSetsConfig load(Path file) {
        try {
            return parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalArgumentException("cannot read mutator sets file " + file, e);
        }
    }

    static MutatorSetsConfig parse(String text) {
        Map<String, List<String>> sets = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        String table = "";
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            int lineNo = i + 1;
            String line = stripComment(lines[i]).trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("[")) {
                table = parseTable(line, lineNo);
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                throw invalid(lineNo, "expected 'key = value'");
            }
            String key = line.substring(0, eq).trim();
            String fullKey = table.isEmpty() ? key : table + "." + key;
            String setName;
            if (TABLE.equals(table)) {
                setName = key;
            } else if (fullKey.startsWith(PREFIX)) {
                setName = fullKey.substring(PREFIX.length());
            } else {
                throw invalid(lineNo, "unknown config key '" + fullKey + "'");
            }
            validateSetName(setName, lineNo);
            if (!seen.add(setName)) {
                throw invalid(lineNo, "duplicate mutator set '" + setName + "'");
            }
            String rawValue = line.substring(eq + 1).trim();
            sets.put(setName, members(rawValue, setName, lineNo));
        }
        return new MutatorSetsConfig(sets);
    }

    /** The member names of a defined set, in declaration order. */
    public List<String> membersOf(String name) {
        return sets.get(name);
    }

    /** The defined set names, in declaration order. */
    public List<String> setNames() {
        return List.copyOf(sets.keySet());
    }

    private static String parseTable(String line, int lineNo) {
        if (!line.endsWith("]")) {
            throw invalid(lineNo, "malformed table header");
        }
        String table = line.substring(1, line.length() - 1).trim();
        if (!TABLE.equals(table)) {
            throw invalid(lineNo, "unknown table '" + table + "'");
        }
        return table;
    }

    private static void validateSetName(String name, int lineNo) {
        if (name.isEmpty()) {
            throw invalid(lineNo, "expected a set name");
        }
        if (name.chars().anyMatch(c -> Character.isWhitespace(c) || ',' == c)) {
            throw invalid(lineNo,
                    "mutator set name '" + name + "' must be a single token (no whitespace or comma)");
        }
    }

    private static List<String> members(String raw, String setName, int lineNo) {
        String value = stringValue(raw, setName, lineNo);
        List<String> members = new ArrayList<>();
        for (String member : value.split(",", -1)) {
            String trimmed = member.trim();
            if (trimmed.isEmpty()) {
                throw invalid(lineNo, "empty member in mutator set '" + setName + "'");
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
        return '"' == quote ? unescape(body, key, lineNo) : body;
    }

    private static String unescape(String body, String key, int lineNo) {
        StringBuilder out = new StringBuilder(body.length());
        int i = 0;
        while (i < body.length()) {
            char c = body.charAt(i);
            i++;
            if ('"' == c) {
                throw invalid(lineNo, "unescaped quote in string for '" + key + "'");
            }
            if ('\\' != c) {
                out.append(c);
                continue;
            }
            if (i >= body.length()) {
                throw invalid(lineNo, "trailing escape in string for '" + key + "'");
            }
            char escaped = body.charAt(i);
            i++;
            switch (escaped) {
                case '\\': out.append('\\'); break;
                case '"': out.append('"'); break;
                case 'n': out.append('\n'); break;
                case 't': out.append('\t'); break;
                default:
                    throw invalid(lineNo, "unsupported escape in string for '" + key + "'");
            }
        }
        return out.toString();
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
        return new IllegalArgumentException("mutator sets line " + lineNo + ": " + message);
    }
}