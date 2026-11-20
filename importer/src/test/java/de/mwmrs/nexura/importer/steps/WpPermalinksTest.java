package de.mwmrs.nexura.importer.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.importer.wp.WpComment;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Old WordPress addresses (SPEC §16.2 step 8) and the order of comments (step 5). */
class WpPermalinksTest {

    private static final WpPermalinks.Post POST = new WpPermalinks.Post(42, "gr%c3%bc%c3%9fe", "2024-05-02 09:07:03",
            List.of("eltern", "kind"), "mila");

    @Test
    void buildsPostAddressesFromEveryTag() {
        assertEquals(Optional.of("/index.php/2024/05/02/gr%c3%bc%c3%9fe/"),
                WpPermalinks.post("/index.php/%year%/%monthnum%/%day%/%postname%/", POST));
        assertEquals(Optional.of("/2024/05/02/09/07/03/42"),
                WpPermalinks.post("/%year%/%monthnum%/%day%/%hour%/%minute%/%second%/%post_id%", POST));
        assertEquals(Optional.of("/eltern/kind/gr%c3%bc%c3%9fe/"), WpPermalinks.post("/%category%/%postname%/", POST));
        assertEquals(Optional.of("/autor/mila/42.html"), WpPermalinks.post("/autor/%author%/%post_id%.html", POST));
        // a tag without a value or an unknown tag: no address
        assertTrue(WpPermalinks.post("/%category%/%postname%/", new WpPermalinks.Post(1, "x", "2024-05-02 09:07:03",
                List.of(), "mila")).isEmpty());
        assertTrue(WpPermalinks.post("/%product%/%postname%/", POST).isEmpty());
    }

    @Test
    void buildsPageAndArchiveAddresses() {
        assertEquals("/index.php/verein/vorstand", WpPermalinks.page("/index.php/%year%/%postname%/",
                List.of("verein", "vorstand")));
        // the static front of a post structure does not apply to pages
        assertEquals("/verein", WpPermalinks.page("/blog/%postname%/", List.of("verein")));
        assertEquals("/index.php/category/eltern/kind",
                WpPermalinks.term("/index.php/%year%/%postname%/", "", "category", List.of("eltern", "kind")));
        assertEquals("/blog/thema/x", WpPermalinks.term("/blog/%postname%/", "/thema/", "category", List.of("x")));
        assertEquals("/tag/x", WpPermalinks.term("/%postname%/", null, "tag", List.of("x")));
        assertEquals("/archiv/2024/tag/x", WpPermalinks.term("/archiv/2024/%postname%", "", "tag", List.of("x")));
    }

    @Test
    void homeInASubdirectoryPrefixesEveryAddress() {
        assertEquals("/wordpress", RedirectsStep.homePath("https://famz.test/wordpress/"));
        assertEquals("", RedirectsStep.homePath("https://famz.test"));
        assertEquals("", RedirectsStep.homePath(null));
    }

    @Test
    void ordersRepliesAfterTheirParents() {
        List<WpComment> comments = List.of(comment(3, 2), comment(1, 0), comment(2, 1), comment(5, 6), comment(6, 5));
        assertEquals(List.of(1L, 2L, 3L, 6L, 5L), CommentsStep.order(comments).stream().map(WpComment::id).toList());
    }

    @Test
    void mapsCommentStatusAndType() {
        assertEquals(Optional.of("approved"), CommentsStep.status("1"));
        assertEquals(Optional.of("pending"), CommentsStep.status("0"));
        assertEquals(Optional.of("spam"), CommentsStep.status("spam"));
        assertEquals(Optional.of("trash"), CommentsStep.status("trash"));
        assertTrue(CommentsStep.status("post-trashed").isEmpty());
        assertTrue(CommentsStep.isComment(""));
        assertTrue(CommentsStep.isComment("comment"));
        assertTrue(!CommentsStep.isComment("pingback") && !CommentsStep.isComment("trackback"));
        assertEquals("Anonym", CommentsStep.authorName(" "));
        assertEquals("A & B", CommentsStep.authorName("A &amp; B"));
    }

    @Test
    void localMenuPathsLoseTheirTrailingSlash() {
        assertEquals("/kontakt", MenusStep.path("/kontakt/"));
        assertEquals("/kontakt?x=1#a", MenusStep.path("/kontakt/?x=1#a"));
        assertEquals("/", MenusStep.path("/"));
        assertEquals("https://partner.example/", MenusStep.path("https://partner.example/"));
    }

    private static WpComment comment(long id, long parent) {
        return new WpComment(id, 100, parent, 0, "A", "", "", "", "", "Text", "1", "comment");
    }
}
