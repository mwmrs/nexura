package de.mwmrs.nexura.core.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The text sent with an image (#101): the image's own caption and the titles and image captions of
 * the content that uses it, so that the model can name people and occasions it cannot see. Only
 * content that is public or for members after inheritance counts, never restricted content.
 */
@ApplicationScoped
public class AltTextContext {

    static final int MAX_CONTENT = 5;
    static final int MAX_LINE = 300;

    private static final ObjectMapper JSON = new ObjectMapper();

    private final EntityManager entityManager;

    AltTextContext(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** The context lines for the medium, empty if there is nothing to say. Runs in a transaction. */
    public String of(long mediaId, UUID publicId, String caption) {
        Set<String> lines = new LinkedHashSet<>();
        if (caption != null && !caption.isBlank()) {
            lines.add("Bildunterschrift: " + line(caption));
        }
        @SuppressWarnings("unchecked")
        List<Object[]> rows = entityManager.createNativeQuery("""
                SELECT c.title, CAST(c.body AS text)
                FROM content c
                JOIN content_access_source s ON s.content_id = c.id
                JOIN content src ON src.id = s.source_id
                WHERE (c.featured_media_id = ?1
                       OR EXISTS (SELECT 1 FROM content_media cm WHERE cm.content_id = c.id AND cm.media_id = ?1))
                  AND src.visibility IN ('public', 'members')
                  AND c.status <> 'trash'
                ORDER BY c.updated_at DESC, c.id DESC""")
                .setParameter(1, mediaId)
                .setMaxResults(MAX_CONTENT)
                .getResultList();
        for (Object[] row : rows) {
            String title = (String) row[0];
            if (title != null && !title.isBlank()) {
                lines.add("Verwendet in: " + line(title));
            }
            for (String blockCaption : captions((String) row[1], publicId)) {
                lines.add("Bildunterschrift dort: " + line(blockCaption));
            }
        }
        return String.join("\n", lines);
    }

    /** Captions of image blocks that show the medium, at any depth (columns). */
    static List<String> captions(String body, UUID publicId) {
        List<String> result = new ArrayList<>();
        if (body == null) {
            return result;
        }
        try {
            collect(JSON.readTree(body), publicId.toString(), result);
        } catch (JsonProcessingException e) {
            // A body that does not parse has no captions to offer.
        }
        return result;
    }

    private static void collect(JsonNode node, String id, List<String> result) {
        if (node.isObject()) {
            JsonNode attrs = node.path("attrs");
            if ("image".equals(node.path("type").asText()) && id.equals(attrs.path("mediaId").asText())) {
                String caption = attrs.path("caption").asText("");
                if (!caption.isBlank()) {
                    result.add(caption);
                }
            }
            node.path("content").forEach(child -> collect(child, id, result));
        } else if (node.isArray()) {
            node.forEach(child -> collect(child, id, result));
        }
    }

    /** One line, cut to {@link #MAX_LINE} characters. */
    private static String line(String text) {
        String single = text.replaceAll("\\s+", " ").strip();
        return single.length() > MAX_LINE ? single.substring(0, MAX_LINE) : single;
    }
}
