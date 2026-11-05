package de.mwmrs.nexura.app.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentFilter;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.media.ImageView;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.view.PostSummaryView;
import de.mwmrs.nexura.core.view.ViewMapper;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Post lists carry featured images, and the recent-posts query can skip the newest posts. */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class PostSummariesTest {

    @Inject
    Fixtures fixtures;

    @Inject
    ContentService contentService;

    @Inject
    ViewMapper viewMapper;

    @Inject
    SettingsService settingsService;

    @Inject
    EntityManager entityManager;

    @Test
    void summariesCarryTheFeaturedImage() {
        long author = fixtures.user("summaries-" + System.nanoTime(), Role.EDITOR);
        long term = fixtures.term(Taxonomy.CATEGORY, "summaries-bild-" + System.nanoTime());
        long withImage = post(author, term, "summaries-mit-bild", 3);
        long deletedImage = post(author, term, "summaries-geloescht", 2);
        post(author, term, "summaries-ohne-bild", 1);
        UUID photo = medium(1600, 1000, "Ein Foto", false);
        UUID gone = medium(800, 600, null, true);
        fixtures.featuredMedia(withImage, photo);
        fixtures.featuredMedia(deletedImage, gone);

        List<PostSummaryView> summaries = QuarkusTransaction.requiringNew().call(() -> viewMapper.summaries(
                contentService.recentPosts(Viewer.ANONYMOUS, ContentFilter.term(term), 0, 10),
                settingsService.site()));

        assertEquals(List.of("summaries-mit-bild", "summaries-geloescht", "summaries-ohne-bild"),
                summaries.stream().map(PostSummaryView::title).toList());
        ImageView image = summaries.getFirst().featuredImage();
        assertEquals(1600, image.width());
        assertEquals("Ein Foto", image.alt());
        assertTrue(image.srcset().contains("/media/" + photo + "/w640.webp 640w"), image.srcset());
        assertNull(summaries.get(1).featuredImage(), "a deleted medium gives no image");
        assertNull(summaries.get(2).featuredImage());
    }

    @Test
    void recentPostsSkipTheNewest() {
        long author = fixtures.user("offset-" + System.nanoTime(), Role.EDITOR);
        long term = fixtures.term(Taxonomy.CATEGORY, "summaries-offset-" + System.nanoTime());
        for (int i = 1; i <= 5; i++) {
            post(author, term, "offset-" + i, i);
        }
        List<String> slugs = QuarkusTransaction.requiringNew().call(() -> contentService
                .recentPosts(Viewer.ANONYMOUS, ContentFilter.term(term), 1, 3).stream()
                .map(c -> c.slug).toList());
        assertEquals(List.of("offset-4", "offset-3", "offset-2"), slugs);
        List<Content> beyond = QuarkusTransaction.requiringNew().call(() -> contentService
                .recentPosts(Viewer.ANONYMOUS, ContentFilter.term(term), 5, 3));
        assertTrue(beyond.isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> contentService.recentPosts(Viewer.ANONYMOUS, ContentFilter.NONE, -1, 3));
    }

    /** A public post in {@code term}; a higher {@code order} is newer. */
    private long post(long author, long term, String slug, int order) {
        return fixtures.content(ContentType.POST, slug, Visibility.PUBLIC, author, null, false, term, ContentStatus.PUBLISHED,
                OffsetDateTime.parse("2001-01-01T00:00:00Z").plusDays(order));
    }

    private UUID medium(int width, int height, String alt, boolean deleted) {
        UUID id = UUID.randomUUID();
        QuarkusTransaction.requiringNew().run(() -> entityManager.createNativeQuery(
                        "INSERT INTO media (public_id, storage_key, original_filename, mime_type, size_bytes, sha256,"
                                + " width, height, alt_text, deleted_at) VALUES (?1, ?2, 'x.jpg', 'image/jpeg', 1,"
                                + " repeat('0', 64), ?3, ?4, ?5, CASE WHEN ?6 THEN now() END)")
                .setParameter(1, id)
                .setParameter(2, "media/" + id + "/original")
                .setParameter(3, width)
                .setParameter(4, height)
                .setParameter(5, alt)
                .setParameter(6, deleted)
                .executeUpdate());
        return id;
    }
}
