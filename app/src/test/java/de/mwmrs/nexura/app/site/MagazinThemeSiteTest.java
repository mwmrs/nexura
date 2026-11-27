package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.app.testing.Themes;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.ContentLookup;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The example theme magazin from {@code examples/themes}: a news-magazine look with ticker, lead
 * stories and sidebar, no Tailwind, JavaScript only for embeds.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class MagazinThemeSiteTest {

    private static final String ASSETS = "/theme-assets/magazin/1.7.1/";
    private static final Pattern TITLE_LINK = Pattern.compile("class=\"(?:card|headline)-title\"><a href=\"([^\"]+)\"");

    @Inject
    Themes themes;

    @Inject
    Fixtures fixtures;

    @Inject
    EntityManager entityManager;

    @Inject
    ContentService contentService;

    @Inject
    SettingsService settingsService;

    @BeforeEach
    void activate() {
        themes.activate("magazin");
    }

    @AfterEach
    void restore() {
        themes.reset();
    }

    @Test
    void frontPageHasTickerLeadStoriesAndSidebar() {
        String html = get("/").statusCode(200)
                .body(containsString("<body class=\"magazin accent-red nx-template-front-page"))
                .body(containsString("href=\"" + ASSETS + "css/magazin.css\""))
                .body(containsString("<div class=\"ticker-bar\">"))
                .body(containsString("<aside class=\"sidebar\""))
                .body(containsString("<footer class=\"site-footer\">"))
                .body(containsString("<button type=\"button\" class=\"nx-color-scheme-toggle\" hidden"
                        + " aria-pressed=\"false\""))
                .body(not(containsString("style=")))
                .extract().asString();
        // JavaScript only as progressive enhancement: files of the theme, no inline code. The colour
        // scheme script runs before the first paint, so it is not deferred.
        assertEquals(List.of("<script src=\"" + ASSETS + "js/color-scheme.js\"></script>",
                        "<script src=\"" + ASSETS + "js/magazin.js\" defer></script>"),
                java.util.regex.Pattern.compile("<script[^>]*>[^<]*</script>").matcher(html).results()
                        .map(java.util.regex.MatchResult::group).toList());

        // The lead: the newest post as the lead story, the next four as tiles. Other test classes add
        // posts, so the test compares links instead of expecting particular seed posts.
        String lead = between(html, "<section class=\"container lead\"", "<div class=\"container frame");
        assertTrue(lead.contains("card card-lead"), lead);
        List<String> story = links(between(lead, "nx-widget-featured-post", "nx-widget-recent-posts"));
        List<String> tiles = links(lead.substring(lead.indexOf("nx-widget-recent-posts")));
        assertEquals(1, story.size(), lead);
        assertEquals(4, tiles.size(), lead);
        // The main column ("Im Fokus", then cards) continues after them: all these widgets are unique.
        List<String> main = links(between(html, "<main id=\"main\"", "</main>"));
        assertFalse(main.isEmpty());
        Set<String> all = new HashSet<>(story);
        all.addAll(tiles);
        all.addAll(main);
        assertEquals(story.size() + tiles.size() + main.size(), all.size(), "no post twice: " + all);
        String focus = between(html, "nx-style-focus", "</section>");
        assertTrue(focus.contains("class=\"headline-title\""), focus);
        assertTrue(html.indexOf("nx-style-focus") < html.indexOf("nx-style-cards"), "Im Fokus comes first");
        // The sidebar may repeat posts (no unique); its category block links to the archive.
        String club = between(html, "<span><a href=\"/category/vereinsleben\">Vereinsleben</a></span>", "</section>");
        assertTrue(club.contains("class=\"headline-title\""), club);
        // Tags as a cloud sized by weight, without counts.
        String tags = between(html, "nx-widget-tags", "</section>");
        assertTrue(tags.contains("<li class=\"term-level-"), tags);
        assertFalse(tags.contains("term-count"), tags);
        assertTrue(club.contains("<p class=\"section-more\"><a href=\"/category/vereinsleben\">Mehr aus Vereinsleben</a>"),
                club);
        // Guests never see members content, not even in the lead.
        assertFalse(html.contains("Neuigkeiten für Mitglieder"));
    }

    @Test
    void listsShowFeaturedImages() {
        UUID image = UUID.randomUUID();
        QuarkusTransaction.requiringNew().run(() -> entityManager.createNativeQuery(
                        "INSERT INTO media (public_id, storage_key, original_filename, mime_type, size_bytes, sha256,"
                                + " width, height, alt_text) VALUES (?1, ?2, 'x.jpg', 'image/jpeg', 1, repeat('0', 64),"
                                + " 1600, 1000, 'Festzelt')")
                .setParameter(1, image)
                .setParameter(2, "media/" + image + "/original")
                .executeUpdate());
        String front = get("/").statusCode(200).extract().asString();
        String url = links(between(front, "nx-widget-featured-post", "nx-widget-recent-posts")).getFirst();
        long post = id(url.substring(url.lastIndexOf('/') + 1));
        Object before = QuarkusTransaction.requiringNew().call(() -> entityManager
                .createNativeQuery("SELECT featured_media_id FROM content WHERE id = ?1")
                .setParameter(1, post)
                .getSingleResult());
        fixtures.featuredMedia(post, image);
        try {
            String html = get("/").statusCode(200).extract().asString();
            String lead = between(html, "<section class=\"container lead\"", "<div class=\"container frame");
            assertTrue(lead.contains("card card-lead has-image"), lead);
            assertTrue(lead.contains("srcset=\"/media/" + image + "/w320.webp 320w"), lead);
            assertTrue(lead.contains("alt=\"Festzelt\" fetchpriority=\"high\""), lead);
            // The sidebar list shows the same post first, its image small and lazily.
            String sidebar = between(html, "<aside class=\"sidebar\"", "</aside>");
            assertTrue(sidebar.contains("sizes=\"6.5rem\" width=\"1600\" height=\"1000\" alt=\"Festzelt\""
                    + " loading=\"lazy\""), sidebar);
        } finally {
            QuarkusTransaction.requiringNew().run(() -> entityManager
                    .createNativeQuery("UPDATE content SET featured_media_id = CAST(?2 AS bigint) WHERE id = ?1")
                    .setParameter(1, post)
                    .setParameter(2, before == null ? null : before.toString())
                    .executeUpdate());
        }
    }

    @Test
    void postsHaveBreadcrumbsLabelsAndTags() {
        get(post("willkommen-bei-nexura")).statusCode(200)
                .body(containsString("nx-template-single\""))
                .body(containsString("<nav class=\"breadcrumbs\" aria-label=\"Brotkrümelnavigation\">"))
                .body(containsString("<li><a href=\"/category/allgemeines\">Allgemeines</a></li>"))
                .body(containsString("<li aria-current=\"page\">Willkommen bei Nexura</li>"))
                .body(containsString("<ul class=\"cat-labels\""))
                .body(containsString("<span class=\"entry-tags-label\">Markiert:</span>"))
                .body(containsString("rel=\"tag\">Anleitung</a>"))
                .body(containsString("class=\"post-navigation\""))
                .body(containsString("frame with-sidebar"))
                .body(containsString("<section id=\"comments\""))
                .body(not(containsString("style=")));
    }

    @Test
    void fullWidthLayoutsHaveNoSidebar() {
        long author = fixtures.user("magazin-wide-" + System.nanoTime(), Role.EDITOR);
        fixtures.content(ContentType.POST, "magazin-breit", Visibility.PUBLIC, author, null, false, null);
        fixtures.content(ContentType.PAGE, "magazin-seite-breit", Visibility.PUBLIC, author, null, false, null);
        QuarkusTransaction.requiringNew().run(() -> entityManager
                .createNativeQuery("UPDATE content SET layout = 'full-width'"
                        + " WHERE slug IN ('magazin-breit', 'magazin-seite-breit')")
                .executeUpdate());
        get(post("magazin-breit")).statusCode(200)
                .body(containsString("nx-template-single-layout-full-width nx-layout-full-width"))
                .body(containsString("<div class=\"full-width\">"))
                .body(not(containsString("with-sidebar")));
        get("/magazin-seite-breit").statusCode(200)
                .body(containsString("nx-template-page-layout-full-width nx-layout-full-width"))
                .body(not(containsString("with-sidebar")));
        // Layout variants of the default theme fall back to the standard templates.
        get(post("sommerfest")).statusCode(200).body(containsString("nx-template-single\""));
    }

    @Test
    void formatsAreLabelled() {
        String label = "<span class=\"format-badge format-commentary\">Kommentar</span>";
        get("/category/allgemeines").statusCode(200).body(containsString(label));
        assertTrue(entryHeader(post("ohne-seitenleiste")).contains(label));
        assertFalse(entryHeader(post("willkommen-bei-nexura")).contains("format-badge"));
    }

    /** The header of a single post, without the lists in the sidebar. */
    private static String entryHeader(String path) {
        String html = get(path).extract().body().asString();
        return html.substring(html.indexOf("<header class=\"entry-header\">"), html.indexOf("</header>",
                html.indexOf("<header class=\"entry-header\">")));
    }

    @Test
    void authorPhotosAppearBesideTheName() {
        long author = fixtures.user("magazin-photo-author", Role.AUTHOR);
        fixtures.content(ContentType.POST, "magazin-mit-autorenfoto", Visibility.PUBLIC, author, null, false, null);
        UUID photo = fixtures.medium("public", "image/jpeg", null);
        fixtures.photo(author, photo);
        String src = "src=\"/media/" + photo + "/";
        assertTrue(entryHeader("/2000/01/magazin-mit-autorenfoto")
                .contains("<img class=\"author-photo author-photo-small\" " + src));
        get("/2000/01/magazin-mit-autorenfoto").statusCode(200)
                .body(containsString("<aside class=\"author-box\" aria-label=\"Autor\">"))
                .body(containsString("<img class=\"author-photo author-photo-large\" " + src))
                .body(containsString("Alle Beiträge von magazin-photo-author"));
        get("/author/magazin-photo-author").statusCode(200)
                .body(containsString("<div class=\"archive-author\">"))
                .body(containsString("<span class=\"card-author\"><img class=\"author-photo author-photo-small\""));
    }

    @Test
    void archivesRender() {
        get("/category/vereinsleben").statusCode(200)
                .body(containsString("nx-template-archive"))
                .body(containsString("<p class=\"archive-kind\">Kategorie</p>"))
                .body(containsString("<h1>Vereinsleben</h1>"))
                .body(containsString("<li aria-current=\"page\">Vereinsleben</li>"))
                .body(containsString("<ol class=\"archive-list\">"));
        get("/tag/anleitung").statusCode(200).body(containsString("<p class=\"archive-kind\">Schlagwort</p>"));
        get("/author/anna-autorin").statusCode(200).body(containsString("<h1>Anna Autorin</h1>"));
    }

    @Test
    @TestSecurity(user = "mitglied")
    void membersGetTheirFrontPage() {
        get("/").statusCode(200)
                .body(containsString("nx-template-front-page-members"))
                .body(containsString("Neu für Mitglieder"))
                .body(containsString("<section class=\"container lead\""));
        // Members get their own list below the lead, again without repeating it.
        String html = get("/").statusCode(200).extract().asString();
        List<String> lead = links(between(html, "<section class=\"container lead\"", "<div class=\"container frame"));
        List<String> main = links(between(html, "<main id=\"main\"", "</main>"));
        assertFalse(main.isEmpty());
        assertTrue(main.stream().noneMatch(lead::contains), "no post twice: " + lead + " / " + main);
    }

    @Test
    void otherPagesRenderWithTheTheme() {
        get("/search?q=nexura").statusCode(200)
                .body(containsString("nx-template-search"))
                .body(containsString("<ol class=\"search-hits\">"))
                .body(containsString("<mark>"));
        get("/gibt-es-nicht").statusCode(404)
                .body(containsString("nx-template-404"))
                .body(containsString("<body class=\"magazin"));
        get("/ueber-uns").statusCode(200).body(containsString("nx-template-page\""));
        // Account pages use the theme layout, so the light/dark switch and its script are there too.
        get("/login").statusCode(200)
                .body(containsString("href=\"" + ASSETS + "css/magazin.css\""))
                .body(containsString("<script src=\"" + ASSETS + "js/color-scheme.js\"></script>"))
                .body(containsString("class=\"nx-color-scheme-toggle\""))
                .body(containsString("<div class=\"nx-auth-page\">"));
    }

    @Test
    void stylesheetAndFontsAreServed() {
        get(ASSETS + "css/magazin.css").statusCode(200)
                .header("Content-Type", containsString("text/css"))
                .body(containsString("Nexura Magazin"))
                .body(containsString("url('../fonts/oxygen-400-latin.woff2')"));
        get(ASSETS + "fonts/oxygen-400-latin.woff2").statusCode(200)
                .header("Content-Type", containsString("font/woff2"));
        get(ASSETS + "fonts/encode-sans-condensed-700-latin.woff2").statusCode(200);
        get(ASSETS + "../FONTS-LICENSE.txt").statusCode(404);
        get(ASSETS + "theme.json").statusCode(404);
    }

    private long id(String slug) {
        return ((ContentLookup.Found) contentService.findPost(admin(), slug)).content().id;
    }

    private String post(String slug) {
        ContentLookup.Found found = (ContentLookup.Found) contentService.findPost(admin(), slug);
        return Permalinks.post(found.content(), settingsService.site());
    }

    private static Viewer admin() {
        return new Viewer(-1L, Role.ADMIN, "test", Set.of());
    }

    /** The targets of the title links of teasers, in order. */
    private static List<String> links(String html) {
        List<String> links = new ArrayList<>();
        Matcher m = TITLE_LINK.matcher(html);
        while (m.find()) {
            links.add(m.group(1));
        }
        return links;
    }

    private static String between(String html, String start, String end) {
        int from = html.indexOf(start);
        assertTrue(from >= 0, "missing " + start);
        int to = html.indexOf(end, from);
        assertTrue(to >= 0, "missing " + end);
        return html.substring(from, to);
    }

    private static ValidatableResponse get(String path) {
        return given().redirects().follow(false).get(path).then();
    }
}
