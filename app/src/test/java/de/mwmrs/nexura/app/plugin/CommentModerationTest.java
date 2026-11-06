package de.mwmrs.nexura.app.plugin;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.app.testing.Mails;
import de.mwmrs.nexura.app.testing.Plugins;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Moderation of the plugin {@code comments} (SPEC §9): who moderates which comments, what a status
 * change does on the site, deleting, the admin page in {@code auth/me} and the moderator mail.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class CommentModerationTest {

    private static final String API = "/api/v1/plugins/comments/moderation";
    private static final String FORM = "/api/v1/plugins/comments/comments";
    private static final Pattern STAMP = Pattern.compile("name=\"stamp\" value=\"([^\"]*)\"");
    private static final Pattern LOCATION = Pattern.compile("#comment-(\\d+)$");
    private static final AtomicInteger NAMES = new AtomicInteger();

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @Inject
    Plugins plugins;

    @Inject
    EntityManager entityManager;

    @Inject
    MockMailbox mailbox;

    @BeforeEach
    void setUp() {
        plugins.settings("comments", "{\"minSeconds\": 0}");
        mailbox.clear();
    }

    @AfterEach
    void tearDown() {
        plugins.reset("comments");
        plugins.enabled("comments", true);
    }

    @Test
    void moderatorsSeeTheirScopeOnly() {
        User author = user(Role.AUTHOR);
        User otherAuthor = user(Role.AUTHOR);
        User editor = user(Role.EDITOR);
        User admin = user(Role.ADMIN);
        long own = page(Visibility.PUBLIC, author.id);
        long foreign = page(Visibility.PUBLIC, otherAuthor.id);
        long restricted = page(Visibility.RESTRICTED, otherAuthor.id);
        long onOwn = insert(own, "Unter dem eigenen");
        long onForeign = insert(foreign, "Unter einem fremden");
        long onRestricted = insert(restricted, "Unter einem eingeschränkten");

        assertTrue(pendingIds(author).contains(onOwn));
        assertFalse(pendingIds(author).contains(onForeign));
        assertTrue(pendingIds(editor).containsAll(List.of(onOwn, onForeign)));
        assertFalse(pendingIds(editor).contains(onRestricted), "editors see restricted content only with an ACL");
        assertTrue(pendingIds(admin).containsAll(List.of(onOwn, onForeign, onRestricted)));

        assertEquals(404, status(author, onForeign, "approved").statusCode());
        assertEquals(404, status(editor, onRestricted, "approved").statusCode());
        assertEquals(404, status(admin, Long.MAX_VALUE, "approved").statusCode());
        assertEquals("pending", row(onForeign)[0]);
        assertEquals(200, status(author, onOwn, "approved").statusCode());

        JsonPath list = author.browser.get(API).jsonPath();
        assertFalse(list.getBoolean("canDelete"));
        assertEquals(1, list.getInt("counts.approved"));
        assertEquals(0, list.getInt("counts.spam"));
    }

    @Test
    void otherRolesAndGuestsAreRefused() {
        long page = page(Visibility.PUBLIC, user(Role.AUTHOR).id);
        long comment = insert(page, "Text");
        for (Role role : List.of(Role.CONTRIBUTOR, Role.MEMBER)) {
            User user = user(role);
            assertEquals(403, user.browser.get(API).statusCode(), role.code());
            assertEquals(403, status(user, comment, "approved").statusCode(), role.code());
        }
        assertEquals(401, given().redirects().follow(false).get(API).statusCode());
        User editor = user(Role.EDITOR);
        assertEquals(403, withoutCsrf(editor, comment), "state changes need the CSRF header");
        assertEquals("pending", row(comment)[0]);
    }

    @Test
    void approvingAndTrashingChangeTheSite() {
        User author = user(Role.AUTHOR);
        long page = page(Visibility.PUBLIC, author.id);
        String url = url(page);
        long comment = insert(page, "Sichtbar nach Freigabe");
        assertFalse(given().get(url).body().asString().contains("Sichtbar nach Freigabe"));

        ExtractableResponse<Response> approved = status(author, comment, "approved");
        assertEquals(200, approved.statusCode());
        assertEquals("approved", approved.jsonPath().getString("status"));
        assertEquals(url, approved.jsonPath().getString("contentUrl"));
        Object[] row = row(comment);
        assertEquals("approved", row[0]);
        assertEquals(author.id, ((Number) row[1]).longValue());
        assertTrue(given().get(url).body().asString().contains("Sichtbar nach Freigabe"));

        assertEquals(200, status(author, comment, "trash").statusCode());
        assertFalse(given().get(url).body().asString().contains("Sichtbar nach Freigabe"));
        assertEquals(400, status(author, comment, "deleted").statusCode());
        assertEquals(404, author.browser.get(API + "?status=deleted").statusCode());
    }

    @Test
    void onlyAdminsAndEditorsDeleteAndOnlySpamOrTrash() {
        User author = user(Role.AUTHOR);
        User editor = user(Role.EDITOR);
        long page = page(Visibility.PUBLIC, author.id);
        long comment = insert(page, "Werbung");
        long reply = insert(page, comment, "Antwort");

        assertEquals(409, editor.browser.api("DELETE", API + "/" + comment, null, null).statusCode());
        assertEquals(200, status(editor, comment, "spam").statusCode());
        assertEquals(1, audit("comment_spam", comment));
        assertEquals(403, author.browser.api("DELETE", API + "/" + comment, null, null).statusCode());
        assertEquals(204, editor.browser.api("DELETE", API + "/" + comment, null, null).statusCode());
        assertEquals(0, count(comment) + count(reply), "replies go with it");
        assertEquals(1, audit("comment_deleted", comment));
        assertEquals(404, editor.browser.api("DELETE", API + "/" + comment, null, null).statusCode());
    }

    @Test
    void disabledPluginHasNoPageAndNoEndpoints() {
        User editor = user(Role.EDITOR);
        JsonPath me = editor.browser.get("/api/v1/auth/me").jsonPath();
        assertEquals("moderation", me.getString("pluginPages.find { it.plugin == 'comments' }.path"));
        assertEquals("ModerationTile", me.getString("pluginPages.find { it.plugin == 'comments' }.tile"));
        assertTrue(user(Role.CONTRIBUTOR).browser.get("/api/v1/auth/me").jsonPath()
                .getList("pluginPages.findAll { it.plugin == 'comments' }").isEmpty(), "not for contributors");

        plugins.enabled("comments", false);
        assertTrue(editor.browser.get("/api/v1/auth/me").jsonPath()
                .getList("pluginPages.findAll { it.plugin == 'comments' }").isEmpty());
        assertEquals(404, editor.browser.get(API).statusCode());
    }

    @Test
    void moderatorsGetAMailForPendingCommentsIfEnabled() {
        User author = user(Role.AUTHOR);
        User otherAuthor = user(Role.AUTHOR);
        User editor = user(Role.EDITOR);
        long page = page(Visibility.PUBLIC, author.id);
        User member = user(Role.MEMBER);

        comment(member, page, "Ohne Benachrichtigung");
        assertTrue(Mails.none(mailbox, email(editor)), "notify is off by default");

        plugins.settings("comments", "{\"minSeconds\": 0, \"notify\": true}");
        comment(member, page, "Geheimer Kommentartext");
        Mail mail = Mails.await(mailbox, email(editor), "Neuer Kommentar wartet auf Freigabe");
        assertTrue(mail.getText().contains(member.name), mail.getText());
        assertTrue(mail.getText().contains("/admin/plugin/comments/moderation"), mail.getText());
        assertFalse(mail.getText().contains("Geheimer Kommentartext"), "no comment text in mails");
        Mails.await(mailbox, email(author), "Neuer Kommentar");
        assertTrue(Mails.none(mailbox, email(otherAuthor)), "only the content's author");
        assertTrue(Mails.none(mailbox, email(member)), "not the commenter");

        mailbox.clear();
        comment(editor, page, "Vom Editor, sofort freigegeben");
        assertTrue(Mails.none(mailbox, email(author)), "approved comments need no mail");
    }

    // --- helpers

    private record User(String name, long id, Browser browser) {
    }

    private User user(Role role) {
        String name = role.code() + "m" + NAMES.incrementAndGet();
        long id = accounts.create(name, role, true);
        return new User(name, id, accounts.signedIn(name, id));
    }

    private static String email(User user) {
        return user.name + "@example.test";
    }

    private List<Long> pendingIds(User user) {
        ExtractableResponse<Response> response = user.browser.get(API + "?status=pending");
        assertEquals(200, response.statusCode(), response.body().asString());
        return response.jsonPath().getList("items.id", Long.class);
    }

    private static ExtractableResponse<Response> status(User user, long id, String status) {
        return user.browser.api("PUT", API + "/" + id, Map.of("status", status), null);
    }

    private static int withoutCsrf(User user, long id) {
        return given().redirects().follow(false).cookies(Map.of(Browser.SESSION, user.browser.cookie(Browser.SESSION)))
                .header("X-Forwarded-For", user.browser.ip()).contentType("application/json")
                .body(Map.of("status", "approved")).put(API + "/" + id).statusCode();
    }

    private void comment(User user, long page, String body) {
        String html = user.browser.get(url(page)).body().asString();
        Matcher stamp = STAMP.matcher(html);
        assertTrue(stamp.find(), html);
        ExtractableResponse<Response> sent = user.browser.post(FORM, "content", Long.toString(page), "body", body,
                "stamp", stamp.group(1));
        assertEquals(303, sent.statusCode());
        assertTrue(LOCATION.matcher(sent.header("Location")).find(), sent.header("Location"));
    }

    private long page(Visibility visibility, long authorId) {
        return fixtures.content(ContentType.PAGE, "moderation" + NAMES.incrementAndGet(), visibility, authorId, null,
                false, null);
    }

    private String url(long page) {
        return "/" + QuarkusTransaction.requiringNew().call(() -> (String) entityManager
                .createNativeQuery("SELECT slug FROM content WHERE id = ?1").setParameter(1, page).getSingleResult());
    }

    private long insert(long contentId, String body) {
        return insert(contentId, null, body);
    }

    private long insert(long contentId, Long parentId, String body) {
        return QuarkusTransaction.requiringNew().call(() -> ((Number) entityManager.createNativeQuery("""
                        INSERT INTO plg_comments_comment (content_id, parent_id, depth, author_name, body, status)
                        VALUES (?1, cast(?2 AS bigint), CASE WHEN cast(?2 AS bigint) IS NULL THEN 0 ELSE 1 END, 'Gast',
                                cast(?3 AS text), 'pending')
                        RETURNING id""")
                .setParameter(1, contentId).setParameter(2, parentId).setParameter(3, body)
                .getSingleResult()).longValue());
    }

    private Object[] row(long id) {
        return QuarkusTransaction.requiringNew().call(() -> (Object[]) entityManager.createNativeQuery(
                        "SELECT status, moderated_by FROM plg_comments_comment WHERE id = ?1")
                .setParameter(1, id).getSingleResult());
    }

    private long count(long id) {
        return QuarkusTransaction.requiringNew().call(() -> ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM plg_comments_comment WHERE id = ?1")
                .setParameter(1, id).getSingleResult()).longValue());
    }

    private long audit(String event, long comment) {
        return QuarkusTransaction.requiringNew().call(() -> ((Number) entityManager.createNativeQuery("""
                        SELECT count(*) FROM security_event
                        WHERE type = 'plugin' AND details->>'event' = ?1 AND details->>'comment' = ?2""")
                .setParameter(1, event).setParameter(2, Long.toString(comment))
                .getSingleResult()).longValue());
    }
}
