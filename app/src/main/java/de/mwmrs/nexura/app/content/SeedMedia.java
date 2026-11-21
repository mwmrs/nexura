package de.mwmrs.nexura.app.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.admin.MediaDetail;
import de.mwmrs.nexura.core.admin.MediaManager;
import de.mwmrs.nexura.core.admin.MediaUpload;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.editing.ContentDetail;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.editing.ContentInput;
import de.mwmrs.nexura.core.media.MediaVisibility;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Dev mode only: gives the seed content (db/seed) images. The SQL seed cannot store files, so after
 * a fresh seed this uploads the pictures from {@code seed.media-dir} through the normal media
 * pipeline (vips, Garage) as the seed admin and attaches them with {@link ContentEditor}, as
 * {@code seed.json} in that folder describes. Runs only while there are no media at all; failures
 * (e.g. Garage not set up) are logged and never stop the start.
 */
@Singleton
public class SeedMedia {

    private static final Logger LOG = Logger.getLogger(SeedMedia.class);
    private static final Client CLIENT = new Client("127.0.0.1", "nexura-dev-seed");

    private final Optional<Path> dir;
    private final MediaManager media;
    private final ContentEditor editor;
    private final EntityManager entityManager;
    private final ObjectMapper json;

    SeedMedia(@ConfigProperty(name = "seed.media-dir") Optional<Path> dir, MediaManager media,
            ContentEditor editor, EntityManager entityManager, ObjectMapper json) {
        this.dir = dir;
        this.media = media;
        this.editor = editor;
        this.entityManager = entityManager;
        this.json = json;
    }

    void onStart(@Observes StartupEvent event) {
        if (LaunchMode.current() != LaunchMode.DEVELOPMENT || dir.isEmpty()) {
            return;
        }
        try {
            seedIfFresh(dir.get());
        } catch (Exception e) {
            LOG.warnf(e, "Could not add the seed images from %s (is Garage set up? ./dev.sh does it)", dir.get());
        }
    }

    /** Adds the images if the database is freshly seeded; returns whether it did. */
    boolean seedIfFresh(Path base) throws IOException {
        Optional<Viewer> admin = QuarkusTransaction.requiringNew().call(this::freshSeedAdmin);
        if (admin.isEmpty()) {
            return false;
        }
        seed(admin.get(), base);
        return true;
    }

    /** The seed admin, if the database holds the seed content and no media yet. */
    private Optional<Viewer> freshSeedAdmin() {
        long mediaCount = ((Number) entityManager.createNativeQuery("SELECT count(*) FROM media")
                .getSingleResult()).longValue();
        if (mediaCount > 0 || contentId("post", "willkommen-bei-nexura").isEmpty()) {
            return Optional.empty();
        }
        List<?> rows = entityManager.createNativeQuery(
                        "SELECT id, display_name FROM app_user WHERE username = 'admin' AND role = 'admin'")
                .getResultList();
        return rows.stream().findFirst().map(row -> {
            Object[] columns = (Object[]) row;
            return Viewer.user(((Number) columns[0]).longValue(), Role.ADMIN, (String) columns[1], Set.of());
        });
    }

    private void seed(Viewer admin, Path base) throws IOException {
        JsonNode manifest = json.readTree(base.resolve("seed.json").toFile());
        Map<String, MediaDetail> uploaded = new HashMap<>();
        for (JsonNode item : manifest.path("media")) {
            String file = item.path("file").asText();
            MediaVisibility visibility = "protected".equals(item.path("visibility").asText())
                    ? MediaVisibility.PROTECTED
                    : MediaVisibility.PUBLIC;
            byte[] data = Files.readAllBytes(base.resolve(file));
            uploaded.put(file, media.upload(admin, CLIENT, new MediaUpload(data, file,
                    text(item, "alt"), text(item, "caption"), visibility)).media());
        }
        int attached = 0;
        for (JsonNode item : manifest.path("contents")) {
            Optional<Long> id = QuarkusTransaction.requiringNew()
                    .call(() -> contentId(item.path("type").asText(), item.path("slug").asText()));
            if (id.isEmpty()) {
                LOG.warnf("Seed content %s not found, skipped", item.path("slug").asText());
                continue;
            }
            attach(admin, editor.get(admin, id.get()), item, uploaded);
            attached++;
        }
        LOG.infof("Added %d seed images to %d contents", uploaded.size(), attached);
    }

    private void attach(Viewer admin, ContentDetail content, JsonNode item, Map<String, MediaDetail> uploaded) {
        UUID featured = item.has("featured")
                ? medium(uploaded, item.path("featured").asText()).id()
                : content.featuredMediaId();
        JsonNode body = content.body();
        if (item.has("blocks")) {
            ObjectNode doc = body == null ? json.createObjectNode().put("type", "doc") : (ObjectNode) body.deepCopy();
            ArrayNode blocks = doc.has("content") ? (ArrayNode) doc.get("content") : doc.putArray("content");
            for (JsonNode block : item.path("blocks")) {
                blocks.add(block(block, uploaded));
            }
            body = doc;
        }
        editor.update(admin, content.id(), content.version(), new ContentInput(content.type(), content.title(),
                content.slug(), content.excerpt(), body, content.status(), content.visibility(),
                content.aclInherit(), content.parentId(), content.menuOrder(), content.layout(),
                content.format(), content.commentsEnabled(), content.seo(), featured, content.publishedAt(), content.termIds()),
                CLIENT);
    }

    private ObjectNode block(JsonNode block, Map<String, MediaDetail> uploaded) {
        String type = block.path("type").asText();
        ObjectNode node = json.createObjectNode().put("type", type);
        ObjectNode attrs = node.putObject("attrs");
        switch (type) {
            case "image" -> {
                MediaDetail image = medium(uploaded, block.path("file").asText());
                attrs.put("mediaId", image.id().toString());
                if (image.alt() != null) {
                    attrs.put("alt", image.alt());
                }
            }
            case "gallery" -> {
                ArrayNode ids = attrs.putArray("mediaIds");
                block.path("files").forEach(file -> ids.add(medium(uploaded, file.asText()).id().toString()));
            }
            default -> throw new IllegalArgumentException("Unsupported seed block " + type);
        }
        for (String attr : List.of("caption", "align", "columns")) {
            if (block.has(attr)) {
                attrs.set(attr, block.get(attr));
            }
        }
        return node;
    }

    private static MediaDetail medium(Map<String, MediaDetail> uploaded, String file) {
        MediaDetail detail = uploaded.get(file);
        if (detail == null) {
            throw new IllegalArgumentException("seed.json refers to " + file + ", which is not in its media list");
        }
        return detail;
    }

    private Optional<Long> contentId(String type, String slug) {
        List<?> ids = entityManager.createNativeQuery(
                        "SELECT id FROM content WHERE type = ?1 AND slug = ?2 AND status <> 'trash'")
                .setParameter(1, type)
                .setParameter(2, slug)
                .getResultList();
        return ids.stream().findFirst().map(id -> ((Number) id).longValue());
    }

    private static String text(JsonNode item, String field) {
        return item.hasNonNull(field) ? item.get(field).asText() : null;
    }
}
