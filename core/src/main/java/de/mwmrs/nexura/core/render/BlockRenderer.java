package de.mwmrs.nexura.core.render;

import com.fasterxml.jackson.databind.JsonNode;
import de.mwmrs.nexura.core.html.UrlPolicy;
import de.mwmrs.nexura.core.media.DocumentMedia;
import de.mwmrs.nexura.core.media.ImageView;
import de.mwmrs.nexura.core.media.MediaImages;
import de.mwmrs.nexura.core.media.PlayerView;
import io.quarkus.qute.Engine;
import io.quarkus.qute.RawString;
import io.quarkus.qute.Template;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jboss.logging.Logger;

/**
 * Renders an editor document to HTML (SPEC §7.2). Walks the document recursively; every block
 * is rendered by the partial {@code blocks/<type>.html}, which the active theme may override.
 * Inline content is rendered in Java by {@link InlineRenderer}.
 *
 * <p>Stored documents were validated on save, but attributes are checked again here, so a
 * document that bypassed validation still cannot produce unsafe output. Unknown nodes are
 * skipped and logged. No {@code style} attributes are produced (CSP).
 */
@ApplicationScoped
public class BlockRenderer {

    static final Logger LOG = Logger.getLogger(BlockRenderer.class);

    private static final Set<String> ALIGNABLE = Set.of("image", "gallery", "video", "embed", "table", "columns");
    private static final Set<String> VARIANTS_CALLOUT = Set.of("info", "warning", "success");
    private static final Set<String> VARIANTS_BUTTON = Set.of("primary", "secondary");

    private final Engine engine;
    private final MediaImages mediaImages;

    BlockRenderer(Engine engine, MediaImages mediaImages) {
        this.engine = engine;
        this.mediaImages = mediaImages;
    }

    /** Renders the body of a content item: the document, or else sanitized legacy HTML (SPEC §7.3). */
    public RawString renderBody(JsonNode document, String legacyHtml) {
        if (document != null && !document.isNull()) {
            return render(document);
        }
        return HtmlSanitizer.sanitize(legacyHtml);
    }

    public RawString render(JsonNode document) {
        if (document == null || !"doc".equals(document.path("type").asText())) {
            return new RawString("");
        }
        DocumentMedia media = mediaImages.ofDocument(DocumentSchema.mediaIds(document));
        return new RawString(children(document, 0, media));
    }

    private String children(JsonNode node, int depth, DocumentMedia media) {
        StringBuilder out = new StringBuilder();
        for (JsonNode child : node.path("content")) {
            out.append(block(child, depth + 1, media));
        }
        return out.toString();
    }

