package de.mwmrs.nexura.importer.convert;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses serialized Gutenberg content into blocks, like WordPress' {@code WP_Block_Parser}:
 * {@code <!-- wp:name {"json"} -->…<!-- /wp:name -->} and self-closing {@code <!-- wp:name /-->};
 * HTML outside of blocks becomes {@link Block#FREEFORM}. Stray closers are ignored, unclosed
 * blocks are closed at the end. Nesting is limited to {@value #MAX_DEPTH} levels.
 */
public final class GutenbergParser {

    static final int MAX_DEPTH = 32;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern DELIMITER = Pattern.compile(
            "<!--\\s+(/)?wp:([a-z][a-z0-9_-]*/)?([a-z][a-z0-9_-]*)\\s+(\\{.*?}\\s+)?(/)?-->", Pattern.DOTALL);

    private GutenbergParser() {
    }

    private static final class Open {
        final String name;
        final ObjectNode attrs;
        final List<Block> inner = new ArrayList<>();
        final List<String> content = new ArrayList<>();

        Open(String name, ObjectNode attrs) {
            this.name = name;
            this.attrs = attrs;
        }

        Block close() {
            return new Block(name, attrs, List.copyOf(inner), java.util.Collections.unmodifiableList(new ArrayList<>(content)));
        }
    }

    public static List<Block> parse(String content) {
        List<Block> output = new ArrayList<>();
        if (content == null || content.isEmpty()) {
            return output;
        }
        Deque<Open> stack = new ArrayDeque<>();
        Matcher m = DELIMITER.matcher(content);
        int pos = 0;
        while (m.find()) {
            text(content.substring(pos, m.start()), stack, output);
            pos = m.end();
            boolean closer = m.group(1) != null;
            boolean selfClosing = m.group(5) != null;
            String name = (m.group(2) == null ? "core/" : m.group(2)) + m.group(3);
            if (closer) {
                if (stack.stream().anyMatch(o -> o.name.equals(name))) {
                    Open closed;
                    do {
                        closed = stack.pop();
                        add(closed.close(), stack, output);
                    } while (!closed.name.equals(name));
                }
                continue;
            }
            ObjectNode attrs = attrs(m.group(4));
            if (selfClosing) {
                add(new Block(name, attrs, List.of(), List.of()), stack, output);
            } else if (stack.size() >= MAX_DEPTH) {
                // too deep: treat the delimiter as text of the enclosing block
                text(m.group(), stack, output);
            } else {
                stack.push(new Open(name, attrs));
            }
        }
        text(content.substring(pos), stack, output);
        while (!stack.isEmpty()) {
            add(stack.pop().close(), stack, output);
        }
        return output;
    }

    private static void text(String text, Deque<Open> stack, List<Block> output) {
        if (text.isEmpty()) {
            return;
        }
        if (stack.isEmpty()) {
            if (!text.isBlank()) {
                output.add(new Block(Block.FREEFORM, JsonNodeFactory.instance.objectNode(), List.of(), List.of(text)));
            }
        } else {
            stack.peek().content.add(text);
        }
    }

    private static void add(Block block, Deque<Open> stack, List<Block> output) {
        if (stack.isEmpty()) {
            output.add(block);
        } else {
            stack.peek().inner.add(block);
            stack.peek().content.add(null);
        }
    }

    private static ObjectNode attrs(String json) {
        if (json == null) {
            return JsonNodeFactory.instance.objectNode();
        }
        try {
            JsonNode node = JSON.readTree(json.strip());
            return node instanceof ObjectNode object ? object : JsonNodeFactory.instance.objectNode();
        } catch (JsonProcessingException e) {
            return JsonNodeFactory.instance.objectNode();
        }
    }
}
