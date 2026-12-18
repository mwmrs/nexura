package de.mwmrs.nexura.app.plugin;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.app.testing.Plugins;
import de.mwmrs.nexura.app.testing.Themes;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.AclPermission;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The plugin {@code liveblog} with the application (SPEC §12): posting with the right to edit the
 * post, what readers see in the three themes, closing, corrections, API tokens and the disabled
 * plugin.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class LiveblogTest {

    private static final String API = "/api/v1/plugins/liveblog/blogs";
    private static final AtomicInteger NAMES = new AtomicInteger();

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @Inject
    Plugins plugins;

    @Inject
    Themes themes;

    @Inject
    EntityManager entityManager;

    private long authorId;
    private Browser author;

    @BeforeEach
    void setUp() {
        plugins.enabled("liveblog", true);
        String name = name("author");
        authorId = accounts.create(name, Role.AUTHOR, true);
        author = accounts.signedIn(name, authorId);
    }

    @AfterEach
    void tearDown() {
        plugins.reset("liveblog");
        plugins.enabled("liveblog", false);
    }

    @Test
    void entriesAppearInThePostNewestFirstAsEscapedText() {
        long post = liveblog(Visibility.PUBLIC);
        long first = create(post, "Erste Hochrechnung <b>fett</b>");
        long second = create(post, "Mehr unter https://example.org/wahl.\n\nZweiter Absatz");

        List<Map<String, Object>> list = author.get(API).jsonPath().getList("findAll { it.id == " + post + " }");
        assertEquals(1, list.size());
        assertEquals(2, ((Number) list.get(0).get("entryCount")).intValue());

        String html = given().get(url(post)).then().statusCode(200).extract().body().asString();
        int newest = html.indexOf("id=\"eintrag-" + second + "\"");
        int oldest = html.indexOf("id=\"eintrag-" + first + "\"");
        assertTrue(newest > 0 && oldest > newest, html);
        assertTrue(html.contains("Erste Hochrechnung &lt;b&gt;fett&lt;/b&gt;"), html);
        assertTrue(html.contains("<a href=\"https://example.org/wahl\" rel=\"noopener\">example.org</a>."), html);
        assertTrue(html.contains("<p>Zweiter Absatz</p>"), html);
        assertTrue(html.contains("<span class=\"nx-liveblog-status\" hidden>Beendet</span>"), "not closed");
        assertFalse(html.contains("data-liveblog-stream"), "no stream for guests");

        ExtractableResponse<Response> detail = author.get(API + "/" + post);
        assertEquals(List.of(second, first), longs(detail.jsonPath().getList("entries.id")));
        assertEquals(5000, detail.jsonPath().getInt("maxLength"));
    }

    @Test
    void titleLabelAndMarkupAppearEscaped() {
        long post = liveblog(Visibility.PUBLIC);
        long entry = create(post, Map.of("title", "  Lage <jetzt>\n ruhig ", "label", "Update", "body",
                "**Fett** und *kursiv* mit [im Artikel](https://example.org/a?b=1&c=2)\n- eins\n- [x](javascript:alert(1))"));

        ExtractableResponse<Response> detail = author.get(API + "/" + post);
        assertEquals("Lage <jetzt> ruhig", detail.jsonPath().getString("entries[0].title"));
        assertEquals("Update", detail.jsonPath().getString("entries[0].label"));
        assertEquals(List.of("Eilmeldung", "Wichtig", "Update"), detail.jsonPath().getList("labels"));

        String html = given().get(url(post)).then().extract().body().asString();
        assertTrue(html.contains("<span class=\"nx-liveblog-label\">Update</span>"), html);
        assertTrue(html.contains("<h3 class=\"nx-liveblog-entry-title\">Lage &lt;jetzt&gt; ruhig</h3>"), html);
        assertTrue(html.contains("<p><strong>Fett</strong> und <em>kursiv</em> mit "
                + "<a href=\"https://example.org/a?b=1&amp;c=2\" rel=\"noopener\">im Artikel</a></p>"
                + "<ul><li>eins</li><li>[x](javascript:alert(1))</li></ul>"), html);
        assertTrue(html.contains("id=\"eintrag-" + entry + "\" class=\"nx-liveblog-entry\""), html);
        assertTrue(html.contains("<aside class=\"nx-liveblog-highlights\" aria-labelledby=\"liveblog-highlights-title\" hidden>"),
                "no highlighted entry: " + html);
    }

    @Test
    void theBoxShowsTheNewestHighlightedEntries() {
        plugins.settings("liveblog", "{\"highlightCount\": 2}");
        long post = liveblog(Visibility.PUBLIC);
        long a = create(post, Map.of("title", "Alpha", "label", "Wichtig", "body", "a"));
        create(post, Map.of("title", "Beta", "label", "Update", "body", "b"));
        long c = create(post, Map.of("label", "Eilmeldung", "body", "Ohne Überschrift, aber mit [Link](https://example.org) "
                + "und so viel Text, dass er im Kasten nach einem ganzen Wort gekürzt werden muss, weil er zu lang ist."));
        long d = create(post, Map.of("title", "Delta", "label", "Wichtig", "body", "d"));

        assertEquals(List.of("eintrag-" + d + "\">Delta", "eintrag-" + c + "\">Ohne Überschrift, aber mit Link und so viel "
                + "Text, dass er im Kasten nach einem ganzen Wort gekürzt werden muss, weil er…"), box(post));
        assertTrue(given().get(url(post)).then().extract().body().asString()
                .contains("class=\"nx-liveblog-entry is-highlighted\""));

        assertEquals(204, author.api("DELETE", API + "/" + post + "/entries/" + d, null, null).statusCode());
        assertEquals(200, author.api("PUT", API + "/" + post + "/entries/" + c, Map.of("body", "c"), null).statusCode());
        assertEquals(List.of("eintrag-" + a + "\">Alpha"), box(post));
    }

    @Test
    void labelsComeFromTheSettings() {
        long post = liveblog(Visibility.PUBLIC);
        long entry = create(post, Map.of("label", "Wichtig", "body", "x"));
        assertEquals(422, author.api("POST", API + "/" + post + "/entries", Map.of("label", "Erfunden", "body", "x"),
                null).statusCode());
        assertEquals(422, author.api("POST", API + "/" + post + "/entries", Map.of("title", "t".repeat(201), "body", "x"),
                null).statusCode());

        plugins.settings("liveblog", "{\"labels\": \" Neu ,, Neu, Sport \", \"highlightLabels\": \"Top\"}");
        assertEquals(List.of("Neu", "Sport", "Top"), author.get(API + "/" + post).jsonPath().getList("labels"));
        assertEquals(422, author.api("POST", API + "/" + post + "/entries", Map.of("label", "Wichtig", "body", "y"),
                null).statusCode());
        ExtractableResponse<Response> kept = author.api("PUT", API + "/" + post + "/entries/" + entry,
                Map.of("label", "Wichtig", "body", "geändert"), null);
        assertEquals(200, kept.statusCode(), "an entry keeps a label the settings dropped");
        assertEquals("Wichtig", kept.jsonPath().getString("label"));
        create(post, Map.of("label", "Top", "body", "z"));
    }

    @Test
    void onlyPostsWithTheFormatLiveblogHaveOne() {
        long post = fixtures.content(ContentType.POST, name("post"), Visibility.PUBLIC, authorId, null, false, null);
        assertEquals(404, author.get(API + "/" + post).statusCode());
        assertEquals(404, author.api("POST", API + "/" + post + "/entries", Map.of("body", "x"), null).statusCode());
        String html = given().get("/2000/01/" + slug(post)).then().statusCode(200).extract().body().asString();
        assertFalse(html.contains("nx-liveblog"), html);
    }

    @Test
    void postingNeedsTheRightToEditThePost() {
        long post = liveblog(Visibility.PUBLIC);
        String otherName = name("other");
        Browser other = accounts.signedIn(otherName, accounts.create(otherName, Role.AUTHOR, true));
        assertEquals(404, other.api("POST", API + "/" + post + "/entries", Map.of("body", "fremd"), null).statusCode());
        assertEquals(404, other.get(API + "/" + post).statusCode());
        assertTrue(other.get(API).jsonPath().getList("findAll { it.id == " + post + " }").isEmpty());

        long otherId = QuarkusTransaction.requiringNew().call(() -> ((Number) entityManager
                .createNativeQuery("SELECT id FROM app_user WHERE username = ?1").setParameter(1, otherName)
                .getSingleResult()).longValue());
        fixtures.acl(post, PrincipalType.USER, otherId, AclPermission.WRITE);
        assertEquals(201, other.api("POST", API + "/" + post + "/entries", Map.of("body", "mit Recht"), null)
                .statusCode());

        String memberName = name("member");
        Browser member = accounts.signedIn(memberName, accounts.create(memberName, Role.MEMBER, true));
        assertEquals(403, member.api("POST", API + "/" + post + "/entries", Map.of("body", "x"), null).statusCode());
        assertEquals(401, given().get(API).then().extract().statusCode());
    }

    @Test
    void restrictedPostsShowNoEntriesToGuests() {
        long post = liveblog(Visibility.RESTRICTED);
        create(post, "Nur mit Freigabe");
        ExtractableResponse<Response> guest = given().redirects().follow(false).get(url(post)).then().extract();
        assertEquals(404, guest.statusCode());
        assertFalse(guest.body().asString().contains("Nur mit Freigabe"));
        String html = author.get(url(post)).body().asString();
        assertTrue(html.contains("Nur mit Freigabe"), html);
    }

    @Test
    void aClosedLiveblogTakesNoNewEntriesButCorrectionsAndCanBeReopened() {
        long post = liveblog(Visibility.PUBLIC);
        long entry = create(post, "Vor dem Ende");

        ExtractableResponse<Response> closed = author.api("PUT", API + "/" + post + "/closed", Map.of("closed", true),
                null);
        assertEquals(200, closed.statusCode(), closed.asString());
        assertTrue(closed.jsonPath().getBoolean("closed"));
        assertEquals(409, author.api("POST", API + "/" + post + "/entries", Map.of("body", "zu spät"), null)
                .statusCode());
        assertEquals(200, author.api("PUT", API + "/" + post + "/entries/" + entry, Map.of("body", "Korrigiert"), null)
                .statusCode());

        String html = given().get(url(post)).then().extract().body().asString();
        assertTrue(html.contains("<span class=\"nx-liveblog-status\">Beendet</span>"), html);
        assertTrue(html.contains("Korrigiert") && html.contains("bearbeitet"), html);

        assertFalse(author.api("PUT", API + "/" + post + "/closed", Map.of("closed", false), null).jsonPath()
                .getBoolean("closed"));
        create(post, "Weiter geht's");
        assertEquals(2, events("liveblog_closed") + events("liveblog_reopened"));
    }

    @Test
    void deletedEntriesDisappearAndEveryChangeTakesTheNextNumber() {
        long post = liveblog(Visibility.PUBLIC);
        long entry = create(post, "Falsch");
        create(post, "Richtig");
        assertEquals(204, author.api("DELETE", API + "/" + post + "/entries/" + entry, null, null).statusCode());
        assertEquals(404, author.api("DELETE", API + "/" + post + "/entries/" + entry, null, null).statusCode());

        String html = given().get(url(post)).then().extract().body().asString();
        assertFalse(html.contains("Falsch"), html);
        assertTrue(html.contains("Richtig"), html);

        Object[] row = QuarkusTransaction.requiringNew().call(() -> (Object[]) entityManager.createNativeQuery(
                        "SELECT e.body, e.deleted_at, e.seq, b.last_seq FROM plg_liveblog_entry e"
                                + " JOIN plg_liveblog_blog b USING (content_id) WHERE e.id = ?1")
                .setParameter(1, entry)
                .getSingleResult());
        assertEquals("", row[0]);
        assertNotNull(row[1]);
        assertEquals(3L, ((Number) row[2]).longValue());
        assertEquals(3L, ((Number) row[3]).longValue());
    }

    @Test
    void emptyAndOverlongTextIsRejected() {
        plugins.settings("liveblog", "{\"maxEntryLength\": 100}");
        long post = liveblog(Visibility.PUBLIC);
        assertEquals(422, author.api("POST", API + "/" + post + "/entries", Map.of("body", "  \n "), null).statusCode());
        assertEquals(422, author.api("POST", API + "/" + post + "/entries", Map.of("body", "x".repeat(101)), null)
                .statusCode());
        assertEquals(201, author.api("POST", API + "/" + post + "/entries", Map.of("body", "x".repeat(100)), null)
                .statusCode());
    }

    @Test
    void anApiTokenPostsWithoutSessionOrCsrfToken() {
        long post = liveblog(Visibility.PUBLIC);
        String adminName = name("admin");
        Browser admin = accounts.signedIn(adminName, accounts.create(adminName, Role.ADMIN, true));
        ExtractableResponse<Response> issued = admin.api("POST", "/api/v1/users/" + authorId + "/api-tokens",
                Map.of("name", "n8n", "days", 1), null);
        assertEquals(201, issued.statusCode(), issued.asString());
        String token = issued.jsonPath().getString("token");

        ExtractableResponse<Response> created = given().header("Authorization", "Bearer " + token)
                .contentType("application/json").body(Map.of("body", "Von n8n"))
                .post(API + "/" + post + "/entries").then().extract();
        assertEquals(201, created.statusCode(), created.asString());
        assertTrue(given().get(url(post)).then().extract().body().asString().contains("Von n8n"));
    }

    @Test
    void theThreeThemesShowTheEntries() {
        long post = liveblog(Visibility.PUBLIC);
        long entry = create(post, "In jedem Theme");
        try {
            for (String theme : List.of("default", "magazin", "plain")) {
                themes.activate(theme);
                String html = given().get(url(post)).then().statusCode(200).extract().body().asString();
                assertTrue(html.contains("id=\"eintrag-" + entry + "\"") && html.contains("In jedem Theme"),
                        theme + ": " + html);
            }
        } finally {
            themes.reset();
        }
    }

    @Test
    void aDisabledPluginShowsNothingAndRefusesItsEndpoints() {
        long post = liveblog(Visibility.PUBLIC);
        create(post, "Vorher gepostet");
        String url = url(post);
        plugins.enabled("liveblog", false);
        assertEquals(404, author.get(API).statusCode());
        assertFalse(given().get(url).then().extract().body().asString().contains("Vorher gepostet"));
    }

    @Test
    void draftsTakeEntriesThatReadersSeeOnlyOnceTheyAreLive() {
        long post = fixtures.content(ContentType.POST, name("entwurf"), Visibility.PUBLIC, authorId, null, false, null,
                ContentStatus.DRAFT, (OffsetDateTime) null);
        fixtures.sql("UPDATE content SET format = 'liveblog' WHERE id = ?1", post);
        create(post, "Vorbereitet");
        assertEquals("draft", author.get(API + "/" + post).jsonPath().getString("status"));
        assertEquals(404, given().redirects().follow(false).get(url(post)).then().extract().statusCode());
    }

    private long liveblog(Visibility visibility) {
        long post = fixtures.content(ContentType.POST, name("live"), visibility, authorId, null, false, null);
        fixtures.sql("UPDATE content SET format = 'liveblog' WHERE id = ?1", post);
        return post;
    }

    private long create(long post, String body) {
        return create(post, Map.of("body", body));
    }

    private long create(long post, Map<String, String> input) {
        ExtractableResponse<Response> created = author.api("POST", API + "/" + post + "/entries", input, null);
        assertEquals(201, created.statusCode(), created.asString());
        return created.jsonPath().getLong("id");
    }

    /** The links of "Das Wichtigste in Kürze" as guests see it: anchor and text. */
    private List<String> box(long post) {
        String html = given().get(url(post)).then().statusCode(200).extract().body().asString();
        int start = html.indexOf("<aside class=\"nx-liveblog-highlights\"");
        String box = html.substring(start, html.indexOf("</aside>", start));
        assertFalse(box.contains(" hidden>"), box);
        return Pattern.compile("<a href=\"#(eintrag-\\d+\">[^<]*)</a>").matcher(box).results()
                .map(match -> match.group(1)).toList();
    }

    private String url(long post) {
        return author.get(API + "/" + post).jsonPath().getString("url");
    }

    private String slug(long post) {
        return QuarkusTransaction.requiringNew().call(() -> (String) entityManager
                .createNativeQuery("SELECT slug FROM content WHERE id = ?1").setParameter(1, post).getSingleResult());
    }

    private long events(String event) {
        return QuarkusTransaction.requiringNew().call(() -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM security_event WHERE details ->> 'event' = ?1 AND user_id = ?2")
                .setParameter(1, event)
                .setParameter(2, authorId)
                .getSingleResult()).longValue());
    }

    private static List<Long> longs(List<Object> values) {
        return values.stream().map(value -> ((Number) value).longValue()).toList();
    }

    private static String name(String prefix) {
        return prefix + "lb" + NAMES.incrementAndGet();
    }
}