    private String block(JsonNode node, int depth, DocumentMedia media) {
        String type = node.path("type").asText();
        if (depth > DocumentSchema.MAX_DEPTH || !DocumentSchema.NODES.containsKey(type)
                || DocumentSchema.INLINE.contains(type) || type.equals("doc")) {
            LOG.warnf("Skipping node %s at depth %d", type, depth);
            return "";
        }
        JsonNode attrs = node.path("attrs");
        Map<String, Object> values = new HashMap<>();
        StringBuilder classes = new StringBuilder("nx-block nx-block-").append(kebab(type));
        String content;
        switch (type) {
            case "paragraph" -> content = InlineRenderer.render(node.get("content"));
            case "heading" -> {
                values.put("level", Math.clamp(attrs.path("level").asInt(2), 2, 6));
                content = InlineRenderer.render(node.get("content"));
            }
            case "codeBlock" -> {
                String language = attrs.path("language").asText("");
                if (language.matches("[a-z0-9+#.-]{1,30}")) {
                    values.put("language", language);
                }
                values.put("code", InlineRenderer.plainText(node.get("content")));
                content = "";
            }
            case "orderedList" -> {
                int start = attrs.path("start").asInt(1);
                if (start > 1) {
                    values.put("start", start);
                }
                content = children(node, depth, media);
            }
            case "image" -> {
                ImageView image = find(attrs.path("mediaId"), media.images());
                if (image == null) {
                    LOG.warnf("Skipping image of a missing medium");
                    return "";
                }
                values.put("image", image.withAlt(attrs.path("alt").asText(null)));
                text(attrs, "caption", values);
                content = "";
            }
            case "gallery" -> {
                List<ImageView> gallery = new ArrayList<>();
                attrs.path("mediaIds").forEach(id -> {
                    ImageView image = find(id, media.images());
                    if (image != null) {
                        gallery.add(image);
                    }
                });
                if (gallery.isEmpty()) {
                    LOG.warnf("Skipping gallery without existing media");
                    return "";
                }
                values.put("images", List.copyOf(gallery));
                values.put("count", gallery.size());
                values.put("columns", Math.clamp(attrs.path("columns").asInt(3), 2, 4));
                classes.append(" nx-gallery-columns-").append(values.get("columns"));
                content = "";
            }
            case "audio", "video" -> {
                PlayerView player = find(attrs.path("mediaId"), type.equals("audio") ? media.audio() : media.video());
                if (player == null) {
                    LOG.warnf("Skipping %s of a missing medium", type);
                    return "";
                }
                values.put(type, player);
                text(attrs, "caption", values);
                content = "";
            }
            case "embed" -> {
                Optional<Embeds.Embed> embed = Embeds.parse(attrs.path("url").asText(null));
                if (embed.isEmpty()) {
                    LOG.warnf("Skipping embed with unsupported URL");
                    return "";
                }
                values.put("embed", embed.get());
                values.put("load", EmbedConsent.given());
                text(attrs, "caption", values);
                text(attrs, "title", values);
                if (attrs.path("height").isInt() && attrs.path("height").asInt() >= 50
                        && attrs.path("height").asInt() <= 3000) {
                    values.put("height", attrs.path("height").asInt());
                }
                content = "";
            }
            case "callout" -> {
                String variant = oneOf(attrs.path("variant").asText(), VARIANTS_CALLOUT, "info");
                values.put("variant", variant);
                classes.append(" nx-callout-").append(variant);
                content = children(node, depth, media);
            }
            case "button" -> {
                Optional<String> url = UrlPolicy.check(attrs.path("url").asText(null));
                String text = attrs.path("text").asText("");
                if (url.isEmpty() || text.isBlank()) {
                    LOG.warnf("Skipping button without valid text and URL");
                    return "";
                }
                String variant = oneOf(attrs.path("variant").asText(), VARIANTS_BUTTON, "primary");
                values.put("url", url.get());
                values.put("text", text);
                values.put("external", UrlPolicy.isExternal(url.get()));
                classes.append(" nx-button-").append(variant);
                content = "";
            }
            case "html" -> {
                values.put("html", HtmlSanitizer.sanitize(attrs.path("html").asText("")));
                content = "";
            }
            case "tableCell", "tableHeader" -> {
                span(attrs, "colspan", values);
                span(attrs, "rowspan", values);
                content = children(node, depth, media);
            }
            case "columns" -> {
                values.put("count", node.path("content").size());
                classes.append(" nx-columns-").append(node.path("content").size());
                content = children(node, depth, media);
            }
            default -> content = children(node, depth, media);
        }
        if (ALIGNABLE.contains(type)) {
            Align align = Align.parse(attrs.path("align").asText()).orElse(Align.CONTENT);
            values.put("align", align.name().toLowerCase(Locale.ROOT));
            classes.append(' ').append(align.cssClass());
        }
        Template template = engine.getTemplate("blocks/" + type);
        if (template == null) {
            LOG.warnf("No partial for block %s", type);
            return "";
        }
        return template.data("block", new BlockView(type, classes.toString(), new RawString(content), values))
                .render();
    }

    /** The medium for a UUID in the document; null if it is no UUID or no existing medium of this kind. */
    private static <T> T find(JsonNode id, Map<UUID, T> media) {
        if (id == null || !id.isTextual()) {
            return null;
        }
        try {
            return media.get(UUID.fromString(id.asText()));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void text(JsonNode attrs, String name, Map<String, Object> values) {
        JsonNode value = attrs.get(name);
        if (value != null && value.isTextual() && !value.asText().isBlank()) {
            values.put(name, value.asText());
        }
    }

    private static void span(JsonNode attrs, String name, Map<String, Object> values) {
        int span = attrs.path(name).asInt(1);
        if (span > 1 && span <= 100) {
            values.put(name, span);
        }
    }

    private static String oneOf(String value, Set<String> allowed, String fallback) {
        return allowed.contains(value) ? value : fallback;
    }

    static String kebab(String camel) {
        return camel.replaceAll("([a-z])([A-Z])", "$1-$2").toLowerCase(Locale.ROOT);
    }
}
