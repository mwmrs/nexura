package de.mwmrs.nexura.core.render;

import com.fasterxml.jackson.databind.JsonNode;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.html.UrlPolicy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Allowlist schema for editor documents (SPEC §7.1, §7.2): permitted nodes, attributes, marks and
 * nesting, plus size limits. The {@code html} block is only accepted from admins.
 *
 * <p>Attributes that are not declared must be absent or null; Tiptap emits some attributes with
 * null defaults.
 */
public final class DocumentSchema {

    static final int MAX_DEPTH = 24;
    static final int MAX_NODES = 20_000;
    static final int MAX_TEXT = 100_000;

    /** What a node may contain. */
    enum Children {
        NONE,
        INLINE,
        TEXT,
        BLOCKS,
        LIST_ITEMS,
        TABLE_ROWS,
        TABLE_CELLS,
        COLUMNS
    }

    record Attr(boolean required, String description, Predicate<JsonNode> valid) {
    }

    record NodeSpec(Children children, Map<String, Attr> attrs) {
    }

    private static final Pattern UUID_FORMAT = Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");
    private static final Pattern LANGUAGE = Pattern.compile("^[a-z0-9+#.-]{1,30}$");

    private static final Attr ALIGN = optional("content, wide or full",
            n -> n.isTextual() && Align.parse(n.asText()).isPresent());

    static final Set<String> BLOCKS = Set.of("paragraph", "heading", "bulletList", "orderedList", "blockquote",
            "codeBlock", "horizontalRule", "image", "gallery", "audio", "video", "embed", "table", "columns", "callout", "button",
            "html");
    static final Set<String> INLINE = Set.of("text", "hardBreak");
    static final Set<String> MARKS = Set.of("bold", "italic", "underline", "strike", "code", "link", "highlight",
            "subscript", "superscript");

    /** Node types that have a block partial {@code blocks/<type>}. */
    public static Set<String> blockTypes() {
        return NODES.keySet().stream().filter(type -> !type.equals("doc") && !INLINE.contains(type))
                .collect(Collectors.toUnmodifiableSet());
    }

    static final Map<String, NodeSpec> NODES = Map.ofEntries(
            Map.entry("doc", node(Children.BLOCKS)),
            Map.entry("paragraph", node(Children.INLINE)),
            Map.entry("heading", node(Children.INLINE,
                    "level", required("an integer from 2 to 6", n -> n.isInt() && n.asInt() >= 2 && n.asInt() <= 6))),
            Map.entry("bulletList", node(Children.LIST_ITEMS)),
            Map.entry("orderedList", node(Children.LIST_ITEMS,
                    "start", optional("a positive integer", n -> n.isInt() && n.asInt() >= 1))),
            Map.entry("listItem", node(Children.BLOCKS)),
            Map.entry("blockquote", node(Children.BLOCKS)),
            Map.entry("codeBlock", node(Children.TEXT,
                    "language", optional("a language name", n -> n.isTextual() && LANGUAGE.matcher(n.asText()).matches()))),
            Map.entry("horizontalRule", node(Children.NONE)),
            Map.entry("image", node(Children.NONE,
                    "mediaId", required("a media UUID", DocumentSchema::isUuid),
                    "alt", optional("text", n -> isText(n, 500)),
                    "caption", optional("text", n -> isText(n, 1000)),
                    "align", ALIGN)),
            Map.entry("gallery", node(Children.NONE,
                    "mediaIds", required("1 to 50 media UUIDs", DocumentSchema::isUuidList),
                    "columns", optional("an integer from 2 to 4", n -> n.isInt() && n.asInt() >= 2 && n.asInt() <= 4),
                    "align", ALIGN)),
            Map.entry("audio", node(Children.NONE,
                    "mediaId", required("a media UUID", DocumentSchema::isUuid),
                    "caption", optional("text", n -> isText(n, 1000)))),
            Map.entry("video", node(Children.NONE,
                    "mediaId", required("a media UUID", DocumentSchema::isUuid),
                    "caption", optional("text", n -> isText(n, 1000)),
                    "align", ALIGN)),
            Map.entry("embed", node(Children.NONE,
                    "url", required("a YouTube or Vimeo URL", n -> n.isTextual() && Embeds.parse(n.asText()).isPresent()),
                    "caption", optional("text", n -> isText(n, 1000)),
                    // Height in pixels at content width (charts); the theme may adjust it.
                    "height", optional("an integer from 50 to 3000", n -> n.isInt() && n.asInt() >= 50 && n.asInt() <= 3000),
                    "title", optional("text", n -> isText(n, 200)),
                    "align", ALIGN)),
            Map.entry("table", node(Children.TABLE_ROWS, "align", ALIGN)),
            Map.entry("tableRow", node(Children.TABLE_CELLS)),
            Map.entry("tableHeader", cell()),
            Map.entry("tableCell", cell()),
            Map.entry("columns", node(Children.COLUMNS, "align", ALIGN)),
            Map.entry("column", node(Children.BLOCKS)),
            Map.entry("callout", node(Children.BLOCKS,
                    "variant", required("info, warning or success",
                            n -> n.isTextual() && Set.of("info", "warning", "success").contains(n.asText())))),
            Map.entry("button", node(Children.NONE,
                    "text", required("1 to 200 characters", n -> isText(n, 200) && !n.asText().isBlank()),
                    "url", required("an http, https, mailto or relative URL",
                            n -> n.isTextual() && UrlPolicy.check(n.asText()).isPresent()),
                    "variant", optional("primary or secondary",
                            n -> n.isTextual() && Set.of("primary", "secondary").contains(n.asText())))),
            Map.entry("html", node(Children.NONE,
                    "html", required("HTML up to 100000 characters", n -> isText(n, MAX_TEXT)))),
            Map.entry("text", node(Children.NONE)),
            Map.entry("hardBreak", node(Children.NONE)));

