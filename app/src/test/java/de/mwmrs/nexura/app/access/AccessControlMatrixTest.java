package de.mwmrs.nexura.app.access;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.AccessControl;
import de.mwmrs.nexura.core.content.AclPermission;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.content.ContentFilter;
import de.mwmrs.nexura.core.content.ContentLookup;
import de.mwmrs.nexura.core.content.ContentPage;
import de.mwmrs.nexura.core.content.ContentSearch;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.SearchPage;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.editing.ContentList;
import de.mwmrs.nexura.core.editing.ContentQuery;
import de.mwmrs.nexura.core.editing.ContentSummary;
import de.mwmrs.nexura.core.site.SiteDocuments;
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
import java.util.HashMap;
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
 * Permission matrix (SPEC §6, §18): every viewer kind × every visibility × owner, user ACL,
 * group ACL, every ACL level (also for members, who are capped at reading) × page inheritance. Each
 * cell is checked against an independent oracle, for single reads ({@code canRead}, lookup) as well
 * as for lists, counts and pagination; writing, deleting and managing access likewise, including
 * contributors, whose rights end with publication, and the admin content list. Feeds and sitemap
 * contain exactly the public live items, whoever asks.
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
    ContentSearch contentSearch;

    @Inject
    TermService termService;

    @Inject
    UserService userService;

    @Inject
    ContentEditor editor;

    @Inject
    SiteDocuments documents;

    /** Expected rights, independent of the implementation. */
    record Item(long id, ContentType type, String slug, Visibility visibility, ContentStatus status, long authorId,
            Item source, Map<Long, AclPermission> aclUsers, Map<Long, AclPermission> aclGroups) {

        Item effective() {
            return source == null ? this : source.effective();
        }
    }

    private static Map<String, Long> users;
    private static long group;
    private static long writers;
    private static long term;
    private static List<Item> items;
    /** Pages of a contributor in every status a contributor can reach, not all live. */
    private static List<Item> drafts;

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
        users.put("contributor-owner", fixtures.user(P + "contributor-owner", Role.CONTRIBUTOR));
        users.put("group-writer", fixtures.user(P + "group-writer", Role.AUTHOR));
        users.put("group-writer-member", fixtures.user(P + "group-writer-member", Role.MEMBER));
        group = fixtures.group(P + "group", users.get("group-member"), users.get("group-editor"));
        writers = fixtures.group(P + "writers", users.get("group-writer"), users.get("group-writer-member"));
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
        drafts = new ArrayList<>();
        for (Visibility visibility : Visibility.values()) {
            for (ContentStatus status : List.of(ContentStatus.DRAFT, ContentStatus.PENDING, ContentStatus.PUBLISHED)) {
                String slug = P + "by-contributor-" + visibility.code() + "-" + status.code();
                long id = fixtures.content(ContentType.PAGE, slug, visibility, users.get("contributor-owner"), null,
                        false, null, status, OffsetDateTime.parse("2000-01-01T00:00:00Z"));
                Map<Long, AclPermission> aclUsers = new HashMap<>();
                Map<Long, AclPermission> aclGroups = new HashMap<>();
                acl(id, aclUsers, PrincipalType.USER, users.get("write-contributor"), AclPermission.DELETE);
                acl(id, aclGroups, PrincipalType.GROUP, writers, AclPermission.WRITE);
                drafts.add(new Item(id, ContentType.PAGE, slug, visibility, status, users.get("contributor-owner"),
                        null, aclUsers, aclGroups));
            }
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
        Map<Long, AclPermission> aclUsers = new HashMap<>();
        Map<Long, AclPermission> aclGroups = new HashMap<>();
        if (withAcl) {
            acl(id, aclUsers, PrincipalType.USER, users.get("acl-member"), AclPermission.READ);
            acl(id, aclGroups, PrincipalType.GROUP, group, AclPermission.READ);
            acl(id, aclUsers, PrincipalType.USER, users.get("write-member"), AclPermission.DELETE);
            acl(id, aclUsers, PrincipalType.USER, users.get("write-contributor"), AclPermission.WRITE);
            acl(id, aclGroups, PrincipalType.GROUP, writers, AclPermission.DELETE);
        }
        return new Item(id, type, slug, visibility, ContentStatus.PUBLISHED, owner, inheritFrom, aclUsers, aclGroups);
    }

    private void acl(long contentId, Map<Long, AclPermission> expected, PrincipalType type, long principal,
            AclPermission permission) {
        fixtures.acl(contentId, type, principal, permission);
        expected.put(principal, permission);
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
        // Every ACL level includes reading, for members as well as for staff.
        if (viewer.isAuthenticated() && (source.aclUsers().containsKey(viewer.userId())
                || viewer.groupIds().stream().anyMatch(source.aclGroups()::containsKey))) {
            return true;
        }
        return source.visibility() == Visibility.PUBLIC
                || (source.visibility() == Visibility.MEMBERS && viewer.isAuthenticated());
    }

    /** Writing and deleting (SPEC §6.1, §6.2), written out independently of {@link AccessControl}. */
    private static boolean expected(Viewer viewer, Item item, AclPermission level) {
        if (level == AclPermission.READ) {
            return expected(viewer, item);
        }
        if (viewer.isAdmin()) {
            return true;
        }
        if (!viewer.isAuthenticated() || viewer.role() == Role.MEMBER) {
            return false;
        }
        if (viewer.role() == Role.CONTRIBUTOR
                && item.status() != ContentStatus.DRAFT && item.status() != ContentStatus.PENDING) {
            return false;
        }
        if (viewer.userId() == item.authorId()) {
            return true;
        }
        Item source = item.effective();
        if (viewer.role() == Role.EDITOR && source.visibility() != Visibility.RESTRICTED) {
            return true;
        }
        AclPermission own = source.aclUsers().get(viewer.userId());
        return (own != null && own.includes(level)) || viewer.groupIds().stream()
                .map(source.aclGroups()::get)
                .anyMatch(granted -> granted != null && granted.includes(level));
    }

    private static boolean live(Item item) {
        return item.status() == ContentStatus.PUBLISHED;
    }

    private static List<Item> allItems() {
        List<Item> all = new ArrayList<>(items);
        all.addAll(drafts);
        return all;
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
    void canWriteAndCanDeleteMatchRulesForEveryCell() {
        List<Executable> checks = new ArrayList<>();
        for (Viewer viewer : viewers()) {
            for (Item item : allItems()) {
                checks.add(() -> assertEquals(expected(viewer, item, AclPermission.WRITE),
                        accessControl.canWrite(viewer, item.id()), describe(viewer) + " writing " + item.slug()));
                checks.add(() -> assertEquals(expected(viewer, item, AclPermission.DELETE),
                        accessControl.canDelete(viewer, item.id()), describe(viewer) + " deleting " + item.slug()));
                // Only admins and the owner pass on rights, never editors or ACL entries.
                boolean manage = viewer.isAdmin() || (viewer.isAuthenticated() && viewer.role() != Role.MEMBER
                        && viewer.userId() == item.authorId());
                checks.add(() -> assertEquals(manage, accessControl.canManageAccess(viewer, item.authorId()),
                        describe(viewer) + " managing access to " + item.slug()));
            }
        }
        assertAll(checks);
    }

    /** The admin list shows live readable content plus everything the viewer may edit, with matching flags. */
    @Test
    void adminListMatchesRulesForEveryViewer() {
        List<Item> all = allItems();
        Set<Long> known = all.stream().map(Item::id).collect(Collectors.toSet());
        List<Executable> checks = new ArrayList<>();
        for (Viewer viewer : viewers()) {
            Set<Long> expected = all.stream()
                    .filter(i -> (live(i) && expected(viewer, i)) || expected(viewer, i, AclPermission.WRITE))
                    .map(Item::id)
                    .collect(Collectors.toSet());
            Map<Long, ContentSummary> listed = new HashMap<>();
            ContentList first = editor.list(viewer, query(1));
            for (int page = 1; (page - 1) * 7 < first.total(); page++) {
                editor.list(viewer, query(page)).items().forEach(c -> listed.put(c.id(), c));
            }
            listed.keySet().retainAll(known);
            String who = describe(viewer);
            checks.add(() -> assertEquals(expected, listed.keySet(), who + ": admin list"));
            for (Item item : all) {
                ContentSummary summary = listed.get(item.id());
                if (summary != null) {
                    checks.add(() -> assertEquals(expected(viewer, item, AclPermission.WRITE),
                            summary.permissions().write(), who + ": write flag of " + item.slug()));
                    checks.add(() -> assertEquals(expected(viewer, item, AclPermission.DELETE),
                            summary.permissions().delete(), who + ": delete flag of " + item.slug()));
                }
            }
        }
        assertAll(checks);
    }

    private static ContentQuery query(int page) {
        return new ContentQuery(null, null, null, null, null, P, ContentQuery.Sort.TITLE, false, page, 7);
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

    /**
     * Search (SPEC §6.3): every title contains "matrix"; the hits over all pages are exactly the live
     * posts and pages the viewer may read, and the count matches the pages.
     */
    @Test
    void searchMatchesCanRead() {
        List<Item> all = allItems();
        Set<Long> known = all.stream().map(Item::id).collect(Collectors.toSet());
        List<Executable> checks = new ArrayList<>();
        for (Viewer viewer : viewers()) {
            Set<Long> expected = all.stream()
                    .filter(i -> live(i) && expected(viewer, i))
                    .map(Item::id)
                    .collect(Collectors.toSet());
            Set<Long> found = new HashSet<>();
            SearchPage first = contentSearch.search(viewer, "matrix", 1, 5);
            for (int page = 1; page <= first.pageCount(); page++) {
                contentSearch.search(viewer, "matrix", page, 5).hits().forEach(h -> found.add(h.content().id));
            }
            long total = found.size();
            found.retainAll(known);
            String who = describe(viewer);
            checks.add(() -> assertEquals(expected, found, who + ": search hits"));
            checks.add(() -> assertEquals(total, first.total(), who + ": search count"));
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

    /** SPEC §6.2: feeds and sitemap contain only public content; they are built for no viewer at all. */
    @Test
    void feedAndSitemapContainExactlyPublicLiveContent() {
        String sitemap = documents.sitemap().body();
        String feed = documents.categoryFeed(P + "term").orElseThrow().body();
        List<Executable> checks = new ArrayList<>();
        for (Item item : allItems()) {
            boolean expected = live(item) && item.effective().visibility() == Visibility.PUBLIC;
            String loc = "/" + item.slug() + "</loc>";
            checks.add(() -> assertEquals(expected, sitemap.contains(loc), "sitemap: " + item.slug()));
            if (item.type() == ContentType.POST) {
                String link = "/" + item.slug() + "</link>";
                checks.add(() -> assertEquals(expected, feed.contains(link), "feed: " + item.slug()));
            }
        }
        for (String notLive : List.of(P + "draft", P + "future")) {
            checks.add(() -> assertEquals(false, sitemap.contains("/" + notLive + "</loc>"), "sitemap: " + notLive));
            checks.add(() -> assertEquals(false, feed.contains("/" + notLive + "</link>"), "feed: " + notLive));
        }
        assertAll(checks);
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
