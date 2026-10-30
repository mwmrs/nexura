package de.mwmrs.nexura.app.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.AclPermission;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** {@code /api/v1/groups} for admins and {@code /api/v1/principals} for the ACL dialog (SPEC §6.2, §15). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class GroupApiTest {

    private static final String P = "gapi-";
    private static final String GROUPS = "/api/v1/groups";

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    private static long adminId;
    private static Browser admin;
    private static long authorId;
    private static Browser author;

    @BeforeEach
    void signIn() {
        if (admin == null) {
            adminId = accounts.create(P + "admin", Role.ADMIN, true);
            admin = accounts.signedIn(P + "admin", adminId);
            authorId = accounts.create(P + "author", Role.AUTHOR, true);
            author = accounts.signedIn(P + "author", authorId);
        }
    }

    @Test
    void membershipGrantsAclAccessAtOnce() {
        long post = fixtures.content(ContentType.POST, P + "insiders", Visibility.RESTRICTED, adminId, null, false,
                null);
        String content = "/api/v1/contents/" + post;
        assertEquals(404, author.get(content).statusCode());

        ExtractableResponse<Response> created = admin.api("POST", GROUPS,
                Map.of("name", P + "Redaktion", "description", "Alle aus der Redaktion", "memberIds", List.of()), null);
        assertEquals(201, created.statusCode());
        long id = created.jsonPath().getLong("id");
        assertTrue(created.header("Location").endsWith(GROUPS + "/" + id));
        assertEquals("\"0\"", created.header("ETag"));
        fixtures.acl(post, PrincipalType.GROUP, id, AclPermission.READ);

        ExtractableResponse<Response> joined = admin.api("PUT", GROUPS + "/" + id,
                Map.of("name", P + "Redaktion", "description", "Alle aus der Redaktion", "memberIds", List.of(authorId)),
                "\"0\"");
        assertEquals(200, joined.statusCode());
        assertEquals("\"1\"", joined.header("ETag"));
        assertEquals(List.of(authorId), joined.jsonPath().getList("members.id", Long.class));
        assertEquals("author", joined.jsonPath().getString("members[0].role"));
        assertEquals(200, author.get(content).statusCode());
        assertEquals(List.of(P + "Redaktion"), admin.get("/api/v1/users/" + authorId).jsonPath()
                .getList("groups.name"));
        assertEquals(1, accounts.events(adminId, "group_members_changed"));

        assertEquals(409, admin.api("PUT", GROUPS + "/" + id,
                Map.of("name", P + "Umbenannt", "memberIds", List.of()), "\"0\"").statusCode());
        ExtractableResponse<Response> left = admin.api("PUT", GROUPS + "/" + id,
                Map.of("name", P + "Umbenannt", "memberIds", List.of()), "\"1\"");
        assertEquals(200, left.statusCode());
        assertEquals("\"2\"", left.header("ETag"));
        assertEquals(404, author.get(content).statusCode());
    }

    @Test
    void deletingAGroupRemovesItsAclEntries() {
        long post = fixtures.content(ContentType.POST, P + "group-acl", Visibility.RESTRICTED, adminId, null, false,
                null);
        long id = fixtures.group(P + "Vorübergehend", authorId);
        fixtures.acl(post, PrincipalType.GROUP, id, AclPermission.WRITE);
        assertEquals(200, author.get("/api/v1/contents/" + post).statusCode());

        assertEquals(428, admin.api("DELETE", GROUPS + "/" + id, null, null).statusCode());
        assertEquals(204, admin.api("DELETE", GROUPS + "/" + id, null, "\"0\"").statusCode());
        assertEquals(404, admin.get(GROUPS + "/" + id).statusCode());
        ExtractableResponse<Response> acl = admin.get("/api/v1/contents/" + post + "/acl");
        assertEquals(List.of(), acl.jsonPath().getList(""));
        assertEquals("\"1\"", acl.header("ETag"));
        assertEquals(404, author.get("/api/v1/contents/" + post).statusCode());
        assertEquals(1, accounts.events(adminId, "group_deleted"));
    }

    @Test
    void inputIsValidated() {
        fixtures.group(P + "Vergeben");
        ExtractableResponse<Response> invalid = admin.api("POST", GROUPS,
                Map.of("name", P + "vergeben", "memberIds", List.of(-5L)), null);
        assertEquals(422, invalid.statusCode());
        assertEquals(List.of("name", "memberIds"), invalid.jsonPath().getList("errors.field"));
        assertEquals("memberIds", admin.api("POST", GROUPS, Map.of("name", P + "Ohne Liste"), null).jsonPath()
                .getString("errors[0].field"));
        assertEquals(422, admin.api("POST", GROUPS, Map.of("name", " ", "memberIds", List.of()), null).statusCode());
    }

    @Test
    void listIsForAdminsOnly() {
        fixtures.group(P + "Liste A");
        fixtures.group(P + "Liste B", authorId);
        ExtractableResponse<Response> list = admin.get(GROUPS + "?q=" + P + "liste");
        assertEquals(200, list.statusCode());
        assertEquals(2, list.jsonPath().getLong("total"));
        assertEquals(List.of(0, 1), list.jsonPath().getList("items.members"));
        assertEquals(403, author.get(GROUPS).statusCode());
        assertEquals(403, author.api("POST", GROUPS, Map.of("name", P + "Eigene", "memberIds", List.of()), null)
                .statusCode());
    }

    @Test
    void principalsRevealOnlyNames() {
        long member = fixtures.user(P + "mitglied", Role.MEMBER);
        long inactive = accounts.create(P + "inaktiv", Role.AUTHOR, false);
        accounts.deactivate(inactive);
        long group = fixtures.group(P + "Lesekreis");
        long contributorId = accounts.create(P + "contributor", Role.CONTRIBUTOR, true);
        Browser contributor = accounts.signedIn(P + "contributor", contributorId);

        ExtractableResponse<Response> found = contributor.get("/api/v1/principals?q=" + P);
        assertEquals(200, found.statusCode());
        List<Map<String, Object>> principals = found.jsonPath().getList("");
        assertTrue(principals.contains(Map.of("type", "user", "id", (int) member, "name", P + "mitglied",
                "readOnly", true)));
        assertTrue(principals.contains(Map.of("type", "user", "id", (int) authorId, "name", P + "author",
                "readOnly", false)));
        assertTrue(principals.contains(Map.of("type", "group", "id", (int) group, "name", P + "Lesekreis",
                "readOnly", false)));
        assertFalse(principals.stream().anyMatch(p -> p.get("id").equals((int) inactive) && p.get("type").equals("user")));
        assertFalse(found.body().asString().contains("@example.test"));

        List<String> types = contributor.get("/api/v1/principals?q=" + P + "&type=group").jsonPath()
                .getList("type");
        assertTrue(!types.isEmpty() && types.stream().allMatch("group"::equals));
        assertEquals(422, contributor.get("/api/v1/principals?type=role").statusCode());

        long memberWithLogin = accounts.create(P + "leser", Role.MEMBER, true);
        Browser reader = accounts.signedIn(P + "leser", memberWithLogin);
        assertEquals(403, reader.get("/api/v1/principals").statusCode());
    }
}