    private DocumentSchema() {
    }

    /**
     * Validates a document stored by a user with the given role.
     *
     * @throws InvalidDocumentException with all violations found
     */
    public static void validate(JsonNode document, Role authorRole) {
        List<String> errors = check(document, authorRole);
        if (!errors.isEmpty()) {
            throw new InvalidDocumentException(errors);
        }
    }

    /**
     * The media that images, galleries, audio and video of the document refer to, in document order and without
     * duplicates. Values that are no UUID are skipped (validation reports them).
     */
    public static Set<UUID> mediaIds(JsonNode document) {
        Set<UUID> ids = new LinkedHashSet<>();
        collectMedia(document, ids, 0);
        return ids;
    }

    private static void collectMedia(JsonNode node, Set<UUID> ids, int depth) {
        if (node == null || depth > MAX_DEPTH) {
            return;
        }
        switch (node.path("type").asText()) {
            case "image", "audio", "video" -> addUuid(node.path("attrs").get("mediaId"), ids);
            case "gallery" -> node.path("attrs").path("mediaIds").forEach(id -> addUuid(id, ids));
            default -> node.path("content").forEach(child -> collectMedia(child, ids, depth + 1));
        }
    }

    private static void addUuid(JsonNode value, Set<UUID> ids) {
        if (value != null && isUuid(value)) {
            ids.add(UUID.fromString(value.asText()));
        }
    }

    /** All violations; empty if the document is valid. */
    public static List<String> check(JsonNode document, Role authorRole) {
        Walker walker = new Walker(authorRole);
        if (document == null || !document.isObject() || !"doc".equals(document.path("type").asText())) {
            return List.of("/: must be an object of type doc");
        }
        walker.node(document, "", 0);
        return walker.errors;
    }

    private static final class Walker {

        private final Role authorRole;
        private final List<String> errors = new ArrayList<>();
        private int nodes;

        Walker(Role authorRole) {
            this.authorRole = authorRole;
        }

        void node(JsonNode node, String path, int depth) {
            if (++nodes > MAX_NODES) {
                if (nodes == MAX_NODES + 1) {
                    errors.add(path + ": document has more than " + MAX_NODES + " nodes");
                }
                return;
            }
            if (depth > MAX_DEPTH) {
                errors.add(path + ": nested deeper than " + MAX_DEPTH + " levels");
                return;
            }
            String type = node.path("type").asText();
            NodeSpec spec = NODES.get(type);
            if (spec == null) {
                errors.add(path + ": unknown node type '" + type + "'");
                return;
            }
            if (type.equals("html") && authorRole != Role.ADMIN) {
                errors.add(path + ": the html block is reserved for admins");
            }
            checkKeys(node, path, Set.of("type", "attrs", "content", "marks", "text"));
            attrs(node.get("attrs"), spec.attrs(), path);
            if (type.equals("text")) {
                text(node, path);
            } else if (node.has("text") || node.has("marks")) {
                errors.add(path + ": only text nodes have text and marks");
            }
            children(node, type, spec.children(), path, depth);
        }

        private void text(JsonNode node, String path) {
            JsonNode text = node.get("text");
            if (text == null || !text.isTextual() || text.asText().isEmpty() || text.asText().length() > MAX_TEXT) {
                errors.add(path + "/text: must be non-empty text up to " + MAX_TEXT + " characters");
            }
            JsonNode marks = node.get("marks");
            if (marks == null || marks.isNull()) {
                return;
            }
            if (!marks.isArray()) {
                errors.add(path + "/marks: must be an array");
                return;
            }
            for (int i = 0; i < marks.size(); i++) {
                mark(marks.get(i), path + "/marks/" + i);
            }
        }

        private void mark(JsonNode mark, String path) {
            String type = mark.path("type").asText();
            if (!MARKS.contains(type)) {
                errors.add(path + ": unknown mark '" + type + "'");
                return;
            }
            checkKeys(mark, path, Set.of("type", "attrs"));
            Map<String, Attr> attrs = type.equals("link")
                    ? Map.of(
                            "href", required("an http, https, mailto or relative URL",
                                    n -> n.isTextual() && UrlPolicy.check(n.asText()).isPresent()),
                            "target", optional("_blank", n -> n.isTextual() && n.asText().equals("_blank")))
                    : Map.of();
            attrs(mark.get("attrs"), attrs, path);
        }

