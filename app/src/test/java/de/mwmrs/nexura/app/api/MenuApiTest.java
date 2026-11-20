package de.mwmrs.nexura.app.api;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code /api/v1/menus} (SPEC §5.2, §14): menus are saved as a whole tree. */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class MenuApiTest {

    private static final String P = "mapi-";
    private static final String MENUS = "/api/v1/menus";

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
    void onlyEditorsAndAdminsManageMenus() {
        ExtractableResponse<Response> created = as("editor").api("POST", MENUS, menu(P + "Rechte", null), null);
        assertEquals(201, created.statusCode(), created.body().asString());
        long id = created.jsonPath().getLong("id");
        assertEquals("\"0\"", created.header("ETag"));
        assertTrue(created.header("Location").endsWith(MENUS + "/" + id));

        for (String user : List.of("author", "contributor")) {
            assertEquals(403, as(user).get(MENUS).statusCode());
            assertEquals(403, as(user).get(MENUS + "/" + id).statusCode());
            assertEquals(403, as(user).api("POST", MENUS, menu(P + user, null), null).statusCode());
            assertEquals(403, as(user).api("PUT", MENUS + "/" + id, menu(P + user, null), "\"0\"").statusCode());
            assertEquals(403, as(user).api("DELETE", MENUS + "/" + id, null, "\"0\"").statusCode());
        }
        assertEquals(401, given().get(MENUS).statusCode());

        assertEquals(428, as("admin").api("DELETE", MENUS + "/" + id, null, null).statusCode());
        assertEquals(204, as("admin").api("DELETE", MENUS + "/" + id, null, "\"0\"").statusCode());
        assertEquals(404, as("admin").get(MENUS + "/" + id).statusCode());
    }

    @Test
    void theTreeRoundTripsInOrder() {
        long page = fixtures.content(ContentType.PAGE, P + "seite", Visibility.PUBLIC, ids.get("author"), null, false,
                null);
        long term = fixtures.term(Taxonomy.CATEGORY, P + "kategorie");
        List<Object> items = List.of(
                item("Start", "url", null, "/", List.of()),
                item("Seite", "content", page, null, List.of(
                        item("Kategorie", "term", term, null, List.of(
                                item("Extern", "url", null, "https://example.org", List.of()))))),
                item("Mail", "url", null, "mailto:info@example.org", List.of()),
                item("Eigen", "url", null, "https://nexura.test/kontakt#anfahrt", List.of()));
        Map<String, Object> input = menu(P + "Baum", null);
        input.put("items", items);
        ExtractableResponse<Response> created = as("editor").api("POST", MENUS, input, null);
        assertEquals(201, created.statusCode(), created.body().asString());
        long id = created.jsonPath().getLong("id");

        ExtractableResponse<Response> loaded = as("editor").get(MENUS + "/" + id);
        assertEquals(List.of("Start", "Seite", "Mail", "Eigen"), loaded.jsonPath().getList("items.label"));
        // SPEC §7.2: an absolute address of the own site is stored as a path.
        assertEquals("/kontakt#anfahrt", loaded.jsonPath().getString("items[3].url"));
        assertEquals("content", loaded.jsonPath().getString("items[1].targetType"));
        assertEquals(P + "seite", loaded.jsonPath().getString("items[1].target.title"));
        assertEquals("page", loaded.jsonPath().getString("items[1].target.kind"));
        assertEquals("published", loaded.jsonPath().getString("items[1].target.status"));
        assertEquals("category", loaded.jsonPath().getString("items[1].children[0].target.kind"));
        assertEquals("https://example.org", loaded.jsonPath().getString("items[1].children[0].children[0].url"));
        assertNull(loaded.jsonPath().get("items[0].target"));

        // An update replaces all items and raises the version once.
        Map<String, Object> change = menu(P + "Baum", null);
        change.put("items", List.of(item("Nur noch", "url", null, "/", List.of())));
        ExtractableResponse<Response> updated = as("editor").api("PUT", MENUS + "/" + id, change, "\"0\"");
        assertEquals(200, updated.statusCode(), updated.body().asString());
        assertEquals("\"1\"", updated.header("ETag"));
        assertEquals(List.of("Nur noch"), updated.jsonPath().getList("items.label"));
        assertEquals(409, as("editor").api("PUT", MENUS + "/" + id, change, "\"0\"").statusCode());
        assertEquals(428, as("editor").api("PUT", MENUS + "/" + id, change, null).statusCode());

        ExtractableResponse<Response> list = as("editor").get(MENUS);
        int index = list.jsonPath().getList("items.id", Long.class).indexOf(id);
        assertEquals(1, list.jsonPath().getLong("items[" + index + "].items"));
    }

    @Test
    void contentTheEditorCannotSeeIsNotShownAndCannotBeAdded() {
        long secret = fixtures.content(ContentType.PAGE, P + "geheim", Visibility.RESTRICTED, ids.get("admin"), null,
                false, null);
        long other = fixtures.content(ContentType.PAGE, P + "auch-geheim", Visibility.RESTRICTED, ids.get("admin"),
                null, false, null);
        Map<String, Object> input = menu(P + "Geheim", null);
        input.put("items", List.of(item("Geheim", "content", secret, null, List.of())));
        ExtractableResponse<Response> created = as("admin").api("POST", MENUS, input, null);
        assertEquals(201, created.statusCode(), created.body().asString());
        long id = created.jsonPath().getLong("id");
        assertEquals(P + "geheim", created.jsonPath().getString("items[0].target.title"));

        ExtractableResponse<Response> seen = as("editor").get(MENUS + "/" + id);
        assertTrue(seen.jsonPath().getBoolean("items[0].target.missing"));
        assertNull(seen.jsonPath().getString("items[0].target.title"));
        assertTrue(!seen.body().asString().contains(P + "geheim"));

        // The existing reference may stay; a new one to content the editor cannot see may not.
        List<Object> items = new ArrayList<>(List.of(item("Geheim", "content", secret, null, List.of())));
        input.put("items", items);
        assertEquals(200, as("editor").api("PUT", MENUS + "/" + id, input, "\"0\"").statusCode());
        items.add(item("Auch geheim", "content", other, null, List.of()));
        ExtractableResponse<Response> rejected = as("editor").api("PUT", MENUS + "/" + id, input, "\"1\"");
        assertEquals(422, rejected.statusCode());
        assertEquals("items[1].targetId", rejected.jsonPath().getString("errors[0].field"));
        assertEquals("refers to unknown content", rejected.jsonPath().getString("errors[0].message"));
        assertEquals(422, as("editor").api("POST", MENUS, input, null).statusCode());
    }

    @Test
    void locationsMustBeOfferedByTheThemeAndFree() {
        ExtractableResponse<Response> unknown = as("editor").api("POST", MENUS, menu(P + "Ort", "nirgendwo"), null);
        assertEquals(422, unknown.statusCode());
        assertEquals("location", unknown.jsonPath().getString("errors[0].field"));
        // The seed menu holds "primary".
        ExtractableResponse<Response> taken = as("editor").api("POST", MENUS, menu(P + "Ort", "primary"), null);
        assertEquals(422, taken.statusCode());
        assertEquals("is already used by another menu", taken.jsonPath().getString("errors[0].message"));
    }

    @Test
    void invalidItemsAreRejectedWithTheirPath() {
        Map<String, Object> input = menu(P + "Fehler", null);
        input.put("items", List.of(
                item(" ", "url", null, "/", List.of()),
                item("Script", "url", null, "javascript:alert(1)", List.of(
                        item("Ohne Ziel", "content", null, null, List.of()),
                        item("Unbekannt", "term", 999999999L, null, List.of())))));
        ExtractableResponse<Response> rejected = as("editor").api("POST", MENUS, input, null);
        assertEquals(422, rejected.statusCode());
        assertEquals(List.of("items[0].label", "items[1].url", "items[1].children[0].targetId",
                "items[1].children[1].targetId"), rejected.jsonPath().getList("errors.field"));

        assertEquals(422, as("editor").api("POST", MENUS, menu(" ", null), null).statusCode());
        as("editor").api("POST", MENUS, menu(P + "Doppelt", null), null);
        assertEquals(422, as("editor").api("POST", MENUS, menu(P + "doppelt", null), null).statusCode());
    }

    @Test
    void depthAndSizeAreLimited() {
        Map<String, Object> deep = menu(P + "Tief", null);
        Object level = item("5", "url", null, "/", List.of());
        for (int n = 4; n >= 1; n--) {
            level = item(String.valueOf(n), "url", null, "/", List.of(level));
        }
        deep.put("items", List.of(level));
        ExtractableResponse<Response> tooDeep = as("editor").api("POST", MENUS, deep, null);
        assertEquals(422, tooDeep.statusCode());
        assertEquals("items[0].children[0].children[0].children[0].children", tooDeep.jsonPath()
                .getString("errors[0].field"));

        Map<String, Object> large = menu(P + "Gross", null);
        List<Object> items = new ArrayList<>();
        for (int n = 0; n < 201; n++) {
            items.add(item("Eintrag " + n, "url", null, "/", List.of()));
        }
        large.put("items", items);
        assertEquals(422, as("editor").api("POST", MENUS, large, null).statusCode());
        items.removeLast();
        assertEquals(201, as("editor").api("POST", MENUS, large, null).statusCode());
    }

    @Test
    void changesShowOnTheSite() {
        ExtractableResponse<Response> list = as("editor").get(MENUS + "?size=100");
        int index = list.jsonPath().getList("items.location").indexOf("footer");
        long footer = list.jsonPath().getLong("items[" + index + "].id");
        ExtractableResponse<Response> original = as("editor").get(MENUS + "/" + footer);
        String version = original.header("ETag");
        List<Map<String, Object>> stored = original.jsonPath().getList("items");

        Map<String, Object> change = new HashMap<>(Map.of("name", original.jsonPath().getString("name"),
                "location", "footer"));
        List<Object> items = new ArrayList<>(stored);
        items.add(item(P + "Neu im Fuß", "url", null, "/kontakt", List.of()));
        change.put("items", items);
        ExtractableResponse<Response> updated = as("editor").api("PUT", MENUS + "/" + footer, change, version);
        assertEquals(200, updated.statusCode(), updated.body().asString());
        try {
            given().get("/").then().statusCode(200).body(containsString(P + "Neu im Fuß"));
        } finally {
            change.put("items", stored);
            assertEquals(200, as("editor").api("PUT", MENUS + "/" + footer, change, updated.header("ETag"))
                    .statusCode());
        }
        given().get("/").then().body(not(containsString(P + "Neu im Fuß")));
    }

    private static Map<String, Object> menu(String name, String location) {
        Map<String, Object> input = new HashMap<>(Map.of("name", name));
        if (location != null) {
            input.put("location", location);
        }
        return input;
    }

    private static Map<String, Object> item(String label, String type, Long targetId, String url,
            List<Object> children) {
        Map<String, Object> item = new HashMap<>(Map.of("label", label, "targetType", type, "children", children));
        if (targetId != null) {
            item.put("targetId", targetId);
        }
        if (url != null) {
            item.put("url", url);
        }
        return item;
    }

    private static Browser as(String user) {
        return browsers.get(user);
    }
}
