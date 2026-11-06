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
import de.mwmrs.nexura.core.content.AclPermission;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.access.Role;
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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The plugin {@code comments} with the application (SPEC §9): the form for signed-in readers,
 * approval, what guests see, the form's CSRF field, spam protection and replies.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class CommentsTest {

    private static final String ACTION = "/api/v1/plugins/comments/comments";
    private static final Pattern STAMP = Pattern.compile("name=\"stamp\" value=\"([^\"]*)\"");
    private static final Pattern LOCATION = Pattern.compile("^(/[^#]*)#comment-(\\d+)$");
    private static final AtomicInteger NAMES = new AtomicInteger();

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @Inject
    Plugins plugins;

    @Inject
    EntityManager entityManager;

    private long authorId;

    @BeforeEach
    void setUp() {
        plugins.settings("comments", "{\"minSeconds\": 0}");
        authorId = fixtures.user(name("author"), Role.AUTHOR);
    }

    @AfterEach
    void tearDown() {
        plugins.reset("comments");
    }

    @Test
    void memberCommentWaitsForApprovalAndOnlyItsAuthorSeesIt() {
        long page = page(Visibility.PUBLIC);
        String url = url(page);
        Reader member = reader(Role.MEMBER);

        String form = member.browser.get(url).body().asString();
        assertTrue(form.contains("action=\"" + ACTION + "\""), form);
        ExtractableResponse<Response> sent = member.comment(url, page, null, "Hallo Welt");
        assertEquals(303, sent.statusCode());
        assertEquals("private, no-store", sent.header("Cache-Control"));
        Matcher location = LOCATION.matcher(sent.header("Location"));
        assertTrue(location.matches(), sent.header("Location"));
        assertEquals(url, location.group(1));
        long id = Long.parseLong(location.group(2));
        Object[] row = row(id);
        assertEquals("pending", row[0]);
        assertEquals(member.name, row[1]);
        assertNotNull(row[2], "ip_hash");
        assertEquals(page, ((Number) row[3]).longValue());

        String own = member.browser.get(url).body().asString();
        assertTrue(own.contains("id=\"comment-" + id + "\""), own);
        assertTrue(own.contains("Wartet auf Freigabe"));
        assertTrue(own.contains("Dein Kommentar erscheint, sobald er freigegeben ist."));
        assertFalse(member.browser.get(url).body().asString().contains("sobald er freigegeben"), "notice shows once");

        String guest = given().get(url).then().statusCode(200).extract().body().asString();
        assertFalse(guest.contains("Hallo Welt"), guest);
        assertTrue(guest.contains("/login?next=" + url.replace("/", "%2F") + "%23comments"), guest);
        assertFalse(guest.contains(ACTION), "no form for guests");

        String other = reader(Role.MEMBER).browser.get(url).body().asString();
        assertFalse(other.contains("Hallo Welt"), "pending comments are the author's own");
    }

    @Test
    void moderatorsAndAutoApprovalPublishAtOnce() {
        long page = page(Visibility.PUBLIC);
        String url = url(page);
        long byEditor = idOf(reader(Role.EDITOR).comment(url, page, null, "Vom Editor"));
        assertEquals("approved", row(byEditor)[0]);
        assertTrue(given().get(url).then().extract().body().asString().contains("Vom Editor"));

        plugins.settings("comments", "{\"minSeconds\": 0, \"autoApprove\": true}");
        long byMember = idOf(reader(Role.MEMBER).comment(url, page, null, "Vom Mitglied"));
        assertEquals("approved", row(byMember)[0]);
        String guest = given().get(url).then().extract().body().asString();
        assertTrue(guest.contains("Vom Mitglied"), guest);
        assertTrue(guest.contains("2 Kommentare"), guest);
    }

    @Test
    void closedCommentsKeepApprovedOnesAndRefuseNewOnes() {
        long page = page(Visibility.PUBLIC);
        String url = url(page);
        insert(page, null, "Alter Kommentar", "approved");
        Reader member = reader(Role.MEMBER);
        member.browser.get(url);
        String stamp = member.stamp;
        sql("UPDATE content SET comments_enabled = false WHERE id = ?1", page);

        String closed = member.browser.get(url).body().asString();
        assertTrue(closed.contains("Alter Kommentar"));
        assertTrue(closed.contains("Die Kommentare sind geschlossen."));
        assertFalse(closed.contains(ACTION));
        ExtractableResponse<Response> sent = member.browser.post(ACTION, "content", Long.toString(page),
                "body", "Zu spät", "stamp", stamp);
        assertEquals(url + "#comment-form", sent.header("Location"));
        assertEquals(1, count(page));
        assertTrue(member.browser.get(url).body().asString().contains("Die Kommentare sind geschlossen."));

        sql("UPDATE content SET comments_enabled = true WHERE id = ?1", page);
        plugins.settings("comments", "{\"minSeconds\": 0, \"enabled\": false}");
        String globallyClosed = given().get(url).then().extract().body().asString();
        assertTrue(globallyClosed.contains("Alter Kommentar"));
        assertFalse(globallyClosed.contains("/login?next="));
    }

    @Test
    void disabledPluginShowsNothingAndAcceptsNothing() {
        long page = page(Visibility.PUBLIC);
        String url = url(page);
        insert(page, null, "Sichtbar", "approved");
        Reader member = reader(Role.MEMBER);
        member.browser.get(url);
        plugins.enabled("comments", false);

        String body = member.browser.get(url).body().asString();
        assertFalse(body.contains("id=\"comments\""), body);
        assertFalse(body.contains("Sichtbar"));
        assertEquals(404, member.browser.post(ACTION, "content", Long.toString(page), "body", "x",
                "stamp", member.stamp).statusCode());
    }

    @Test
    void formNeedsTheSessionTokenAndTheSameOrigin() {
        long page = page(Visibility.PUBLIC);
        String url = url(page);
        Reader member = reader(Role.MEMBER);
        member.browser.get(url);

        assertEquals(403, member.browser.post(ACTION, "csrf", "falsch", "content", Long.toString(page),
                "body", "x", "stamp", member.stamp).statusCode());
        assertEquals(403, given().redirects().follow(false).cookie(Browser.SESSION, member.browser.cookie(Browser.SESSION))
                .contentType(io.restassured.http.ContentType.URLENC)
                .formParam("content", page).formParam("body", "x").formParam("stamp", member.stamp)
                .post(ACTION).statusCode());
        assertEquals(403, member.browser.post(given().header("Sec-Fetch-Site", "cross-site"), ACTION,
                "content", Long.toString(page), "body", "x", "stamp", member.stamp).statusCode());
        // The header token of the admin API does not replace the form field; JSON is not accepted at all.
        assertEquals(415, given().redirects().follow(false).cookie(Browser.SESSION, member.browser.cookie(Browser.SESSION))
                .header("X-CSRF-Token", member.browser.csrf())
                .contentType(io.restassured.http.ContentType.JSON).body("{\"content\": " + page + "}")
                .post(ACTION).statusCode());
        assertEquals(0, count(page));
    }

    @Test
    void withoutSessionTheFormLeadsToTheLogin() {
        long page = page(Visibility.PUBLIC);
        String url = url(page);
        Response response = given().redirects().follow(false).header("Referer", "http://localhost:8081" + url)
                .contentType(io.restassured.http.ContentType.URLENC)
                .formParam("content", page).formParam("body", "x")
                .post(ACTION);
        assertEquals(303, response.statusCode());
        assertEquals("/login?next=" + url.replace("/", "%2F"), response.header("Location"));
        assertEquals(401, given().contentType(io.restassured.http.ContentType.JSON).body("{}").post(ACTION).statusCode());
    }

    @Test
    void honeypotTooFastAndInvalidTextsAreRejected() {
        long page = page(Visibility.PUBLIC);
        String url = url(page);
        Reader member = reader(Role.MEMBER);
        member.browser.get(url);

        ExtractableResponse<Response> bot = member.browser.post(ACTION, "content", Long.toString(page),
                "body", "Kauf was", "stamp", member.stamp, "website", "http://spam.example");
        assertEquals(url + "#comments", bot.header("Location"));
        assertEquals(0, count(page));
        assertEquals(1, accounts.events(member.id, "plugin"));

        assertEquals(url + "#comment-form", member.comment(url, page, null, "   \n  ").header("Location"));
        assertTrue(member.browser.get(url).body().asString().contains("Bitte schreibe einen Kommentar."));
        member.comment(url, page, null, "a http://a.example b http://b.example c https://c.example");
        assertTrue(member.browser.get(url).body().asString().contains("zu viele Links"));
        plugins.settings("comments", "{\"minSeconds\": 0, \"maxLength\": 100}");
        member.comment(url, page, null, "x".repeat(101));
        assertTrue(member.browser.get(url).body().asString().contains("zu lang"));

        plugins.settings("comments", "{\"minSeconds\": 60}");
        member.comment(url, page, null, "Schneller Text");
        String again = member.browser.get(url).body().asString();
        assertTrue(again.contains("Das ging sehr schnell."), again);
        assertTrue(again.contains(">Schneller Text</textarea>"), "the text comes back");

        ExtractableResponse<Response> forged = member.browser.post(ACTION, "content", Long.toString(page),
                "body", "Gefälscht", "stamp", "1." + "A".repeat(43));
        assertEquals(url + "#comment-form", forged.header("Location"));
        assertTrue(member.browser.get(url).body().asString().contains("Das Formular ist abgelaufen."));
        assertEquals(0, count(page));
    }

    @Test
    void commentsAreLimitedPerUserAndPerAddress() {
        plugins.settings("comments", "{\"minSeconds\": 0, \"perUserPerHour\": 2}");
        long page = page(Visibility.PUBLIC);
        String url = url(page);
        Reader member = reader(Role.MEMBER);
        member.comment(url, page, null, "Eins");
        member.comment(url, page, null, "Zwei");
        member.comment(url, page, null, "Drei");
        member.comment(url, page, null, "Vier");
        assertEquals(2, count(page));
        assertEquals(1, accounts.events(member.id, "plugin"), "the first rejection is logged once");
        assertTrue(member.browser.get(url).body().asString().contains("viele Kommentare geschrieben"));
    }

    @Test
    void repliesFollowTheThreadRules() {
        plugins.settings("comments", "{\"minSeconds\": 0, \"maxDepth\": 2}");
        long page = page(Visibility.PUBLIC);
        long otherPage = page(Visibility.PUBLIC);
        String url = url(page);
        long top = insert(page, null, "Oben", "approved");
        long pending = insert(page, null, "Wartend", "pending");
        long foreign = insert(otherPage, null, "Woanders", "approved");
        Reader member = reader(Role.MEMBER);

        String view = member.browser.get(url).body().asString();
        assertTrue(view.contains("id=\"reply-" + top + "\""), view);
        long reply = idOf(member.comment(url, page, top, "Antwort"));
        assertEquals(1, ((Number) row(reply)[4]).intValue());
        sql("UPDATE plg_comments_comment SET status = 'approved' WHERE id = ?1", reply);
        assertEquals(url + "#reply-" + reply, member.comment(url, page, reply, "Zu tief").header("Location"));
        assertTrue(member.browser.get(url).body().asString().contains("nicht mehr geantwortet"));
        assertEquals(404, member.comment(url, page, foreign, "Fremd").statusCode());
        assertEquals(404, member.comment(url, page, pending, "Auf Wartendes").statusCode());

        insert(page, reply, "Unter Wartendem", "approved");
        sql("UPDATE plg_comments_comment SET status = 'pending' WHERE id = ?1", reply);
        String guest = given().get(url).then().extract().body().asString();
        assertTrue(guest.contains("Oben"));
        assertFalse(guest.contains("Unter Wartendem"), "replies below hidden comments stay hidden");
    }

    @Test
    void onlyReadersOfLiveContentMayComment() {
        long restricted = page(Visibility.RESTRICTED);
        long members = page(Visibility.MEMBERS);
        long draft = fixtures.content(ContentType.PAGE, name("draft"), Visibility.PUBLIC, authorId, null, false, null,
                ContentStatus.DRAFT, null);
        Reader member = reader(Role.MEMBER);
        member.browser.get(url(members));

        assertEquals(404, member.comment("/", restricted, null, "Geheim").statusCode());
        assertEquals(404, member.comment("/", draft, null, "Entwurf").statusCode());
        assertEquals(404, member.comment("/", 999_999_999L, null, "Nichts").statusCode());
        assertEquals(0, count(restricted) + count(draft));
        assertEquals(303, member.comment(url(members), members, null, "Mitglieder").statusCode());

        fixtures.acl(restricted, PrincipalType.USER, member.id, AclPermission.READ);
        assertEquals(303, member.comment(url(restricted), restricted, null, "Mit Recht").statusCode());
        assertEquals(1, count(restricted));
    }

    /**
     * Every role against every kind of content (SPEC §6.2, §9, §18): commenting needs reading
     * live content. The oracle is written out here, independently of {@code AccessControl}.
     */
    @Test
    void commentingFollowsTheReadMatrix() {
        List<Role> roles = List.of(Role.MEMBER, Role.CONTRIBUTOR, Role.AUTHOR, Role.EDITOR, Role.ADMIN);
        for (Role role : roles) {
            Reader reader = reader(role);
            long group = fixtures.group(name("gruppe"), reader.id);
            long publicPage = page(Visibility.PUBLIC);
            long membersPage = page(Visibility.MEMBERS);
            long restricted = page(Visibility.RESTRICTED);
            long viaUser = page(Visibility.RESTRICTED);
            fixtures.acl(viaUser, PrincipalType.USER, reader.id, AclPermission.READ);
            long viaGroup = page(Visibility.RESTRICTED);
            fixtures.acl(viaGroup, PrincipalType.GROUP, group, AclPermission.READ);
            long own = fixtures.content(ContentType.PAGE, name("eigen"), Visibility.RESTRICTED, reader.id, null, false,
                    null);
            long draft = fixtures.content(ContentType.PAGE, name("entwurf"), Visibility.PUBLIC, reader.id, null, false,
                    null, ContentStatus.DRAFT, null);
            long scheduled = fixtures.content(ContentType.PAGE, name("geplant"), Visibility.PUBLIC, authorId, null,
                    false, null, ContentStatus.SCHEDULED, OffsetDateTime.now().plusDays(1));

            List<Object[]> cells = List.of(
                    new Object[] {"public", publicPage, true},
                    new Object[] {"members", membersPage, true},
                    new Object[] {"restricted", restricted, role == Role.ADMIN},
                    new Object[] {"restricted via user ACL", viaUser, true},
                    new Object[] {"restricted via group ACL", viaGroup, true},
                    new Object[] {"restricted own", own, true},
                    new Object[] {"own draft", draft, false},
                    new Object[] {"scheduled", scheduled, false});
            reader.browser.get(url(publicPage));
            String stamp = stampFor(reader, publicPage);
            for (Object[] cell : cells) {
                long contentId = (long) cell[1];
                boolean allowed = (boolean) cell[2];
                // The stamp is bound to the content; a stale one still proves access, it only
                // turns an allowed submission into "form expired", which is still a 303.
                ExtractableResponse<Response> response = reader.browser.post(ACTION, "content", Long.toString(contentId),
                        "body", "Matrix", "stamp", stamp);
                assertEquals(allowed ? 303 : 404, response.statusCode(), role + " × " + cell[0]);
            }
        }
    }

    private String stampFor(Reader reader, long contentId) {
        Matcher matcher = STAMP.matcher(reader.browser.get(url(contentId)).body().asString());
        if (!matcher.find()) {
            throw new AssertionError("no form");
        }
        return matcher.group(1);
    }

    @Test
    void textIsEscapedAndLinksAreMarkedAsUserContent() {
        long page = page(Visibility.PUBLIC);
        String url = url(page);
        long id = idOf(reader(Role.EDITOR).comment(url, page, null,
                "<b>fett</b> siehe https://example.org/a?b=1&c=2.\nZeile zwei"));
        String guest = given().get(url).then().extract().body().asString();
        assertTrue(guest.contains("&lt;b&gt;fett&lt;/b&gt;"), guest);
        assertTrue(guest.contains("<a href=\"https://example.org/a?b=1&amp;c=2\" rel=\"nofollow ugc noopener\">"
                + "https://example.org/a?b=1&amp;c=2</a>.<br>Zeile zwei"), guest);
        assertTrue(guest.contains("id=\"comment-" + id + "\""));
        assertFalse(guest.contains("style="), "no inline styles under the CSP");
    }

    @Test
    void commentsGoWithTheirContentAndOutliveTheirAuthor() {
        long page = page(Visibility.PUBLIC);
        long userId = fixtures.user(name("weg"), Role.MEMBER);
        long id = insert(page, null, "Bleibt", "approved");
        sql("UPDATE plg_comments_comment SET user_id = " + userId + " WHERE id = ?1", id);
        // as the application role, like the services
        sql("DELETE FROM app_user WHERE id = ?1", userId);
        assertEquals("Gast", row(id)[1], "the name stays");
        assertEquals(1, count(page));
        sql("DELETE FROM content WHERE id = ?1", page);
        assertEquals(0, count(page));
    }

    @Test
    void previewShowsNoComments() {
        long page = page(Visibility.PUBLIC);
        insert(page, null, "Nicht in der Vorschau", "approved");
        Reader editor = reader(Role.EDITOR);
        String token = editor.browser.api("POST", "/api/v1/contents/" + page + "/preview-token", null, null)
                .jsonPath().getString("url");
        String preview = editor.browser.get(token).body().asString();
        assertFalse(preview.contains("Nicht in der Vorschau"), preview);
    }

    // --- helpers

    private final class Reader {
        final String name;
        final long id;
        final Browser browser;
        String stamp;

        Reader(Role role) {
            name = name(role.code());
            id = accounts.create(name, role, true);
            browser = accounts.signedIn(name, id);
        }

        /** Opens the page (fresh token and stamp) and sends the form. */
        ExtractableResponse<Response> comment(String url, long contentId, Long parent, String body) {
            String page = browser.get(url).body().asString();
            Matcher matcher = STAMP.matcher(page);
            stamp = matcher.find() ? matcher.group(1) : stamp;
            return parent == null
                    ? browser.post(ACTION, "content", Long.toString(contentId), "body", body, "stamp", stamp)
                    : browser.post(ACTION, "content", Long.toString(contentId), "parent", Long.toString(parent),
                            "body", body, "stamp", stamp);
        }
    }

    private Reader reader(Role role) {
        return new Reader(role);
    }

    private static String name(String prefix) {
        return prefix + "c" + NAMES.incrementAndGet();
    }

    private long page(Visibility visibility) {
        return fixtures.content(ContentType.PAGE, name("seite"), visibility, authorId, null, false, null);
    }

    private String url(long page) {
        return "/" + QuarkusTransaction.requiringNew().call(() -> (String) entityManager
                .createNativeQuery("SELECT slug FROM content WHERE id = ?1").setParameter(1, page).getSingleResult());
    }

    private static long idOf(ExtractableResponse<Response> response) {
        Matcher matcher = LOCATION.matcher(String.valueOf(response.header("Location")));
        if (!matcher.matches()) {
            throw new AssertionError("no comment created: " + response.statusCode() + " " + response.header("Location"));
        }
        return Long.parseLong(matcher.group(2));
    }

    private Object[] row(long id) {
        return QuarkusTransaction.requiringNew().call(() -> (Object[]) entityManager.createNativeQuery(
                        "SELECT status, author_name, ip_hash, content_id, depth FROM plg_comments_comment WHERE id = ?1")
                .setParameter(1, id).getSingleResult());
    }

    private long count(long contentId) {
        return QuarkusTransaction.requiringNew().call(() -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM plg_comments_comment WHERE content_id = ?1")
                .setParameter(1, contentId).getSingleResult()).longValue());
    }

    private long insert(long contentId, Long parentId, String body, String status) {
        return QuarkusTransaction.requiringNew().call(() -> ((Number) entityManager.createNativeQuery("""
                        INSERT INTO plg_comments_comment (content_id, parent_id, depth, author_name, body, status)
                        VALUES (?1, cast(?2 AS bigint),
                                coalesce((SELECT depth + 1 FROM plg_comments_comment WHERE id = cast(?2 AS bigint)), 0),
                                'Gast', ?3, ?4)
                        RETURNING id""")
                .setParameter(1, contentId).setParameter(2, parentId).setParameter(3, body).setParameter(4, status)
                .getSingleResult()).longValue());
    }

    private void sql(String statement, long id) {
        QuarkusTransaction.requiringNew().run(() -> entityManager.createNativeQuery(statement)
                .setParameter(1, id).executeUpdate());
    }
}
