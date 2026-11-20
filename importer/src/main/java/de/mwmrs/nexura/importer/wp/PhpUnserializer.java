package de.mwmrs.nexura.importer.wp;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads PHP's {@code serialize()} format as WordPress stores it in {@code wp_options} and
 * {@code wp_usermeta} (SPEC §16.4). Read-only and deliberately small: only {@code N}, {@code b},
 * {@code i}, {@code d}, {@code s} and {@code a}. Objects ({@code O}, {@code C}), references
 * ({@code r}, {@code R}) and enums ({@code E}) are rejected, so nothing in the data can make the
 * importer instantiate or link anything. Input size, nesting depth and element count are bounded.
 *
 * <p>Results: {@code null}, {@link Boolean}, {@link Long}, {@link Double}, {@link String}, and for
 * arrays a {@code Map<Object, Object>} in source order whose keys are {@link Long} or
 * {@link String}.
 */
public final class PhpUnserializer {

    public static final int MAX_BYTES = 1 << 20;
    public static final int MAX_DEPTH = 16;
    public static final int MAX_ELEMENTS = 10_000;

    private final byte[] in;
    private int pos;
    private int elements;

    private PhpUnserializer(byte[] in) {
        this.in = in;
    }

    /** Parses one serialized value that must fill the whole input. */
    public static Object unserialize(String value) {
        if (value == null) {
            throw new PhpFormatException("no input");
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) {
            throw new PhpFormatException("input larger than " + MAX_BYTES + " bytes");
        }
        PhpUnserializer parser = new PhpUnserializer(bytes);
        Object result = parser.value(0);
        if (parser.pos != bytes.length) {
            throw new PhpFormatException("trailing data at " + parser.pos);
        }
        return result;
    }

    /** True if the value looks serialized, like WordPress' {@code is_serialized()} (strict). */
    public static boolean looksSerialized(String value) {
        if (value == null) {
            return false;
        }
        String v = value.strip();
        if (v.equals("N;")) {
            return true;
        }
        if (v.length() < 4 || v.charAt(1) != ':') {
            return false;
        }
        char last = v.charAt(v.length() - 1);
        return switch (v.charAt(0)) {
            case 's' -> last == ';' && v.charAt(v.length() - 2) == '"';
            case 'a', 'O', 'C', 'E' -> last == '}' || last == ';';
            case 'b', 'i', 'd' -> last == ';';
            default -> false;
        };
    }

    private Object value(int depth) {
        if (depth > MAX_DEPTH) {
            throw new PhpFormatException("nested deeper than " + MAX_DEPTH);
        }
        if (++elements > MAX_ELEMENTS) {
            throw new PhpFormatException("more than " + MAX_ELEMENTS + " elements");
        }
        byte type = next();
        if (type == 'N') {
            expect(';');
            return null;
        }
        expect(':');
        return switch (type) {
            case 'b' -> {
                long b = integer(';');
                if (b != 0 && b != 1) {
                    throw new PhpFormatException("invalid boolean at " + pos);
                }
                yield b == 1;
            }
            case 'i' -> integer(';');
            case 'd' -> decimal();
            case 's' -> string();
            case 'a' -> array(depth);
            default -> throw new PhpFormatException("unsupported type '" + (char) type + "' at " + (pos - 1));
        };
    }

    private String string() {
        long length = integer(':');
        if (length < 0 || length > in.length - pos - 3) {
            throw new PhpFormatException("invalid string length at " + pos);
        }
        expect('"');
        String s = new String(in, pos, (int) length, StandardCharsets.UTF_8);
        pos += (int) length;
        expect('"');
        expect(';');
        return s;
    }

    private Map<Object, Object> array(int depth) {
        long count = integer(':');
        if (count < 0 || count > MAX_ELEMENTS) {
            throw new PhpFormatException("invalid array size at " + pos);
        }
        expect('{');
        Map<Object, Object> map = new LinkedHashMap<>();
        for (long i = 0; i < count; i++) {
            Object key = value(depth + 1);
            if (!(key instanceof Long) && !(key instanceof String)) {
                throw new PhpFormatException("invalid array key at " + pos);
            }
            map.put(key, value(depth + 1));
        }
        expect('}');
        return Collections.unmodifiableMap(map);
    }

    private long integer(char terminator) {
        int start = pos;
        if (pos < in.length && (in[pos] == '-' || in[pos] == '+')) {
            pos++;
        }
        int digits = pos;
        while (pos < in.length && in[pos] >= '0' && in[pos] <= '9') {
            pos++;
        }
        if (pos == digits || pos - digits > 18) {
            throw new PhpFormatException("invalid number at " + start);
        }
        long value = Long.parseLong(new String(in, start, pos - start, StandardCharsets.US_ASCII));
        expect(terminator);
        return value;
    }

    private double decimal() {
        int start = pos;
        while (pos < in.length && in[pos] != ';' && pos - start < 64) {
            pos++;
        }
        String text = new String(in, start, pos - start, StandardCharsets.US_ASCII);
        expect(';');
        return switch (text) {
            case "INF" -> Double.POSITIVE_INFINITY;
            case "-INF" -> Double.NEGATIVE_INFINITY;
            case "NAN" -> Double.NaN;
            default -> {
                if (!text.matches("[-+]?[0-9]*\\.?[0-9]+([eE][-+]?[0-9]+)?")) {
                    throw new PhpFormatException("invalid float at " + start);
                }
                yield Double.parseDouble(text);
            }
        };
    }

    private byte next() {
        if (pos >= in.length) {
            throw new PhpFormatException("unexpected end of input");
        }
        return in[pos++];
    }

    private void expect(char c) {
        if (next() != c) {
            throw new PhpFormatException("expected '" + c + "' at " + (pos - 1));
        }
    }

    /** The keys of an array whose value is {@code true}, e.g. the roles in {@code wp_capabilities}. */
    public static List<String> trueKeys(Object array) {
        List<String> keys = new ArrayList<>();
        if (array instanceof Map<?, ?> map) {
            map.forEach((k, v) -> {
                if (k instanceof String key && (Boolean.TRUE.equals(v) || v instanceof Long l && l != 0
                        || "1".equals(v))) {
                    keys.add(key);
                }
            });
        }
        return keys;
    }
}
