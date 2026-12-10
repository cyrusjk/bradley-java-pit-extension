/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Minimal JSON parser for the delta-log wire format: objects, arrays, strings, longs and
 * {@code null}.
 * It is not a general JSON reader — it exists only to read the log this project writes, so it has no
 * dependency and no tolerance for constructs the writer never emits.
 */
@SuppressWarnings("NullAway") // JSON null is a first-class value; the consumer checks it
public final class Json {

    private final String s;
    private int i;

    private Json(String s) {
        this.s = s;
    }

    public static Object parse(String s) {
        try {
            Json p = new Json(s);
            Object value = p.value();
            p.skipWhitespace();
            if (p.i != s.length()) {
                throw new IllegalArgumentException("trailing data at index " + p.i);
            }
            return value;
        } catch (StringIndexOutOfBoundsException e) {
            throw new IllegalArgumentException("unterminated JSON: " + e.getMessage(), e);
        }
    }

    /** Escape and quote a string for JSON. */
    public static String quote(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 2);
        sb.append('"');
        int i = 0;
        while (i < value.length()) {
            char c = value.charAt(i);
            int advance = 1;
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    // C1 controls and unpaired surrogates are not legal raw in JSON; escape them. A
                    // surrogate pair (high+low) is one code point and passes through verbatim.
                    if (c < 0x20 || (c >= 0x7f && c <= 0x9f)) {
                        escape(sb, c);
                    } else if (Character.isHighSurrogate(c)
                            && i + 1 < value.length()
                            && Character.isLowSurrogate(value.charAt(i + 1))) {
                        sb.append(c).append(value.charAt(i + 1));
                        advance = 2;
                    } else if (Character.isHighSurrogate(c) || Character.isLowSurrogate(c)) {
                        escape(sb, c);
                    } else {
                        sb.append(c);
                    }
            }
            i += advance;
        }
        sb.append('"');
        return sb.toString();
    }

    /** Appends {@code c} as a four-hex-digit {@code \\u} escape. */
    private static void escape(StringBuilder sb, char c) {
        String hex = Integer.toHexString(c);
        sb.append("\\u");
        for (int pad = hex.length(); pad < 4; pad++) {
            sb.append('0');
        }
        sb.append(hex);
    }

    private Object value() {
        skipWhitespace();
        char c = s.charAt(i);
        switch (c) {
            case '{':
                return object();
            case '[':
                return array();
            case '"':
                return string();
            case 't':
                expect("true");
                return true;
            case 'f':
                expect("false");
                return false;
            case 'n':
                expect("null");
                return null;
            default:
                return number();
        }
    }

    private Map<String, Object> object() {
        Map<String, Object> map = new LinkedHashMap<>();
        expect('{');
        skipWhitespace();
        if (peek() == '}') {
            i++;
            return map;
        }
        while (true) {
            skipWhitespace();
            String key = string();
            skipWhitespace();
            expect(':');
            map.put(key, value());
            skipWhitespace();
            char c = s.charAt(i);
            i++;
            if (c == '}') {
                return map;
            }
            if (c != ',') {
                throw new IllegalArgumentException("expected ',' or '}' at index " + (i - 1));
            }
        }
    }

    private List<Object> array() {
        List<Object> list = new ArrayList<>();
        expect('[');
        skipWhitespace();
        if (peek() == ']') {
            i++;
            return list;
        }
        while (true) {
            list.add(value());
            skipWhitespace();
            char c = s.charAt(i);
            i++;
            if (c == ']') {
                return list;
            }
            if (c != ',') {
                throw new IllegalArgumentException("expected ',' or ']' at index " + (i - 1));
            }
        }
    }

    private String string() {
        expect('"');
        StringBuilder sb = new StringBuilder();
        while (true) {
            char c = s.charAt(i);
            i++;
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\\') {
                char e = s.charAt(i);
                i++;
                switch (e) {
                    case '"':
                        sb.append('"');
                        break;
                    case '\\':
                        sb.append('\\');
                        break;
                    case 'n':
                        sb.append('\n');
                        break;
                    case 'r':
                        sb.append('\r');
                        break;
                    case 't':
                        sb.append('\t');
                        break;
                    case 'u':
                        sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                        break;
                    default:
                        throw new IllegalArgumentException("bad escape \\" + e);
                }
            } else {
                sb.append(c);
            }
        }
    }

    private static final Pattern NUMBER =
            Pattern.compile("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?");

    private Object number() {
        int start = i;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (Character.isDigit(c) || c == '-' || c == '.' || c == 'e' || c == 'E' || c == '+') {
                i++;
            } else {
                break;
            }
        }
        String num = s.substring(start, i);
        // The scan is loose (it grabs any digit/sign/separator run); the grammar is strict, so a
        // token like "+5" or "1-2" or an empty run is rejected here, not handed to parseInt.
        if (!NUMBER.matcher(num).matches()) {
            throw new IllegalArgumentException("invalid number at index " + start + ": '" + num + "'");
        }
        if (num.indexOf('.') >= 0 || num.indexOf('e') >= 0 || num.indexOf('E') >= 0) {
            return Double.parseDouble(num);
        }
        // Whole numbers are longs: JSON makes no int/long distinction, and a long field (durationMs)
        // parsed as an int would silently overflow past ~2.1B.
        return Long.parseLong(num);
    }

    private void expect(char c) {
        if (s.charAt(i) != c) {
            throw new IllegalArgumentException("expected '" + c + "' at index " + i);
        }
        i++;
    }

    private void expect(String word) {
        if (!s.startsWith(word, i)) {
            throw new IllegalArgumentException("expected " + word + " at index " + i);
        }
        i += word.length();
    }

    private char peek() {
        return s.charAt(i);
    }

    private void skipWhitespace() {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
    }
}
