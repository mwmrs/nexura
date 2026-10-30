package de.mwmrs.nexura.app.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code /api/v1/terms}: categories and tags (SPEC §5.2, §6.1, §6.3). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class TermApiTest {

    private static final String P = "tapi-";
    private static final String TERMS = "/api/v1/terms";

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    private static Map<String, Long> ids;
    private static Map<String, Browser> browsers;

    @BeforeEach
    void signIn() {
        if (browsers != null) {
            return;
        }
        ids = new HashMap<>();
        browsers = new HashMap<>();
        for (var entry : Map.of("admin", Role.ADMIN, "editor", Role.EDITOR, "author", Role.AUTHOR,
                "contributor", Role.CONTRIBUTOR).entrySet()) {
            long id = accounts.create(P + entry.getKey(), entry.getValue(), true);
            ids.put(entry.getKey(), id);
            browsers.put(entry.getKey(), accounts.signedIn(P + entry.getKey(), id));
        }
    }

    @Test
    void editorsManageTermsOthersOnlyRead() {
        ExtractableResponse<Response> created = as("editor").api("POST", TERMS,
                Map.of("taxonomy", "category", "name", "Übungen & Tipps"), null);
        assertEquals(201, created.statusCode());
        long id = created.jsonPath().getLong("id");
        assertTrue(created.header("Location").endsWith(TERMS + "/" + id));
        assertEquals("\"0\"", created.header("ETag"));
        assertEquals("uebungen-tipps", created.jsonPath().getString("slug"));
        assertEquals("category", created.jsonPath().getString("taxonomy"));

        assertEquals(200, as("contributor").get(TERMS + "/" + id).statusCode());
        assertEquals(403, as("author").api("POST", TERMS, Map.of("taxonomy", "tag", "name", P + "neu"), null)
                .statusCode());
        assertEquals(403, as("contributor").api("PUT", TERMS + "/" + id, Map.of("name", "x"), "\"0\"").statusCode());
        assertEquals(403, as("author").api("DELETE", TERMS + "/" + id, null, "\"0\"").statusCode());

        // A second term with the same name gets a free slug.
        assertEquals("uebungen-tipps-2", as("admin").api("POST", TERMS,
                Map.of("taxonomy", "category", "name", "Übungen & Tipps"), null).jsonPath().getString("slug"));
        // Tags may use the same slug: uniqueness is per taxonomy.
        assertEquals("uebungen-tipps", as("admin").api("POST", TERMS,
                Map.of("taxonomy", "tag", "name", "Übungen & Tipps"), null).jsonPath().getString("slug"));
    }

    @Test
    void updatesUseOptimisticLocking() {
        long id = as("editor").api("POST", TERMS, Map.of("taxonomy", "tag", "name", P + "alt"), null).jsonPath()
                .getLong("id");
        String path = TERMS + "/" + id;
        Map<String, Object> change = Map.of("name", P + "neu", "slug", P + "neu", "description", "Beschreibung");
        assertEquals(428, as("editor").api("PUT", path, change, null).statusCode());
        assertEquals(409, as("editor").api("PUT", path, change, "\"4\"").statusCode());
        ExtractableResponse<Response> updated = as("editor").api("PUT", path, change, "\"0\"");
        assertEquals(200, updated.statusCode());
        assertEquals("\"1\"", updated.header("ETag"));
        assertEquals("Beschreibung", updated.jsonPath().getString("description"));
        assertEquals(422, as("editor").api("PUT", path, Map.of("taxonomy", "category", "name", "x"), "\"1\"")
                .statusCode());
        // Without a slug the current one stays; without a description it is cleared.
        ExtractableResponse<Response> renamed = as("editor").api("PUT", path, Map.of("name", P + "anders"), "\"1\"");
        assertEquals(P + "neu", renamed.jsonPath().getString("slug"));
        assertNull(renamed.jsonPath().getString("description"));
    }

    @Test
    void hierarchyIsForCategoriesWithoutCycles() {
        long top = create("category", P + "Oben", null);
        long middle = create("category", P + "Mitte", top);
        long bottom = create("category", P + "Unten", middle);
        long tag = create("tag", P + "Schlagwort", null);

        ExtractableResponse<Response> cycle = as("editor").api("PUT", TERMS + "/" + top,
                Map.of("name", P + "Oben", "parentId", bottom), "\"0\"");
        assertEquals(422, cycle.statusCode());
        assertEquals("parentId", cycle.jsonPath().getString("errors[0].field"));
        assertEquals(422, as("editor").api("PUT", TERMS + "/" + top, Map.of("name", P + "Oben", "parentId", top),
                "\"0\"").statusCode());
        assertEquals(422, as("editor").api("POST", TERMS, Map.of("taxonomy", "tag", "name", P + "Kind",
                "parentId", tag), null).statusCode());
        assertEquals(422, as("editor").api("POST", TERMS, Map.of("taxonomy", "category", "name", P + "Kind",
                "parentId", tag), null).statusCode());

        // Deleting the middle moves its children up to its parent.
        assertEquals(428, as("editor").api("DELETE", TERMS + "/" + middle, null, null).statusCode());
        assertEquals(204, as("editor").api("DELETE", TERMS + "/" + middle, null, "\"0\"").statusCode());
        assertEquals(404, as("editor").get(TERMS + "/" + middle).statusCode());
        ExtractableResponse<Response> moved = as("editor").get(TERMS + "/" + bottom);
        assertEquals(top, moved.jsonPath().getLong("parentId"));
        assertEquals("\"1\"", moved.header("ETag"));
    }

    @Test
    void countsOnlyIncludeReadableLivePosts() {
        long term = fixtures.term(Taxonomy.TAG, P + "gezaehlt");
        fixtures.content(ContentType.POST, P + "count-public", Visibility.PUBLIC, ids.get("admin"), null, false, term);
        fixtures.content(ContentType.POST, P + "count-restricted", Visibility.RESTRICTED, ids.get("admin"), null,
                false, term);
        fixtures.content(ContentType.POST, P + "count-draft", Visibility.PUBLIC, ids.get("admin"), null, false, term,
                ContentStatus.DRAFT, null);
        fixtures.content(ContentType.POST, P + "count-future", Visibility.PUBLIC, ids.get("admin"), null, false, term,
                ContentStatus.SCHEDULED, OffsetDateTime.now().plusDays(1));
        long unused = fixtures.term(Taxonomy.TAG, P + "ungenutzt");

        assertEquals(1, as("author").get(TERMS + "/" + term).jsonPath().getLong("posts"));
        assertEquals(2, as("admin").get(TERMS + "/" + term).jsonPath().getLong("posts"));

        ExtractableResponse<Response> list = as("author").get(TERMS + "?taxonomy=tag&q=" + P);
        assertEquals(200, list.statusCode());
        assertEquals(List.of(term, unused), list.jsonPath().getList("items.id", Long.class));
        assertEquals(List.of(1, 0), list.jsonPath().getList("items.posts"));
        assertEquals(422, as("author").get(TERMS + "?taxonomy=label").statusCode());
        assertEquals(422, as("author").get(TERMS + "?page=0").statusCode());
    }

    @Test
    void deletingATermRemovesItsAssignments() {
        long term = fixtures.term(Taxonomy.CATEGORY, P + "weg");
        long post = fixtures.content(ContentType.POST, P + "assigned", Visibility.PUBLIC, ids.get("author"), null,
                false, term);
        assertEquals(List.of(term), as("author").get("/api/v1/contents/" + post).jsonPath()
                .getList("termIds", Long.class));
        assertEquals(204, as("editor").api("DELETE", TERMS + "/" + term, null, "\"0\"").statusCode());
        assertEquals(List.of(), as("author").get("/api/v1/contents/" + post).jsonPath().getList("termIds"));
    }

    @Test
    void invalidInputIsRejectedWithFieldErrors() {
        ExtractableResponse<Response> invalid = as("editor").api("POST", TERMS,
                Map.of("taxonomy", "tag", "name", " ", "slug", "Nicht Gültig"), null);
        assertEquals(422, invalid.statusCode());
        assertEquals(List.of("name", "slug"), invalid.jsonPath().getList("errors.field"));
        assertEquals("taxonomy", as("editor").api("POST", TERMS, Map.of("name", "x"), null).jsonPath()
                .getString("errors[0].field"));
        create("tag", P + "doppelt", null);
        assertEquals(422, as("editor").api("POST", TERMS, Map.of("taxonomy", "tag", "name", "x",
                "slug", P + "doppelt"), null).statusCode());
    }

    private static long create(String taxonomy, String name, Long parentId) {
        Map<String, Object> input = new HashMap<>(Map.of("taxonomy", taxonomy, "name", name));
        if (parentId != null) {
            input.put("parentId", parentId);
        }
        ExtractableResponse<Response> created = as("editor").api("POST", TERMS, input, null);
        assertEquals(201, created.statusCode(), created.body().asString());
        return created.jsonPath().getLong("id");
    }

    private static Browser as(String user) {
        return browsers.get(user);
    }
}