        private void children(JsonNode node, String type, Children allowed, String path, int depth) {
            JsonNode content = node.get("content");
            if (content == null || content.isNull()) {
                if (allowed == Children.BLOCKS || allowed == Children.LIST_ITEMS || allowed == Children.TABLE_ROWS
                        || allowed == Children.TABLE_CELLS || allowed == Children.COLUMNS) {
                    errors.add(path + ": " + type + " needs content");
                }
                return;
            }
            if (!content.isArray()) {
                errors.add(path + "/content: must be an array");
                return;
            }
            if (allowed == Children.NONE) {
                errors.add(path + ": " + type + " has no content");
                return;
            }
            if (content.isEmpty() && allowed != Children.INLINE && allowed != Children.TEXT) {
                errors.add(path + ": " + type + " needs content");
            }
            if (allowed == Children.COLUMNS && (content.size() < 2 || content.size() > 3)) {
                errors.add(path + ": columns have 2 or 3 columns");
            }
            for (int i = 0; i < content.size(); i++) {
                JsonNode child = content.get(i);
                String childPath = path + "/content/" + i;
                String childType = child.path("type").asText();
                if (!allowedChild(allowed, childType)) {
                    errors.add(childPath + ": '" + childType + "' is not allowed in " + type);
                    continue;
                }
                if (allowed == Children.TEXT && child.has("marks") && !child.get("marks").isNull()) {
                    errors.add(childPath + ": " + type + " text has no marks");
                }
                node(child, childPath, depth + 1);
            }
        }

        private static boolean allowedChild(Children allowed, String type) {
            return switch (allowed) {
                case NONE -> false;
                case INLINE -> INLINE.contains(type);
                case TEXT -> type.equals("text");
                case BLOCKS -> BLOCKS.contains(type);
                case LIST_ITEMS -> type.equals("listItem");
                case TABLE_ROWS -> type.equals("tableRow");
                case TABLE_CELLS -> type.equals("tableHeader") || type.equals("tableCell");
                case COLUMNS -> type.equals("column");
            };
        }

        private void attrs(JsonNode attrs, Map<String, Attr> declared, String path) {
            if (attrs != null && !attrs.isNull() && !attrs.isObject()) {
                errors.add(path + "/attrs: must be an object");
                return;
            }
            declared.forEach((name, attr) -> {
                JsonNode value = attrs == null ? null : attrs.get(name);
                if (value == null || value.isNull()) {
                    if (attr.required()) {
                        errors.add(path + "/attrs/" + name + ": required, " + attr.description());
                    }
                } else if (!attr.valid().test(value)) {
                    errors.add(path + "/attrs/" + name + ": must be " + attr.description());
                }
            });
            if (attrs != null && attrs.isObject()) {
                Iterator<Map.Entry<String, JsonNode>> fields = attrs.fields();
                while (fields.hasNext()) {
                    Map.Entry<String, JsonNode> field = fields.next();
                    if (!declared.containsKey(field.getKey()) && !field.getValue().isNull()) {
                        errors.add(path + "/attrs/" + field.getKey() + ": unknown attribute");
                    }
                }
            }
        }

        private void checkKeys(JsonNode node, String path, Set<String> allowed) {
            node.fieldNames().forEachRemaining(name -> {
                if (!allowed.contains(name)) {
                    errors.add(path + "/" + name + ": unknown property");
                }
            });
        }
    }

    private static NodeSpec node(Children children, Object... attrs) {
        HashMap<String, Attr> map = new HashMap<>();
        for (int i = 0; i < attrs.length; i += 2) {
            map.put((String) attrs[i], (Attr) attrs[i + 1]);
        }
        return new NodeSpec(children, Map.copyOf(map));
    }

    private static NodeSpec cell() {
        return node(Children.BLOCKS,
                "colspan", optional("an integer from 1 to 20", n -> n.isInt() && n.asInt() >= 1 && n.asInt() <= 20),
                "rowspan", optional("an integer from 1 to 100", n -> n.isInt() && n.asInt() >= 1 && n.asInt() <= 100),
                // Column widths set in the editor are not rendered (no style attributes).
                "colwidth", optional("a list of integers", n -> n.isArray()));
    }

    private static Attr required(String description, Predicate<JsonNode> valid) {
        return new Attr(true, description, valid);
    }

    private static Attr optional(String description, Predicate<JsonNode> valid) {
        return new Attr(false, description, valid);
    }

    private static boolean isText(JsonNode node, int maxLength) {
        return node.isTextual() && node.asText().length() <= maxLength;
    }

    private static boolean isUuid(JsonNode node) {
        return node.isTextual() && UUID_FORMAT.matcher(node.asText()).matches();
    }

    private static boolean isUuidList(JsonNode node) {
        if (!node.isArray() || node.isEmpty() || node.size() > 50) {
            return false;
        }
        for (JsonNode item : node) {
            if (!isUuid(item)) {
                return false;
            }
        }
        return true;
    }
}
