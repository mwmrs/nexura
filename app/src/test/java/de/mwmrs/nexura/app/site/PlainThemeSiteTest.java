package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;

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
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The example theme plain from {@code examples/themes}, installed like a theme in
 * {@code /data/themes}: no Tailwind, own regions and layout variants (SPEC §19, M6 acceptance).
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class PlainThemeSiteTest {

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
        themes.activate("plain");
    }

    @AfterEach
    void restore() {
        themes.reset();
    }

    @Test
    void frontPageUsesTheThemesRegionsAndStylesheet() {
        get("/").statusCode(200)
                .body(containsString("<body class=\"plain accent-green nx-template-front-page"))
                .body(containsString("<header class=\"masthead\">"))
                .body(containsString("nx-widget-site-branding"))
                .body(containsString("<footer class=\"colophon\">"))
                .body(containsString("href=\"/theme-assets/plain/1.5.3/css/plain.css\""))
                .body(not(containsString("site-header")))
                .body(not(containsString("<script")))
                .body(not(containsString("style=")));
    }

    @Test
    void unknownLayoutVariantsFallBackToTheStandardTemplate() {
        // sommerfest uses wide-hero from the default theme, which plain does not offer.
        get(post("sommerfest")).statusCode(200)
                .body(containsString("nx-template-single\""))
                .body(not(containsString("nx-layout-wide-hero")))
                .body(containsString("frame with-aside"));
        get("/angebot").statusCode(200)
                .body(containsString("nx-template-page\""));
    }

    @Test
    void ownLayoutVariantsSelectTheirTemplates() {
        long author = fixtures.user("plain-author-" + System.nanoTime(), Role.EDITOR);
        fixtures.content(ContentType.PAGE, "plain-schmal", Visibility.PUBLIC, author, null, false, null);
        QuarkusTransaction.requiringNew().run(() -> entityManager
                .createNativeQuery("UPDATE content SET layout = 'narrow' WHERE slug = 'plain-schmal'")
                .executeUpdate());
        get("/plain-schmal").statusCode(200)
                .body(containsString("nx-template-page-layout-narrow nx-layout-narrow"))
                .body(containsString("<div class=\"narrow\">"))
                .body(containsString("<section id=\"comments\""))
                .body(not(containsString("with-aside")));
    }

    @Test
    void fullWidthPostsHaveNoAside() {
        long author = fixtures.user("plain-wide-" + System.nanoTime(), Role.EDITOR);
        fixtures.content(ContentType.POST, "plain-breit", Visibility.PUBLIC, author, null, false, null);
        QuarkusTransaction.requiringNew().run(() -> entityManager
                .createNativeQuery("UPDATE content SET layout = 'full-width' WHERE slug = 'plain-breit'")
                .executeUpdate());
        get(post("plain-breit")).statusCode(200)
                .body(containsString("nx-template-single-layout-full-width nx-layout-full-width"))
                .body(containsString("<section id=\"comments\""))
                .body(containsString("/login?next="))
                .body(not(containsString("with-aside")));
    }

    @Test
    void formatsAreLabelled() {
        String label = "<p class=\"format-label format-commentary\">Kommentar</p>";
        get("/category/allgemeines").statusCode(200).body(containsString(label));
        get(post("ohne-seitenleiste")).statusCode(200).body(containsString(label));
    }

    @Test
    void authorPhotosAppearBesideTheName() {
        long author = fixtures.user("plain-photo-author", Role.AUTHOR);
        fixtures.content(ContentType.POST, "plain-mit-autorenfoto", Visibility.PUBLIC, author, null, false, null);
        fixtures.photo(author, fixtures.medium("public", "image/jpeg", null));
        get("/2000/01/plain-mit-autorenfoto").statusCode(200)
                .body(containsString("author-photo-small"))
                .body(containsString("<p class=\"author-box\"><img class=\"author-photo author-photo-large\""));
        get("/author/plain-photo-author").statusCode(200)
                .body(containsString("<div class=\"archive-author\">"));
    }

    @Test
    void archivesRender() {
        get("/category/vereinsleben").statusCode(200)
                .body(containsString("nx-template-archive"))
                .body(containsString("<h1>Vereinsleben</h1>"));
        get("/author/anna-autorin").statusCode(200)
                .body(containsString("nx-template-archive"))
                .body(containsString("<h1>Anna Autorin</h1>"));
        get("/tag/anleitung").statusCode(200).body(containsString("nx-template-archive"));
    }

    @Test
    @TestSecurity(user = "mitglied")
    void membersGetTheirFrontPage() {
        get("/").statusCode(200)
                .body(containsString("nx-template-front-page-members"))
                .body(containsString("Neu für Mitglieder"));
    }

    @Test
    void otherPagesRenderWithTheTheme() {
        get("/search?q=nexura").statusCode(200).body(containsString("nx-template-search"))
                .body(containsString("<body class=\"plain"));
        get("/gibt-es-nicht").statusCode(404).body(containsString("nx-template-404"))
                .body(containsString("<body class=\"plain"));
        // Account pages come from the built-in defaults with the theme stylesheet.
        get("/login").statusCode(200).body(containsString("href=\"/theme-assets/plain/1.5.3/css/plain.css\""));
    }

    @Test
    void assetsComeFromTheInstalledTheme() {
        get("/theme-assets/plain/1.5.3/css/plain.css").statusCode(200)
                .header("Content-Type", containsString("text/css"))
                .header("Cache-Control", containsString("immutable"))
                .body(containsString("Nexura Plain"));
        get("/theme-assets/plain/1.5.3/theme.json").statusCode(404);
        get("/theme-assets/plain/1.5.3/css/../theme.json").statusCode(404);
        get("/theme-assets/default/1.0.0/js/site.js").statusCode(404);
    }

    private String post(String slug) {
        Viewer admin = new Viewer(-1L, Role.ADMIN, "test", Set.of());
        ContentLookup.Found found = (ContentLookup.Found) contentService.findPost(admin, slug);
        return Permalinks.post(found.content(), settingsService.site());
    }

    private static ValidatableResponse get(String path) {
        return given().redirects().follow(false).get(path).then();
    }
}
