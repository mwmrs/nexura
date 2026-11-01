package de.mwmrs.nexura.app.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.app.testing.Mails;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.auth.Tokens;
import de.mwmrs.nexura.core.content.AclPermission;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.user.AppUser;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code /api/v1/users}: user management for admins (SPEC §13.1, §13.3, §15). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class UserApiTest {

    private static final String P = "uapi-";
    private static final String USERS = "/api/v1/users";

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @Inject
    MockMailbox mailbox;

    private static long adminId;
    private static Browser admin;

    @BeforeEach
    void signIn() {
        if (admin == null) {
            adminId = accounts.create(P + "admin", Role.ADMIN, true);
            admin = accounts.signedIn(P + "admin", adminId);
        }
    }

    @Test
    void onlyAdminsManageUsers() {
        long editorId = accounts.create(P + "editor", Role.EDITOR, true);
        Browser editor = accounts.signedIn(P + "editor", editorId);
        assertEquals(403, editor.get(USERS).statusCode());
        assertEquals(403, editor.get(USERS + "/" + adminId).statusCode());
        assertEquals(403, editor.api("POST", USERS, Map.of("email", P + "x@example.test", "role", "admin"), null)
                .statusCode());
        assertEquals(403, editor.api("DELETE", USERS + "/" + editorId + "/totp", null, null).statusCode());
    }

    @Test
    void invitationCreatesAnAccountWithoutPassword() {
        String email = P + "invited@example.test";
        ExtractableResponse<Response> created = admin.api("POST", USERS,
                Map.of("email", email, "displayName", "Neue Person", "role", "author"), null);
        assertEquals(201, created.statusCode());
        long id = created.jsonPath().getLong("user.id");
        assertTrue(created.header("Location").endsWith(USERS + "/" + id));
        assertEquals("\"0\"", created.header("ETag"));
        assertEquals("author", created.jsonPath().getString("user.role"));
        assertEquals("Neue Person", created.jsonPath().getString("user.displayName"));
        assertEquals(P + "invited", created.jsonPath().getString("user.username"));
        assertTrue(created.jsonPath().getBoolean("user.invitationPending"));
        assertTrue(Mails.link(Mails.await(mailbox, email)).startsWith("/invite"));
        assertEquals(1, accounts.events(id, "user_created"));
        assertEquals(1, accounts.events(id, "invite_sent"));

        mailbox.clear();
        assertEquals(200, admin.api("POST", USERS + "/" + id + "/invitation", null, null).statusCode());
        Mails.await(mailbox, email);
        assertEquals(2, accounts.events(id, "invite_sent"));

        ExtractableResponse<Response> taken = admin.api("POST", USERS, Map.of("email", email.toUpperCase(),
                "role", "member"), null);
        assertEquals(422, taken.statusCode());
        assertEquals("email", taken.jsonPath().getString("errors[0].field"));
        assertEquals(422, admin.api("POST", USERS, Map.of("email", "kein-at", "role", "member"), null).statusCode());
        assertEquals(422, admin.api("POST", USERS, Map.of("email", P + "norole@example.test"), null).statusCode());
        assertEquals(422, admin.api("POST", USERS + "/" + adminId + "/invitation", null, null).statusCode());
    }

    @Test
    void updatesUseOptimisticLockingAndAreAudited() {
        long id = accounts.create(P + "changed", Role.AUTHOR, true);
        String path = USERS + "/" + id;
        ExtractableResponse<Response> read = admin.get(path);
        assertEquals(200, read.statusCode());
        assertEquals("private, no-store", read.header("Cache-Control"));
        assertEquals("\"0\"", read.header("ETag"));
        assertEquals(P + "changed@example.test", read.jsonPath().getString("user.email"));
        assertEquals(List.of(), read.jsonPath().getList("groups"));

        Map<String, Object> change = input(P + "changed", P + "neu@example.test", "Geändert", P + "geaendert",
                "editor", true);
        assertEquals(428, admin.api("PUT", path, change, null).statusCode());
        assertEquals(409, admin.api("PUT", path, change, "\"3\"").statusCode());
        ExtractableResponse<Response> updated = admin.api("PUT", path, change, "\"0\"");
        assertEquals(200, updated.statusCode());
        assertEquals("\"1\"", updated.header("ETag"));
        assertEquals("editor", updated.jsonPath().getString("user.role"));
        assertEquals(P + "geaendert", updated.jsonPath().getString("user.slug"));
        assertEquals(1, accounts.events(id, "role_changed"));
        assertEquals(1, accounts.events(id, "user_updated"));
        assertEquals(409, admin.api("PUT", path, change, "\"0\"").statusCode());

        // Unchanged input keeps the version.
        assertEquals("\"1\"", admin.api("PUT", path, change, "\"1\"").header("ETag"));

        ExtractableResponse<Response> invalid = admin.api("PUT", path, input("mit leerzeichen", "x@", "", "Kein Slug",
                null, null), "\"1\"");
        assertEquals(422, invalid.statusCode());
        assertEquals(List.of("username", "email", "displayName", "slug", "role", "active"),
                invalid.jsonPath().getList("errors.field"));
        assertEquals(422, admin.api("PUT", path, input(P + "admin", P + "neu@example.test", "x", P + "geaendert",
                "editor", true), "\"1\"").statusCode());
    }

    @Test
    void changingTheAddressWithdrawsTheInvitation() {
        String email = P + "tippfehler@example.test";
        long id = admin.api("POST", USERS, Map.of("email", email, "role", "member"), null).jsonPath()
                .getLong("user.id");
        String link = Mails.link(Mails.await(mailbox, email));
        AppUser user = accounts.user(id);
        assertEquals(200, admin.api("PUT", USERS + "/" + id, input(user.username, P + "richtig@example.test",
                user.displayName, user.slug, "member", true), "\"0\"").statusCode());
        Browser invitee = new Browser();
        invitee.get(link);
        assertEquals(410, invitee.get("/invite/accept").statusCode());
    }

    @Test
    void ownAddressChangesAndTheUserManagementDoNotOverwriteEachOther() {
        long id = accounts.create(P + "selfmail", Role.MEMBER, false);
        Browser user = new Browser();
        user.login(P + "selfmail", Accounts.PASSWORD, null);
        user.get("/account");

        // An admin changing the address withdraws a pending change of the user.
        user.post("/account/email", "email", P + "selfmail-1@example.test");
        String pending = Mails.link(Mails.await(mailbox, P + "selfmail-1@example.test"));
        AppUser before = accounts.user(id);
        assertEquals(200, admin.api("PUT", USERS + "/" + id, input(before.username, P + "selfmail-admin@example.test",
                before.displayName, before.slug, "member", true), "\"0\"").statusCode());
        Browser mailClient = new Browser();
        mailClient.get(pending);
        assertEquals(410, mailClient.get("/account/email/confirm").statusCode());

        // A confirmed change of the user makes an open admin form stale.
        user.get("/account");
        user.post("/account/email", "email", P + "selfmail-2@example.test");
        mailClient.get(Mails.link(Mails.await(mailbox, P + "selfmail-2@example.test")));
        mailClient.get("/account/email/confirm");
        mailClient.post("/account/email/confirm");
        AppUser after = accounts.user(id);
        assertEquals(P + "selfmail-2@example.test", after.email);
        assertEquals(409, admin.api("PUT", USERS + "/" + id, input(after.username, P + "selfmail-admin@example.test",
                after.displayName, after.slug, "member", true), "\"1\"").statusCode());
        assertEquals(P + "selfmail-2@example.test", accounts.user(id).email);
    }

    @Test
    void adminsCannotLockThemselvesOut() {
        AppUser self = accounts.user(adminId);
        String path = USERS + "/" + adminId;
        String version = admin.get(path).header("ETag");
        ExtractableResponse<Response> demoted = admin.api("PUT", path, input(self.username, self.email,
                self.displayName, self.slug, "editor", false), version);
        assertEquals(422, demoted.statusCode());
        assertEquals(List.of("role", "active"), demoted.jsonPath().getList("errors.field"));
        assertEquals(422, admin.api("DELETE", path, null, version).statusCode());
        assertEquals(422, admin.api("DELETE", path + "/totp", null, null).statusCode());
        assertEquals("admin", admin.get(path).jsonPath().getString("user.role"));
    }

    @Test
    void aDemotedAdminLosesAccessAtOnce() {
        long otherId = accounts.create(P + "other-admin", Role.ADMIN, true);
        Browser other = accounts.signedIn(P + "other-admin", otherId);
        AppUser user = accounts.user(otherId);
        assertEquals(200, admin.api("PUT", USERS + "/" + otherId, input(user.username, user.email,
                user.displayName, user.slug, "author", true), "\"0\"").statusCode());
        assertEquals(403, other.get(USERS).statusCode());

        // The demoted admin can no longer change anyone, even with an old form.
        AppUser self = accounts.user(adminId);
        assertEquals(403, other.api("PUT", USERS + "/" + adminId, input(self.username, self.email,
                self.displayName, self.slug, "member", true), "\"0\"").statusCode());
    }

    @Test
    void deactivationEndsAllSessions() {
        long id = accounts.create(P + "deactivated", Role.AUTHOR, true);
        Browser browser = accounts.signedIn(P + "deactivated", id);
        AppUser user = accounts.user(id);
        assertEquals(200, admin.api("PUT", USERS + "/" + id, input(user.username, user.email, user.displayName,
                user.slug, "author", false), "\"0\"").statusCode());
        assertEquals(List.of(), accounts.sessions(id));
        assertEquals(401, browser.get("/api/v1/auth/me").statusCode());
        assertEquals(1, accounts.events(id, "user_deactivated"));

        assertEquals(200, admin.api("PUT", USERS + "/" + id, input(user.username, user.email, user.displayName,
                user.slug, "author", true), "\"1\"").statusCode());
        assertEquals(1, accounts.events(id, "user_activated"));
    }

    @Test
    void sessionsUnlockAndTwoFactorReset() {
        long id = accounts.create(P + "reset", Role.EDITOR, true);
        Browser browser = accounts.signedIn(P + "reset", id);
        ExtractableResponse<Response> detail = admin.get(USERS + "/" + id);
        assertEquals(1, detail.jsonPath().getInt("activeSessions"));
        assertTrue(detail.jsonPath().getBoolean("user.totpEnabled"));

        ExtractableResponse<Response> revoked = admin.api("DELETE", USERS + "/" + id + "/sessions", null, null);
        assertEquals(200, revoked.statusCode());
        assertEquals(0, revoked.jsonPath().getInt("activeSessions"));
        assertEquals(401, browser.get("/api/v1/auth/me").statusCode());
        assertEquals(1, accounts.events(id, "sessions_revoked"));

        accounts.lockOut(id);
        assertTrue(admin.get(USERS + "/" + id).jsonPath().getString("user.lockedUntil") != null);
        ExtractableResponse<Response> unlocked = admin.api("POST", USERS + "/" + id + "/unlock", null, null);
        assertNull(unlocked.jsonPath().getString("user.lockedUntil"));
        assertEquals(0, accounts.user(id).failedLogins);

        accounts.signedIn(P + "reset", id);
        ExtractableResponse<Response> reset = admin.api("DELETE", USERS + "/" + id + "/totp", null, null);
        assertEquals(200, reset.statusCode());
        assertFalse(reset.jsonPath().getBoolean("user.totpEnabled"));
        assertEquals(List.of(), accounts.sessions(id));
        AppUser user = accounts.user(id);
        assertNull(user.totpSecret);
        assertEquals(1, accounts.events(id, "mfa_reset"));

        // Staff must set up 2FA again before doing anything else (SPEC §13.2).
        Browser again = new Browser();
        ExtractableResponse<Response> login = again.login(P + "reset", Accounts.PASSWORD, "/admin/");
        assertTrue(login.header("Location").endsWith("/login/2fa-setup?next=%2Fadmin%2F"), login.header("Location"));
        assertEquals(401, again.get("/api/v1/auth/me").statusCode());
    }

    @Test
    void deletingReassignsContentAndRemovesAclEntries() {
        long id = accounts.create(P + "leaving", Role.AUTHOR, true);
        long heir = accounts.create(P + "heir", Role.EDITOR, true);
        long member = fixtures.user(P + "member", Role.MEMBER);
        long owned = fixtures.content(ContentType.POST, P + "owned", Visibility.PUBLIC, id, null, false, null);
        long shared = fixtures.content(ContentType.POST, P + "shared", Visibility.RESTRICTED, heir, null, false, null);
        fixtures.acl(shared, PrincipalType.USER, id, AclPermission.WRITE);
        String path = USERS + "/" + id;
        long sharedVersion = admin.get("/api/v1/contents/" + shared).jsonPath().getLong("version");

        assertEquals(428, admin.api("DELETE", path, null, null).statusCode());
        ExtractableResponse<Response> missing = admin.api("DELETE", path, null, "\"0\"");
        assertEquals(422, missing.statusCode());
        assertEquals("reassignTo", missing.jsonPath().getString("errors[0].field"));
        assertEquals(422, admin.api("DELETE", path + "?reassignTo=" + member, null, "\"0\"").statusCode());
        assertEquals(422, admin.api("DELETE", path + "?reassignTo=" + id, null, "\"0\"").statusCode());

        assertEquals(204, admin.api("DELETE", path + "?reassignTo=" + heir, null, "\"0\"").statusCode());
        assertEquals(404, admin.get(path).statusCode());
        ExtractableResponse<Response> moved = admin.get("/api/v1/contents/" + owned);
        assertEquals(heir, moved.jsonPath().getLong("authorId"));
        assertEquals(1, moved.jsonPath().getLong("version"));
        ExtractableResponse<Response> acl = admin.get("/api/v1/contents/" + shared + "/acl");
        assertEquals(List.of(), acl.jsonPath().getList(""));
        assertEquals("\"" + (sharedVersion + 1) + "\"", acl.header("ETag"));
        assertEquals(1, accounts.events(id, "user_deleted"));
    }

    @Test
    void sensitiveChangesNeedAFreshConfirmation() {
        long id = accounts.create(P + "stale-admin", Role.ADMIN, true);
        Browser stale = accounts.signedIn(P + "stale-admin", id);
        accounts.age(Tokens.hash(stale.cookie(Browser.SESSION)), Duration.ofMinutes(11), Duration.ZERO);

        assertEquals(200, stale.get(USERS).statusCode());
        ExtractableResponse<Response> refused = stale.api("POST", USERS,
                Map.of("email", P + "late@example.test", "role", "member"), null);
        assertEquals(403, refused.statusCode());
        assertEquals("application/problem+json", refused.contentType());
        assertEquals("urn:nexura:problem:reauth-required", refused.jsonPath().getString("type"));
        assertEquals(0, accounts.countByEmail(P + "late@example.test"));
        assertEquals(403, stale.api("DELETE", USERS + "/" + adminId + "/sessions", null, null).statusCode());
        assertEquals(403, stale.api("POST", "/api/v1/groups", Map.of("name", P + "late", "memberIds", List.of()),
                null).statusCode());

        // The admin sends the browser to the re-authentication page and back.
        assertEquals(200, stale.get("/account/reauth?next=%2Fadmin%2Fusers").statusCode());
        ExtractableResponse<Response> confirmed = stale.post("/account/reauth", "password", Accounts.PASSWORD,
                "code", accounts.code(id), "next", "/admin/users");
        assertEquals(303, confirmed.statusCode());
        assertTrue(confirmed.header("Location").endsWith("/admin/users"), confirmed.header("Location"));
        assertEquals(201, stale.api("POST", USERS, Map.of("email", P + "late@example.test", "role", "member"), null)
                .statusCode());
    }

    @Test
    void listIsFilteredAndPaged() {
        accounts.create(P + "list-a", Role.CONTRIBUTOR, true);
        accounts.create(P + "list-b", Role.CONTRIBUTOR, true);
        ExtractableResponse<Response> list = admin.get(USERS + "?q=" + P + "list-&role=contributor&size=1");
        assertEquals(200, list.statusCode());
        assertEquals(2, list.jsonPath().getLong("total"));
        assertEquals(List.of(P + "list-a"), list.jsonPath().getList("items.username"));
        assertEquals(422, admin.get(USERS + "?size=101").statusCode());
        assertEquals(422, admin.get(USERS + "?role=root").statusCode());
    }

    private static Map<String, Object> input(String username, String email, String displayName, String slug,
            String role, Boolean active) {
        Map<String, Object> input = new HashMap<>();
        input.put("username", username);
        input.put("email", email);
        input.put("displayName", displayName);
        input.put("slug", slug);
        input.put("role", role);
        input.put("active", active);
        return input;
    }
}
