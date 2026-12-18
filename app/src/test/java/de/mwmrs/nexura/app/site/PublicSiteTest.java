package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.ContentLookup;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The public website against the seed data (SPEC §6.3, §8, §10.6): what each viewer sees,
 * including widgets and menus, template choice, status codes and cache headers.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class PublicSiteTest {

    private static final String PUBLIC_CACHE = "public, max-age=60, s-maxage=300";
    private static final String NO_STORE = "private, no-store";

    @Inject
    ContentService contentService;

    @Inject
    SettingsService settingsService;

    @Inject
    Fixtures fixtures;

    /** Permalink of a seed post, whatever the current date is. */
    private String post(String slug) {
        Viewer admin = new Viewer(-1L, Role.ADMIN, "test", Set.of());
        ContentLookup.Found found = (ContentLookup.Found) contentService.findPost(admin, slug);
        return Permalinks.post(found.content(), settingsService.site());
    }

    private static ValidatableResponse get(String path) {
        return given().redirects().follow(false).get(path).then();
    }

    // --- Anonymous visitors -----------------------------------------------------------------

    @Test
    void frontPageShowsPublicWidgetsOnly() {
        get("/").statusCode(200)
                .header("Cache-Control", PUBLIC_CACHE)
                .header("ETag", notNullValue())
                .body(containsString("nx-template-front-page"))
                .body(containsString("nx-widget-featured-post"))
                .body(containsString("Willkommen bei Nexura"))
                .body(containsString("Neueste Beiträge"))
                .body(not(containsString("Neuigkeiten für Mitglieder")))
                .body(not(containsString("Interne Planung")))
                .body(not(containsString("Neu für Mitglieder")))
                // Menu: items pointing to unreadable pages are left out.
                .body(containsString(">Über uns</a>"))
                .body(not(containsString(">Mitglieder</a>")))
                .body(not(containsString(">Vorstand</a>")));
    }

    /** SPEC §8.3: absolute canonical, OpenGraph and Twitter card, feed links. */
    @Test
    void postCarriesSeoMetadata() {
        String url = "https://nexura.test" + post("willkommen-bei-nexura");
        get(post("willkommen-bei-nexura")).statusCode(200)
                .body(containsString("<meta property=\"og:type\" content=\"article\">"))
                .body(containsString("<meta property=\"og:title\" content=\"Willkommen bei Nexura\">"))
                .body(containsString("<meta property=\"og:url\" content=\"" + url + "\">"))
                .body(containsString("<meta property=\"og:locale\" content=\"de_DE\">"))
                .body(containsString("<meta property=\"og:site_name\" content=\"Nexura\">"))
                .body(containsString("<meta property=\"article:published_time\" content=\""))
                .body(containsString("<meta property=\"article:modified_time\" content=\""))
                .body(containsString("<meta name=\"twitter:card\" content=\"summary\">"))
                .body(not(containsString("og:image")))
                .body(containsString("<link rel=\"alternate\" type=\"application/rss+xml\" title=\"Nexura\" href=\"/feed\">"));
    }

    @Test
    void frontPageAndArchivesCarrySeoMetadata() {
        get("/").statusCode(200)
                .body(containsString("<link rel=\"canonical\" href=\"https://nexura.test/\">"))
                .body(containsString("<meta name=\"description\" content=\"Ein sicheres, schlankes CMS\">"))
                .body(containsString("<meta property=\"og:type\" content=\"website\">"))
                .body(not(containsString("noindex")))
                .body(not(containsString("article:published_time")));
        get("/category/vereinsleben").statusCode(200)
                .body(containsString("<link rel=\"canonical\" href=\"https://nexura.test/category/vereinsleben\">"))
                .body(containsString("<meta property=\"og:title\" content=\"Vereinsleben\">"))
                .body(containsString("href=\"/category/vereinsleben/feed\">"))
                .body(not(containsString("noindex")));
        get("/category/vereinsleben/page/2").statusCode(200)
                .body(containsString("<link rel=\"canonical\" href=\"https://nexura.test/category/vereinsleben/page/2\">"));
        get("/tag/anleitung").statusCode(200)
                .body(containsString("<link rel=\"canonical\" href=\"https://nexura.test/tag/anleitung\">"))
                .body(not(containsString("/tag/anleitung/feed")));
        get("/author/anna-autorin").statusCode(200)
                .body(containsString("<link rel=\"canonical\" href=\"https://nexura.test/author/anna-autorin\">"));
        get("/gibt-es-nicht").statusCode(404)
                .body(containsString("<meta name=\"robots\" content=\"noindex\">"))
                .body(not(containsString("rel=\"canonical\"")));
    }

    @Test
    @TestSecurity(user = "mitglied")
    void membersContentIsNotIndexed() {
        get(post("neuigkeiten-fuer-mitglieder")).statusCode(200)
                .body(containsString("<meta name=\"robots\" content=\"noindex\">"));
    }

    @Test
    void unchangedPageAnswersNotModified() {
        String etag = get("/").extract().header("ETag");
        given().header("If-None-Match", etag).get("/").then().statusCode(304);
    }

    @Test
    void publicPostUsesSingleTemplateWithSidebarWidgets() {
        get(post("willkommen-bei-nexura")).statusCode(200)
                .header("Cache-Control", PUBLIC_CACHE)
                .body(containsString("nx-template-single\""))
                .body(containsString("<h1 class=\"entry-title\">Willkommen bei Nexura</h1>"))
                .body(containsString("<link rel=\"canonical\" href=\"https://nexura.test" + post("willkommen-bei-nexura")
                        + "\">"))
                .body(containsString("has-sidebar"))
                .body(containsString("nx-widget-recent-posts"))
                .body(containsString("rel=\"tag\">Anleitung</a>"))
                // Comments (plugin comments): guests are asked to sign in, never get a form.
                .body(containsString("<section id=\"comments\""))
                .body(containsString("/login?next="))
                .body(not(containsString("/api/v1/plugins/comments/comments")))
                .body(not(containsString("noindex")))
                // Sidebar lists and counters only contain readable posts.
                .body(not(containsString("Neuigkeiten für Mitglieder")))
                .body(not(containsString(">Neuigkeiten</a> <span")));
    }

    /** SPEC §5.2: the seed post "ohne-seitenleiste" is a commentary; posts without a format carry no label. */
    @Test
    void formatsAreLabelledInListsAndOnThePost() {
        String label = "<span class=\"format-badge format-commentary\">Kommentar</span>";
        get("/category/allgemeines").statusCode(200)
                .body(containsString(label))
                .body(not(containsString("format-analysis")));
        get(post("ohne-seitenleiste")).statusCode(200)
                .body(containsString("<p class=\"entry-format\">" + label + "</p>"));
        get(post("sommerfest")).statusCode(200)
                .body(not(containsString("entry-format")));
    }

    /** SPEC §5.1: the author photo in the byline, the author box, the author archive and post cards. */
    @Test
    void authorPhotosAppearBesideTheName() {
        long author = fixtures.user("site-photo-author", Role.AUTHOR);
        fixtures.content(ContentType.POST, "site-mit-autorenfoto", Visibility.PUBLIC, author, null, false, null);
        UUID photo = fixtures.medium("public", "image/jpeg", null);
        fixtures.photo(author, photo);
        String src = "src=\"/media/" + photo + "/";
        get("/2000/01/site-mit-autorenfoto").statusCode(200)
                .body(containsString("<img class=\"author-photo author-photo-small\" " + src))
                .body(containsString("<img class=\"author-photo author-photo-large\" " + src))
                .body(containsString("alt=\"\" loading=\"lazy\""));
        get("/author/site-photo-author").statusCode(200)
                .body(containsString("<div class=\"archive-author\">"))
                .body(containsString("author-photo-large"))
                .body(containsString("<span class=\"post-card-author\"><img class=\"author-photo author-photo-small\""));

        // Protected images never appear as author photos.
        fixtures.photo(author, fixtures.medium("protected", "image/jpeg", null));
        get("/2000/01/site-mit-autorenfoto").statusCode(200).body(not(containsString("author-photo")));
        get(post("willkommen-bei-nexura")).statusCode(200).body(not(containsString("author-photo")));
    }

    @Test
    void layoutVariantsSelectTheirTemplates() {
        get(post("sommerfest")).statusCode(200)
                .body(containsString("nx-template-single-layout-wide-hero nx-layout-wide-hero"))
                .body(containsString("class=\"entry-hero\""))
                .body(not(containsString("has-sidebar")));
        get(post("ohne-seitenleiste")).statusCode(200)
                .body(containsString("nx-template-single-layout-no-sidebar"))
                .body(not(containsString("has-sidebar")));
        get("/angebot").statusCode(200)
                .body(containsString("nx-template-page-layout-landing"))
                .body(not(containsString("id=\"comments\"")))
                .body(containsString("nx-block-columns nx-columns-3 nx-align-wide"));
    }

    @Test
    void allBlockTypesRenderOnThePublicSite() {
        get(post("alle-blocktypen")).statusCode(200)
                .body(containsString("nx-block-callout nx-callout-warning"))
                .body(containsString("data-nx-embed-src=\"https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?autoplay=1\""))
                .body(not(containsString("<iframe")))
                .body(containsString("<div class=\"nx-block nx-block-html\"><p>Roh <em>HTML</em></p></div>"));
    }

    @Test
    void embedsLoadWithoutJavaScriptAfterTheClick() {
        String path = post("alle-blocktypen");
        // the link to load the player works without JavaScript: the same page with ?embeds=1
        get(path).statusCode(200)
                .body(containsString("id=\"nx-embed-youtube-dQw4w9WgXcQ\""))
                .body(containsString("href=\"?embeds=1#nx-embed-youtube-dQw4w9WgXcQ\""))
                // the compact placeholder still names the data transfer, as tooltip and for screen readers
                .body(containsString("title=\"Video abspielen – dabei werden Daten an YouTube übertragen\""))
                .body(containsString("<span class=\"nx-sr-only\">Video abspielen (dabei werden Daten an YouTube übertragen)</span>"))
                .body(not(containsString("<iframe")));
        // after the click the server renders the player, without autoplay
        get(path + "?embeds=1").statusCode(200)
                .body(containsString("<iframe class=\"nx-embed-frame\" src=\"https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ\""))
                .body(not(containsString("autoplay=1")))
                .body(not(containsString("style=")));
        get(path + "?embeds=yes").statusCode(200).body(not(containsString("<iframe")));
    }

    @Test
    void membersContentRedirectsGuestsToLogin() {
        String path = post("neuigkeiten-fuer-mitglieder");
        get(path).statusCode(302)
                .header("Location", "/login?next=" + path.replace("/", "%2F"))
                .header("Cache-Control", NO_STORE);
        get("/mitglieder").statusCode(302);
        // Inherited from the parent page although the child itself says "public".
        get("/mitglieder/protokolle").statusCode(302);
    }

    @Test
    void restrictedContentLooksExactlyLikeMissingContent() {
        String restricted = get(post("interne-planung")).statusCode(404)
                .header("Cache-Control", PUBLIC_CACHE).extract().body().asString();
        String prefix = post("interne-planung").replace("interne-planung", "");
        String missing = get(prefix + "gibt-es-nicht").statusCode(404).extract().body().asString();
        assertEquals(missing, restricted);
        assertEquals(missing, get("/vorstand").statusCode(404).extract().body().asString());
    }

    @Test
    void contentThatIsNotLiveIsNotFound() {
        String prefix = post("willkommen-bei-nexura").replace("willkommen-bei-nexura", "");
        get(prefix + "ein-entwurf").statusCode(404);
        get(prefix + "geplanter-beitrag").statusCode(404);
    }

    @Test
    void pagesResolveByPath() {
        get("/ueber-uns").statusCode(200).body(containsString("nx-template-page\""));
        get("/ueber-uns/team").statusCode(200).body(containsString("erbt die Sichtbarkeit"));
        get("/team").statusCode(404);
        get("/ueber-uns/gibt-es-nicht").statusCode(404);
    }

    @Test
    void wrongDateInPermalinkRedirectsToCanonicalUrl() {
        get("/1999/01/willkommen-bei-nexura").statusCode(301)
                .header("Location", post("willkommen-bei-nexura"));
    }

    @Test
    void archivesArePaginated() {
        get("/category/vereinsleben").statusCode(200)
                .body(containsString("nx-template-archive"))
                .body(containsString("<h1 class=\"archive-title\">Vereinsleben</h1>"))
                .body(containsString("Seite 1 von 2"))
                .body(containsString("href=\"/category/vereinsleben/page/2\" rel=\"next\""));
        get("/category/vereinsleben/page/2").statusCode(200).body(containsString("Seite 2 von 2"));
        get("/category/vereinsleben/page/3").statusCode(404);
        get("/category/vereinsleben/page/1").statusCode(301).header("Location", "/category/vereinsleben");
        get("/tag/termine").statusCode(200).body(containsString("Schlagwort"));
        get("/author/anna-autorin").statusCode(200).body(containsString("Anna Autorin"));
        get("/category/gibt-es-nicht").statusCode(404);
        get("/author/gibt-es-nicht").statusCode(404);
    }

    @Test
    void membersOnlyCategoryHasNoPublicPosts() {
        get("/category/neuigkeiten").statusCode(200)
                .body(containsString("Hier gibt es noch keine Beiträge."))
                .body(not(containsString("Interne Planung")));
    }

    @Test
    void redirectsTableIsCheckedFirst() {
        get("/alter-pfad").statusCode(301).header("Location", "/ueber-uns");
        get("/geloescht").statusCode(410);
    }

    @Test
    void pathsAreNormalized() {
        get("/ueber-uns/").statusCode(301).header("Location", "/ueber-uns");
        get("/category/vereinsleben/").statusCode(301).header("Location", "/category/vereinsleben");
        get("/ueber-uns/?a=1").statusCode(301).header("Location", "/ueber-uns?a=1");
        // Only /admin itself is a system path, not pages that merely start with "admin".
        get("/administration/").statusCode(301).header("Location", "/administration");
        given().redirects().follow(false).urlEncodingEnabled(false).get("//evil.example/").then()
                .statusCode(301).header("Location", "/evil.example");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin/missing.js", "/q/health", "/preview", "/search/more", "/UEBER-UNS", "/ueber_uns"})
    void systemAndInvalidPathsAreNotContent(String path) {
        get(path).statusCode(404);
    }

    @Test
    void pagesLinkTheHashedStylesheet() {
        String html = get("/").extract().body().asString();
        String href = html.replaceAll("(?s).*<link rel=\"stylesheet\" href=\"([^\"]+)\">.*", "$1");
        assertTrue(href.matches("/theme-assets/default/1\\.5\\.7/css/theme\\.[0-9a-f]{16}\\.css"), href);
        get(href).statusCode(200)
                .header("Content-Type", containsString("text/css"))
                .header("Cache-Control", "public, max-age=31536000, immutable")
                .body(containsString("--color-primary:#1d4ed8"));
    }

    @Test
    void themeAssetsAreServedImmutable() {
        get("/theme-assets/default/1.5.7/js/site.js").statusCode(200)
                .header("Cache-Control", "public, max-age=31536000, immutable")
                .header("Content-Type", containsString("text/javascript"));
        get("/theme-assets/default/1.5.7/../theme.json").statusCode(404);
        get("/theme-assets/default/1.5.7/%2e%2e/theme.json").statusCode(404);
        get("/theme-assets/default/1.5.7/theme.json").statusCode(404);
        get("/theme-assets/other/1.0.0/js/site.js").statusCode(404);
    }

    /** The light/dark switch is hidden without JavaScript; its script runs before the first paint. */
    @Test
    void headerHasColorSchemeSwitch() {
        get("/").statusCode(200)
                .body(containsString("<script src=\"/theme-assets/default/1.5.7/js/color-scheme.js\"></script>"))
                .body(containsString("<button type=\"button\" class=\"nx-color-scheme-toggle\" hidden"
                        + " aria-pressed=\"false\" title=\"Dunkles Farbschema\" aria-label=\"Dunkles Farbschema\">"));
        get("/theme-assets/default/1.5.7/js/color-scheme.js").statusCode(200)
                .header("Content-Type", containsString("text/javascript"))
                .body(containsString("nexura-color-scheme"));
    }

    /** Strict CSP (SPEC §2.2): no inline scripts, styles or style attributes on any page. */
    @Test
    void pagesContainNoInlineScriptsOrStyles() {
        for (String path : List.of("/", post("alle-blocktypen"), post("sommerfest"), "/angebot", "/ueber-uns",
                "/category/vereinsleben", "/author/anna-autorin", "/gibt-es-nicht")) {
            String html = given().get(path).then().extract().body().asString().toLowerCase(Locale.ROOT);
            assertFalse(html.matches("(?s).*<script(?![^>]*\\bsrc=)[^>]*>.*"), path + ": inline script");
            assertFalse(html.contains("<style"), path + ": inline style element");
            assertFalse(html.contains(" style="), path + ": style attribute");
            assertFalse(html.matches("(?s).*\\son[a-z]+=.*"), path + ": event handler attribute");
        }
    }

    // --- Signed-in viewers ------------------------------------------------------------------

    @Test
    @TestSecurity(user = "mitglied")
    void membersSeeMembersContentButNotRestricted() {
        get("/").statusCode(200)
                .header("Cache-Control", NO_STORE)
                .body(containsString("nx-template-front-page-members"))
                .body(containsString("Neu für Mitglieder"))
                .body(containsString("nx-widget-tags"))
                .body(containsString("Neuigkeiten für Mitglieder"))
                .body(not(containsString("Interne Planung")))
                .body(containsString(">Mitglieder</a>"))
                .body(not(containsString(">Vorstand</a>")));
        get(post("neuigkeiten-fuer-mitglieder")).statusCode(200)
                .header("Cache-Control", NO_STORE)
                .body(containsString("<meta name=\"robots\" content=\"noindex\">"));
        get("/mitglieder/protokolle").statusCode(200);
        get(post("interne-planung")).statusCode(404);
        get("/vorstand").statusCode(404);
    }

    @Test
    @TestSecurity(user = "team")
    void groupAclGrantsRead() {
        get(post("interne-planung")).statusCode(200).header("Cache-Control", NO_STORE);
        get("/category/neuigkeiten").statusCode(200)
                .body(containsString("Interne Planung"))
                .body(containsString("Neuigkeiten für Mitglieder"));
    }

    @Test
    @TestSecurity(user = "redaktion")
    void editorReadsRestrictedPagesOnlyThroughAcl() {
        // Vorstand: restricted page shared with the board group, of which the editor is a member.
        get("/vorstand").statusCode(200).body(containsString("Nur für den Vorstand."));
        // Interne Planung: restricted, shared with Team only; editors get no extra read rights.
        get(post("interne-planung")).statusCode(404);
    }

    @Test
    @TestSecurity(user = "unbekannt")
    void unknownSignedInUserIsTreatedAsGuest() {
        get(post("neuigkeiten-fuer-mitglieder")).statusCode(302);
    }

    @Test
    void publicPageCanonicalHeadersAreStable() {
        get("/ueber-uns").header("Vary", equalTo("Cookie"));
    }
}
