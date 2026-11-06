package de.mwmrs.nexura.app.content;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.testing.GarageTestResource;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.testing.VipsTestResource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The dev seed images (examples/seed-media) go through the real pipeline into a fresh seed. */
@QuarkusTest
@TestProfile(SeedMediaTest.OwnDatabase.class)
@WithTestResource(PostgresTestResource.class)
@WithTestResource(GarageTestResource.class)
@WithTestResource(VipsTestResource.class)
class SeedMediaTest {

    /** Own profile, so the changed seed content never reaches other tests. */
    public static class OwnDatabase implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of();
        }
    }

    @Inject
    SeedMedia seedMedia;

    @Inject
    EntityManager entityManager;

    @Test
    void addsTheImagesOnceAndOnlyToAFreshSeed() throws Exception {
        Path dir = Path.of("../examples/seed-media");
        assertTrue(seedMedia.seedIfFresh(dir));

        assertEquals(17L, count("SELECT count(*) FROM media"));
        assertEquals(1L, count("SELECT count(*) FROM media WHERE visibility = 'protected'"));
        assertEquals(1L, count("SELECT count(*) FROM content WHERE slug = 'willkommen-bei-nexura'"
                + " AND featured_media_id IS NOT NULL"));
        assertEquals(3L, count("SELECT count(*) FROM content_media cm JOIN content c ON c.id = cm.content_id"
                + " WHERE c.slug = 'sommerfest' AND cm.media_id <> c.featured_media_id"));
        assertEquals(5L, count("SELECT count(*) FROM content_media cm JOIN content c ON c.id = cm.content_id"
                + " WHERE c.slug = 'alle-blocktypen'"));

        given().get("/ueber-uns").then().statusCode(200)
                .body(containsString("Gemeinsam statt allein."))
                .body(containsString("Zwei Menschen auf einer Bank am Meer"));

        assertFalse(seedMedia.seedIfFresh(dir), "a second start leaves the media alone");
        assertEquals(17L, count("SELECT count(*) FROM media"));
    }

    private long count(String sql) {
        return QuarkusTransaction.requiringNew()
                .call(() -> ((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue());
    }
}
