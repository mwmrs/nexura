package de.mwmrs.nexura.app.plugin;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.app.testing.Plugins;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.editing.ContentDetail;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.editing.ContentInput;
import de.mwmrs.nexura.core.plugin.PluginContent;
import de.mwmrs.nexura.core.plugin.PluginMeta;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.view.ContentView;
import de.mwmrs.nexura.core.view.ViewMapper;
import de.mwmrs.nexura.core.widget.WidgetContext;
import de.mwmrs.nexura.core.widget.WidgetType;
import de.mwmrs.nexura.core.widget.WidgetTypes;
import de.mwmrs.nexura.plugin.ContentRef;
import de.mwmrs.nexura.plugin.PageContext;
import de.mwmrs.nexura.plugin.PluginViewer;
import de.mwmrs.nexura.plugin.event.ContentPublished;
import de.mwmrs.nexura.plugin.event.ContentSaved;
import de.mwmrs.nexura.plugin.event.ContentTrashed;
import de.mwmrs.nexura.plugins.fixture.FixtureAnalyzer;
import de.mwmrs.nexura.plugins.fixture.FixtureObserver;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.qute.Engine;
import io.quarkus.qute.TemplateException;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The plugin infrastructure with the test plugin {@code fixture} and {@code reading-time} (SPEC §12). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class PluginsTest {

    private static final String P = "plg-";
    private static final Client CLIENT = new Client("203.0.113.9", "test");

    @Inject
    Fixtures fixtures;

    @Inject
    Plugins plugins;

    @Inject
    ContentEditor editor;

    @Inject
    PluginMeta meta;

    @Inject
    PluginContent pluginContent;

    @Inject
    ViewMapper viewMapper;

    @Inject
    SettingsService settings;

    @Inject
    WidgetTypes widgetTypes;

    @Inject
    Engine engine;

    @Inject
    EntityManager entityManager;

    @Inject
    ObjectMapper json;

    @Inject
    @DataSource("migration")
    AgroalDataSource migration;

    private static long adminId;

    @BeforeEach
    void setUp() {
        if (adminId == 0) {
            adminId = fixtures.user(P + "admin", Role.ADMIN);
        }
        FixtureObserver.RECEIVED.clear();
        FixtureObserver.failing = false;
        FixtureAnalyzer.failing = false;
    }

    @AfterEach
    void restore() {
        FixtureObserver.failing = false;
        FixtureAnalyzer.failing = false;
        plugins.reset("fixture");
        plugins.reset("reading-time");
    }

    @Test
    void migrationsRunWithTheirOwnHistory() {
        assertEquals(2L, migrationCount("SELECT count(*) FROM plg_fixture_schema_history WHERE success AND type = 'SQL'"));
        assertEquals(0L, migrationCount("SELECT count(*) FROM flyway_schema_history WHERE script LIKE '%note%'"));
        long post = fixtures.content(ContentType.POST, P + "noted", Visibility.PUBLIC, adminId, null, false, null);
        // The application role may write the plugin's tables (default privileges of the migration role).
        QuarkusTransaction.requiringNew().run(() -> entityManager
                .createNativeQuery("INSERT INTO plg_fixture_note (content_id, text) VALUES (?1, 'x')")
                .setParameter(1, post)
                .executeUpdate());
        assertEquals(1L, count("SELECT count(*) FROM plg_fixture_note WHERE content_id = " + post));
    }

    @Test
    void eventsReachEnabledPluginsOnce() {
        ContentDetail draft = editor.create(admin(), input(P + "events", "Text", ContentStatus.DRAFT));
        assertEquals(List.of(new ContentSaved(draft.id(), "post", "draft", true)), FixtureObserver.RECEIVED);

        FixtureObserver.RECEIVED.clear();
        ContentDetail published = editor.update(admin(), draft.id(), draft.version(),
                input(P + "events", "Text", ContentStatus.PUBLISHED), CLIENT);
        // After-commit observers have no fixed order.
        assertEquals(Set.of(new ContentSaved(draft.id(), "post", "published", false),
                new ContentPublished(draft.id(), "post")), Set.copyOf(FixtureObserver.RECEIVED));
        assertEquals(2, FixtureObserver.RECEIVED.size());

        FixtureObserver.RECEIVED.clear();
        editor.update(admin(), draft.id(), published.version(), input(P + "events", "Neu", ContentStatus.PUBLISHED),
                CLIENT);
        assertEquals(List.of(new ContentSaved(draft.id(), "post", "published", false)), FixtureObserver.RECEIVED);

        plugins.enabled("fixture", false);
        FixtureObserver.RECEIVED.clear();
        ContentDetail current = editor.get(admin(), draft.id());
        editor.trash(admin(), draft.id(), current.version());
        assertEquals(List.of(), FixtureObserver.RECEIVED);

        plugins.enabled("fixture", true);
        long other = editor.create(admin(), input(P + "events-trash", "Text", ContentStatus.DRAFT)).id();
        FixtureObserver.RECEIVED.clear();
        editor.trash(admin(), other, editor.get(admin(), other).version());
        assertEquals(List.of(new ContentTrashed(other, "post")), FixtureObserver.RECEIVED);
    }

    @Test
    void scheduledContentFiresOneEventPerItem() {
        OffsetDateTime later = OffsetDateTime.now().plusDays(1);
        long first = fixtures.content(ContentType.POST, P + "due-1", Visibility.PUBLIC, adminId, null, false, null,
                ContentStatus.SCHEDULED, later);
        long second = fixtures.content(ContentType.PAGE, P + "due-2", Visibility.PUBLIC, adminId, null, false, null,
                ContentStatus.SCHEDULED, later);
        fixtures.publishedAt(first, OffsetDateTime.now().minusMinutes(1));
        fixtures.publishedAt(second, OffsetDateTime.now().minusMinutes(1));

        assertTrue(editor.publishDue() >= 2);
        assertTrue(FixtureObserver.RECEIVED.contains(new ContentPublished(first, "post")));
        assertTrue(FixtureObserver.RECEIVED.contains(new ContentPublished(second, "page")));
        assertEquals(ContentStatus.PUBLISHED, load(first).status);
    }

    @Test
    void failingPluginsDoNotBreakTheSave() {
        FixtureObserver.failing = true;
        FixtureAnalyzer.failing = true;
        ContentDetail saved = editor.create(admin(), input(P + "failing", "Text", ContentStatus.DRAFT));
        assertEquals(1, FixtureObserver.RECEIVED.size());
        assertEquals(P + "failing", load(saved.id()).slug);
        assertTrue(load(saved.id()).meta.path("fixture").isMissingNode());
        // reading-time still analyzed it
        assertEquals(1, load(saved.id()).meta.path("reading-time").path("data").path("words").asInt());
    }

    @Test
    void analyzersStoreTheirDataWithTheSave() {
        ContentDetail created = editor.create(admin(), input(P + "analyzed", "eins zwei drei", ContentStatus.DRAFT));
        JsonNode stored = load(created.id()).meta;
        assertEquals(2, stored.path("fixture").path("v").asInt());
        assertEquals("eins zwei drei".length(), stored.path("fixture").path("data").path("chars").asInt());
        assertEquals(3, stored.path("reading-time").path("data").path("words").asInt());

        ContentDetail updated = editor.update(admin(), created.id(), created.version(),
                input(P + "analyzed", "eins zwei drei vier", ContentStatus.DRAFT), CLIENT);
        assertEquals(created.version() + 1, updated.version());
        assertEquals(4, load(created.id()).meta.path("reading-time").path("data").path("words").asInt());

        // A disabled plugin's data stays as it was.
        plugins.enabled("fixture", false);
        editor.update(admin(), created.id(), updated.version(), input(P + "analyzed", "kurz", ContentStatus.DRAFT),
                CLIENT);
        assertEquals("eins zwei drei vier".length(),
                load(created.id()).meta.path("fixture").path("data").path("chars").asInt());
    }

    @Test
    void backfillChangesNeitherVersionNorTimestamp() {
        long id = fixtures.content(ContentType.POST, P + "imported", Visibility.PUBLIC, adminId, null, false, null);
        Content before = load(id);
        assertTrue(before.meta.path("fixture").isMissingNode());

        assertTrue(meta.backfill("fixture", false) >= 1);

        Content after = load(id);
        assertEquals(2, after.meta.path("fixture").path("v").asInt());
        assertEquals(before.version, after.version);
        assertEquals(before.updatedAt.toInstant(), after.updatedAt.toInstant());
        assertEquals(0, meta.backfill("fixture", false));
    }

    @Test
    void renderFilterChangesTheOutputOnly() {
        ContentDetail post = editor.create(admin(), input(P + "filtered", "Original", ContentStatus.PUBLISHED,
                "[fixture] Gefiltert"));
        String path = "/2001/02/" + P + "filtered";
        given().get(path).then().statusCode(200)
                .body(containsString("Vom Fixture-Filter"))
                .body(not(containsString("evil.example")));
        assertFalse(load(post.id()).body.toString().contains("Fixture-Filter"));

        plugins.enabled("fixture", false);
        given().get(path).then().statusCode(200).body(not(containsString("Vom Fixture-Filter")));
    }

    @Test
    void contentAndPageDataReachTemplates() {
        ContentDetail post = editor.create(admin(), input(P + "data", "abcdef", ContentStatus.PUBLISHED));
        ContentView view = QuarkusTransaction.requiringNew().call(() ->
                viewMapper.content(entityManager.find(Content.class, post.id()), settings.site()));
        assertEquals("6", engine.parse("{content.fixtureChars}").data("content", view).render());
        assertEquals("1", engine.parse("{content.readingTime}").data("content", view).render());
        // Undeclared keys stay unknown, so strict rendering still catches typos.
        try {
            engine.parse("{content.undeclared}").data("content", view).render();
            throw new AssertionError("undeclared key resolved");
        } catch (TemplateException expected) {
            assertTrue(expected.getMessage().contains("undeclared"), expected.getMessage());
        }

        Map<String, Object> page = pluginContent.pageData(new PageContext("/x", "single", PluginViewer.GUEST,
                new ContentRef(post.id(), "post", null)), null);
        assertEquals("Hallo:single:" + post.id(), page.get("fixtureBanner"));

        plugins.enabled("fixture", false);
        ContentView disabled = QuarkusTransaction.requiringNew().call(() ->
                viewMapper.content(entityManager.find(Content.class, post.id()), settings.site()));
        assertEquals("aus", engine.parse("{content.fixtureChars ?: 'aus'}").data("content", disabled).render());
        Map<String, Object> none = pluginContent.pageData(new PageContext("/x", "single", PluginViewer.GUEST, null),
                null);
        assertTrue(none.containsKey("fixtureBanner"));
        assertNull(none.get("fixtureBanner"));
    }

    @Test
    void readingTimeAppearsOnPostsAndFollowsItsSetting() {
        editor.create(admin(), input(P + "long-read", "wort ".repeat(450), ContentStatus.PUBLISHED));
        String path = "/2001/02/" + P + "long-read";
        given().get(path).then().statusCode(200).body(containsString("3 Min. Lesezeit"));

        plugins.settings("reading-time", "{\"wordsPerMinute\": 500}");
        given().get(path).then().statusCode(200).body(containsString("1 Min. Lesezeit"));

        // Disabled: the theme tests the key with ??, so the page still renders.
        plugins.enabled("reading-time", false);
        given().get(path).then().statusCode(200).body(not(containsString("Lesezeit")));
    }

    @Test
    void widgetsAndPartialsAreHiddenWhileDisabled() {
        WidgetType widget = widgetTypes.find("fixture").orElseThrow();
        WidgetContext context = new WidgetContext(Viewer.ANONYMOUS, settings.site(), "/");
        assertEquals(Map.of("message", "Gruß"), widget.data(context, Map.of("message", "Gruß")).orElseThrow());
        assertTrue(engine.getTemplate("partials/fixture-note").render().contains("Notiz vom Test-Plugin"));
        assertTrue(engine.getTemplate("widgets/fixture").data("fixture", Map.of("message", "Hi")).render()
                .contains("Hi"));

        plugins.enabled("fixture", false);
        assertTrue(widget.data(context, Map.of("message", "Gruß")).isEmpty());
        assertEquals("", engine.getTemplate("partials/fixture-note").render());
        assertEquals("", engine.getTemplate("widgets/fixture").data("fixture", Map.of("message", "Hi")).render());
    }

    // Helpers

    private Viewer admin() {
        return new Viewer(adminId, Role.ADMIN, P + "admin", Set.of());
    }

    private ContentInput input(String slug, String text, ContentStatus status) {
        return input(slug, text, status, slug);
    }

    private ContentInput input(String slug, String text, ContentStatus status, String title) {
        ObjectNode doc = json.createObjectNode().put("type", "doc");
        ArrayNode blocks = doc.putArray("content");
        ObjectNode paragraph = blocks.addObject().put("type", "paragraph");
        paragraph.putArray("content").addObject().put("type", "text").put("text", text);
        OffsetDateTime publishedAt = status == ContentStatus.PUBLISHED
                ? OffsetDateTime.parse("2001-02-15T12:00:00Z") : null;
        return new ContentInput(ContentType.POST, title, slug, null, doc, status, Visibility.PUBLIC, false, null,
                null, null, null, null, null, null, publishedAt, List.of());
    }

    private Content load(long id) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Content content = entityManager.find(Content.class, id);
            entityManager.detach(content);
            return content;
        });
    }

    /** With the migration role: the application role cannot read the histories. */
    private long migrationCount(String sql) {
        try (Connection connection = migration.getConnection(); Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private long count(String sql) {
        return QuarkusTransaction.requiringNew().call(() ->
                ((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue());
    }
}
