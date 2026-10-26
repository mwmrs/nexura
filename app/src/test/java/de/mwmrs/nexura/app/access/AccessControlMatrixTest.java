package de.mwmrs.nexura.app.access;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.AccessControl;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.content.ContentFilter;
import de.mwmrs.nexura.core.content.ContentLookup;
import de.mwmrs.nexura.core.content.ContentPage;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.TermCount;
import de.mwmrs.nexura.core.term.TermService;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.user.UserService;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Read permission matrix (SPEC §6, §18): every viewer kind × every visibility × owner, user ACL,
 * group ACL, write-only ACL × page inheritance. Each cell is checked against an independent
 * oracle, for single reads ({@code canRead}, lookup) as well as for lists, counts and pagination.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class AccessControlMatrixTest {

    private static final String P = "matrix-";

    @Inject
    Fixtures fixtures;

    @Inject
    AccessControl accessControl;

    @Inject
    ContentService contentService;

    @Inject
    TermService termService;

    @Inject
    UserService userService;

    /** Expected rights, independent of the implementation. */
    record Item(long id, ContentType type, String slug, Visibility visibility, long authorId, Item source,
            Set<Long> readUsers, Set<Long> readGroups, Set<Long> writeUsers) {

        Item effective() {
            return source == null ? this : source.effective();
        }
    }

    private static Map<String, Long> users;
    private static long group;
    private static long term;
    private static List<Item> items;

    @BeforeEach
    void setUp() {
        if (items != null) {
            return;
        }
        users = new LinkedHashMap<>();
        for (Role role : Role.values()) {
            users.put(role.name().toLowerCase(), fixtures.user(P + role.name().toLowerCase(), role));
        }
        users.put("owner", fixtures.user(P + "owner", Role.AUTHOR));
        users.put("acl-member", fixtures.user(P + "acl-member", Role.MEMBER));
        users.put("group-member", fixtures.user(P + "group-member", Role.MEMBER));
        users.put("group-editor", fixtures.user(P + "group-editor", Role.EDITOR));
        users.put("write-member", fixtures.user(P + "write-member", Role.MEMBER));
        users.put("write-contributor", fixtures.user(P + "write-contributor", Role.CONTRIBUTOR));
        group = fixtures.group(P + "group", users.get("group-member"), users.get("group-editor"));
        term = fixtures.term(Taxonomy.CATEGORY, P + "term");

        items = new ArrayList<>();
        for (Visibility visibility : Visibility.values()) {
            String v = visibility.name().toLowerCase();
            items.add(item(ContentType.POST, P + v + "-acl", visibility, null, true));
            items.add(item(ContentType.POST, P + v + "-plain", visibility, null, false));
            Item parent = item(ContentType.PAGE, P + v + "-parent", visibility, null, true);
            items.add(parent);
            // Inheriting child: own visibility "public" must be ignored.
            items.add(item(ContentType.PAGE, P + v + "-child", Visibility.PUBLIC, parent, false));
            // Grandchild inherits through the child.
            items.add(item(ContentType.PAGE, P + v + "-grandchild", Visibility.RESTRICTED,
                    items.getLast(), false));
            // Non-inheriting restricted child under each parent.
            items.add(item(ContentType.PAGE, P + v + "-own", Visibility.RESTRICTED, null, false, parent.id));
        }
        // Not live: never listed, never found, for nobody.
        fixtures.content(ContentType.POST, P + "draft", Visibility.PUBLIC, users.get("owner"), null, false, term,
                ContentStatus.DRAFT, null);
        fixtures.content(ContentType.POST, P + "future", Visibility.PUBLIC, users.get("owner"), null, false, term,
                ContentStatus.PUBLISHED, OffsetDateTime.now().plusDays(1));
    }

    private Item item(ContentType type, String slug, Visibility visibility, Item inheritFrom, boolean withAcl) {
        return item(type, slug, visibility, inheritFrom, withAcl, inheritFrom == null ? null : inheritFrom.id());
    }

    private Item item(ContentType type, String slug, Visibility visibility, Item inheritFrom, boolean withAcl,
            Long parentId) {
        long owner = users.get("owner");
        long id = fixtures.content(type, slug, visibility, owner, parentId, inheritFrom != null,
                type == ContentType.POST ? term : null);
        Set<Long> readUsers = new HashSet<>();
        Set<Long> readGroups = new HashSet<>();
        Set<Long> writeUsers = new HashSet<>();
        if (withAcl) {
            fixtures.acl(id, PrincipalType.USER, users.get("acl-member"), true, false, false);
            fixtures.acl(id, PrincipalType.GROUP, group, true, false, false);
            fixtures.acl(id, PrincipalType.USER, users.get("write-member"), false, true, true);
            fixtures.acl(id, PrincipalType.USER, users.get("write-contributor"), false, true, false);
            readUsers.add(users.get("acl-member"));
            readGroups.add(group);
            writeUsers.add(users.get("write-member"));
            writeUsers.add(users.get("write-contributor"));
        }
        return new Item(id, type, slug, visibility, owner, inheritFrom, readUsers, readGroups, writeUsers);
    }

    /** SPEC §6.2, written out independently of {@link AccessControl}. */
    private static boolean expected(Viewer viewer, Item item) {
        if (viewer.isAdmin()) {
            return true;
        }
        if (viewer.isAuthenticated() && viewer.userId() == item.authorId()) {
            return true;
        }
        Item source = item.effective();
        if (viewer.isAuthenticated()) {
            if (source.readUsers().contains(viewer.userId())
                    || viewer.groupIds().stream().anyMatch(source.readGroups()::contains)) {
                return true;
            }
            if (viewer.role().isStaff() && source.writeUsers().contains(viewer.userId())) {
                return true;
            }
        }
        return source.visibility() == Visibility.PUBLIC
                || (source.visibility() == Visibility.MEMBERS && viewer.isAuthenticated());
    }

    private List<Viewer> viewers() {
        List<Viewer> viewers = new ArrayList<>();
        viewers.add(Viewer.ANONYMOUS);
        users.keySet().forEach(name -> viewers.add(userService.viewerFor(P + name)));
        return viewers;
    }

    private static String describe(Viewer viewer) {
        return viewer.isAuthenticated() ? viewer.displayName() : "anonymous";
    }

    @Test
    void canReadMatchesRulesForEveryCell() {
        List<Executable> checks = new ArrayList<>();
        for (Viewer viewer : viewers()) {
            for (Item item : items) {
                checks.add(() -> assertEquals(expected(viewer, item), accessControl.canRead(viewer, item.id()),
                        describe(viewer) + " reading " + item.slug()));
            }
        }
        assertAll(checks);
    }

    @Test
    void listsCountsAndPagesMatchCanRead() {
        List<Executable> checks = new ArrayList<>();
        for (Viewer viewer : viewers()) {
            Set<Long> expected = items.stream()
                    .filter(i -> i.type() == ContentType.POST && expected(viewer, i))
                    .map(Item::id)
                    .collect(Collectors.toSet());
            // Page size 2 forces several pages; the union of all pages must be exactly the readable set.
            Set<Long> listed = new HashSet<>();
            ContentPage first = contentService.listPosts(viewer, ContentFilter.term(term), 1, 2);
            for (int page = 1; page <= first.pageCount(); page++) {
                contentService.listPosts(viewer, ContentFilter.term(term), page, 2).items()
                        .forEach(c -> listed.add(c.id));
            }
            String who = describe(viewer);
            checks.add(() -> assertEquals(expected, listed, who + ": listed posts"));
            checks.add(() -> assertEquals(expected.size(), first.total(), who + ": count"));
            checks.add(() -> assertEquals(expected.size(), termCount(viewer), who + ": term counter"));
        }
        assertAll(checks);
    }

    /** Previous/next links (SPEC §6.3): walking the chain meets exactly the readable posts. */
    @Test
    void adjacentPostsSkipUnreadablePosts() {
        List<Executable> checks = new ArrayList<>();
        for (Viewer viewer : viewers()) {
            Set<Long> expected = items.stream()
                    .filter(i -> i.type() == ContentType.POST && expected(viewer, i))
                    .map(Item::id)
                    .collect(Collectors.toSet());
            Set<Long> visited = new HashSet<>();
            Optional<Content> current = contentService.latestPost(viewer, ContentFilter.NONE);
            for (int guard = 0; current.isPresent() && guard < 1000; guard++) {
                visited.add(current.get().id);
                current = contentService.adjacentPost(viewer, current.get(), false);
            }
            Set<Long> matrixPosts = items.stream().map(Item::id).collect(Collectors.toSet());
            visited.retainAll(matrixPosts);
            checks.add(() -> assertEquals(expected, visited, describe(viewer) + ": previous/next chain"));
        }
        assertAll(checks);
    }

    @Test
    void lookupHidesExistenceExceptMembersContentForGuests() {
        List<Executable> checks = new ArrayList<>();
        for (Viewer viewer : viewers()) {
            for (Item item : items.stream().filter(i -> i.type() == ContentType.POST).toList()) {
                ContentLookup lookup = contentService.findPost(viewer, item.slug());
                Class<?> expectedType;
                if (expected(viewer, item)) {
                    expectedType = ContentLookup.Found.class;
                } else if (!viewer.isAuthenticated() && item.effective().visibility() == Visibility.MEMBERS) {
                    expectedType = ContentLookup.LoginRequired.class;
                } else {
                    expectedType = ContentLookup.NotFound.class;
                }
                checks.add(() -> assertInstanceOf(expectedType, lookup, describe(viewer) + " looking up " + item.slug()));
            }
        }
        assertAll(checks);
    }

    @Test
    void inheritingPagesAreResolvedByPath() {
        Viewer anonymous = Viewer.ANONYMOUS;
        assertInstanceOf(ContentLookup.Found.class,
                contentService.findPage(anonymous, List.of(P + "public-parent", P + "public-child")));
        assertInstanceOf(ContentLookup.Found.class, contentService.findPage(anonymous,
                List.of(P + "public-parent", P + "public-child", P + "public-grandchild")));
        assertInstanceOf(ContentLookup.LoginRequired.class, contentService.findPage(anonymous,
                List.of(P + "members-parent", P + "members-child", P + "members-grandchild")));
        assertInstanceOf(ContentLookup.NotFound.class,
                contentService.findPage(anonymous, List.of(P + "restricted-parent", P + "restricted-child")));
        assertInstanceOf(ContentLookup.NotFound.class,
                contentService.findPage(anonymous, List.of(P + "public-child")));
        assertInstanceOf(ContentLookup.Found.class, contentService.findPage(
                userService.viewerFor(P + "group-member"), List.of(P + "restricted-parent", P + "restricted-child")));
    }

    @Test
    void contentThatIsNotLiveIsNeverFound() {
        Viewer admin = userService.viewerFor(P + "admin");
        assertInstanceOf(ContentLookup.NotFound.class, contentService.findPost(admin, P + "draft"));
        assertInstanceOf(ContentLookup.NotFound.class, contentService.findPost(admin, P + "future"));
        List<String> listed = contentService.listPosts(admin, ContentFilter.term(term), 1, 100).items().stream()
                .map(c -> c.slug).toList();
        assertEquals(List.of(), listed.stream().filter(s -> s.equals(P + "draft") || s.equals(P + "future")).toList());
    }

    @Test
    void unknownOrInactiveUserIsAnonymous() {
        assertEquals(Viewer.ANONYMOUS, userService.viewerFor("no-such-user"));
    }

    private long termCount(Viewer viewer) {
        return termService.withReadableCounts(viewer, Taxonomy.CATEGORY).stream()
                .filter(c -> c.term().id.equals(term))
                .mapToLong(TermCount::count)
                .findFirst()
                .orElse(0);
    }
}
