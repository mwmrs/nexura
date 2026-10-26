import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Build helper (run with the Java source launcher): writes the Tailwind entry file that imports
 * the theme stylesheet and turns the "tokens" of theme.json into CSS custom properties in
 * {@code @theme} (SPEC §10.2), e.g. tokens.color.primary becomes --color-primary.
 *
 * <p>Usage: {@code java Tokens.java <theme.json> <theme.css> <output.css>}
 *
 * <p>Only the token object is read; it holds nested objects of strings. A small parser is enough
 * and keeps the theme build free of dependencies.
 */
public class Tokens {

    public static void main(String[] args) throws IOException {
        String json = Files.readString(Path.of(args[0]), StandardCharsets.UTF_8);
        Path stylesheet = Path.of(args[1]).toAbsolutePath();
        Map<String, Object> theme = new Parser(json).object();
        StringBuilder css = new StringBuilder("/* Generated from theme.json by build/Tokens.java. Do not edit. */\n")
                .append("@import \"").append(stylesheet.toString().replace('\\', '/')).append("\";\n\n@theme static {\n");
        if (theme.get("tokens") instanceof Map<?, ?> tokens) {
            write("-", tokens, css);
        }
        css.append("}\n");
        Files.createDirectories(Path.of(args[2]).toAbsolutePath().getParent());
        Files.writeString(Path.of(args[2]), css, StandardCharsets.UTF_8);
    }

    private static void write(String prefix, Map<?, ?> tokens, StringBuilder css) {
        tokens.forEach((key, value) -> {
            String name = prefix + "-" + key;
            if (!String.valueOf(key).matches("[a-z0-9-]+")) {
                throw new IllegalArgumentException("invalid token name " + name);
            }
            if (value instanceof Map<?, ?> nested) {
                write(name, nested, css);
            } else if (value instanceof String text && !text.matches(".*[;{}<>\\\\].*")) {
                css.append("  ").append(name).append(": ").append(text).append(";\n");
            } else {
                throw new IllegalArgumentException("invalid token value for " + name);
            }
        });
    }

    /** Minimal JSON parser: objects, arrays, strings, numbers, booleans, null. */
    private static final class Parser {

        private final String text;
        private int pos;

        Parser(String text) {
            this.text = text;
        }

        Map<String, Object> object() {
            Map<String, Object> map = new LinkedHashMap<>();
            expect('{');
            if (peek() == '}') {
                pos++;
                return map;
            }
            do {
                String key = string();
                expect(':');
                map.put(key, value());
            } while (consume(','));
            expect('}');
            return map;
        }

        private Object value() {
            char ch = peek();
            if (ch == '{') {
                return object();
            }
            if (ch == '"') {
                return string();
            }
            if (ch == '[') {
                pos++;
                List<Object> list = new ArrayList<>();
                if (peek() != ']') {
                    do {
                        list.add(value());
                    } while (consume(','));
                }
                expect(']');
                return list;
            }
            int start = pos;
            while (pos < text.length() && "-+.0123456789eEtruefalsn".indexOf(text.charAt(pos)) >= 0) {
                pos++;
            }
            return text.substring(start, pos);
        }

        private String string() {
            expect('"');
            StringBuilder out = new StringBuilder();
            while (text.charAt(pos) != '"') {
                char ch = text.charAt(pos++);
                if (ch == '\\') {
                    char escaped = text.charAt(pos++);
                    switch (escaped) {
                        case 'n' -> out.append('\n');
                        case 't' -> out.append('\t');
                        case 'u' -> {
                            out.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                            pos += 4;
                        }
                        default -> out.append(escaped);
                    }
                } else {
                    out.append(ch);
                }
            }
            pos++;
            return out.toString();
        }

        private char peek() {
            while (Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
            return text.charAt(pos);
        }

        private boolean consume(char ch) {
            if (peek() == ch) {
                pos++;
                return true;
            }
            return false;
        }

        private void expect(char ch) {
            if (peek() != ch) {
                throw new IllegalArgumentException("expected '" + ch + "' at " + pos);
            }
            pos++;
        }
    }
}
