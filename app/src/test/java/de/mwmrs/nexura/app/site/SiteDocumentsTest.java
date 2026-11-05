package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.ContentLookup;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.site.SiteDocuments;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.response.Response;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Test;

/**
 * Feeds, sitemap, robots.txt and security.txt (SPEC §8.1) against the seed data: only public live
 * content, the same answer for every viewer, public caching with ETag. The full permission matrix
 * for feeds and sitemap is in {@code AccessControlMatrixTest}.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class SiteDocumentsTest {

    private static final String BASE = "https://nexura.test";
    private static final String PUBLIC_CACHE = "public, max-age=60, s-maxage=300";

    @Inject
    ContentService contentService;

    @Inject
    SettingsService settingsService;

    @Inject
    SiteDocuments documents;

    private String post(String slug) {
        Viewer admin = new Viewer(-1L, Role.ADMIN, "test", Set.of());
        ContentLookup.Found found = (ContentLookup.Found) contentService.findPost(admin, slug);
        return BASE + Permalinks.post(found.content(), settingsService.site());
    }

    private static ValidatableResponse get(String path) {
        return given().redirects().follow(false).get(path).then();
    }

    private static void wellFormed(String xml) {
        assertDoesNotThrow(() -> {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setNamespaceAware(true);
            factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        });
    }

    @Test
    void feedListsOnlyPublicPostsAndIsCachedPublicly() {
        String body = get("/feed").statusCode(200)
                .contentType("application/rss+xml;charset=UTF-8")
                .header("Cache-Control", PUBLIC_CACHE)
                .header("ETag", notNullValue())
                .header("X-Robots-Tag", "noindex")
                .body(containsString("<rss version=\"2.0\""))
                .body(containsString("<atom:link href=\"" + BASE + "/feed\" rel=\"self\""))
                .body(containsString("<language>de-DE</language>"))
                .body(containsString("<item>"))
                .body(not(containsString("neuigkeiten-fuer-mitglieder")))
                .body(not(containsString("interne-planung")))
                .body(not(containsString("ein-entwurf")))
                .body(not(containsString("geplanter-beitrag")))
                .extract().asString();
        wellFormed(body);
    }

    @Test
    @TestSecurity(user = "team")
    void feedIsTheSameForSignedInUsers() {
        // "team" may read the members post and the restricted post of its group; the feed stays public.
        Response response = given().get("/feed");
        assertEquals(200, response.statusCode());
        assertEquals(documents.feed().body(), response.asString());
        // Like every page for signed-in users (SPEC §6.3), never stored by a shared cache.
        assertEquals("private, no-store", response.header("Cache-Control"));
    }

    @Test
    void feedAnswersAnyAcceptHeader() {
        given().accept("application/rss+xml").get("/feed").then().statusCode(200);
        given().accept("text/html").get("/sitemap.xml").then().statusCode(200);
    }

    @Test
    void unchangedFeedAnswersNotModified() {
        String tag = get("/feed").statusCode(200).extract().header("ETag");
        given().header("If-None-Match", tag).get("/feed").then().statusCode(304);
    }

    @Test
    void categoryFeed() {
        String body = get("/category/allgemeines/feed").statusCode(200)
                .contentType("application/rss+xml;charset=UTF-8")
                .body(containsString("<title>Allgemeines – Nexura</title>"))
                .body(containsString("<link>" + post("willkommen-bei-nexura") + "</link>"))
                .body(containsString("<guid isPermaLink=\"true\">" + post("willkommen-bei-nexura") + "</guid>"))
                .body(containsString("<dc:creator>"))
                .body(containsString("<category>Allgemeines</category>"))
                .body(containsString("<pubDate>"))
                .extract().asString();
        wellFormed(body);
        // Only members and restricted posts: an empty channel, not a 404.
        get("/category/neuigkeiten/feed").statusCode(200).body(not(containsString("<item>")));
        get("/category/unbekannt/feed").statusCode(404).header("Cache-Control", "private, no-store");
        // Tags have no feed.
        get("/tag/anleitung/feed").statusCode(404);
    }

    @Test
    void sitemapListsPublicContentAndArchives() {
        String body = get("/sitemap.xml").statusCode(200)
                .contentType("application/xml;charset=UTF-8")
                .header("Cache-Control", PUBLIC_CACHE)
                .body(containsString("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">"))
                .body(containsString("<loc>" + BASE + "/</loc>"))
                .body(containsString("<loc>" + post("willkommen-bei-nexura") + "</loc>"))
                .body(containsString("<loc>" + BASE + "/ueber-uns</loc>"))
                .body(containsString("<loc>" + BASE + "/ueber-uns/team</loc>"))
                .body(containsString("<loc>" + BASE + "/category/vereinsleben</loc>"))
                .body(containsString("<loc>" + BASE + "/tag/anleitung</loc>"))
                .body(containsString("<loc>" + BASE + "/author/anna-autorin</loc>"))
                .body(containsString("<lastmod>"))
                .body(not(containsString("/mitglieder")))
                .body(not(containsString("/vorstand")))
                .body(not(containsString("neuigkeiten-fuer-mitglieder")))
                .body(not(containsString("interne-planung")))
                .body(not(containsString("ein-entwurf")))
                .body(not(containsString("/category/neuigkeiten<")))
                .extract().asString();
        wellFormed(body);
    }

    @Test
    void robotsTxtKeepsCrawlersOutOfSystemPaths() {
        String body = get("/robots.txt").statusCode(200)
                .contentType("text/plain;charset=UTF-8")
                .header("Cache-Control", PUBLIC_CACHE)
                .extract().asString();
        assertTrue(body.startsWith("User-agent: *\n"));
        for (String path : new String[] {"/admin", "/api", "/search", "/preview", "/account", "/login"}) {
            assertTrue(body.contains("Disallow: " + path + "\n"), path);
        }
        assertFalse(body.contains("Disallow: /\n"));
        assertTrue(body.endsWith("Sitemap: " + BASE + "/sitemap.xml\n"));
        given().head("/robots.txt").then().statusCode(200).body(emptyString());
    }

    @Test
    void securityTxtFollowsRfc9116() {
        String body = get("/.well-known/security.txt").statusCode(200)
                .contentType("text/plain;charset=UTF-8")
                .header("Cache-Control", PUBLIC_CACHE)
                .extract().asString();
        assertTrue(body.startsWith("Contact: mailto:security@nexura.test\nContact: https://nexura.test/kontakt\n"));
        assertTrue(body.matches("(?s).*\nExpires: \\d{4}-\\d{2}-\\d{2}T00:00:00Z\n.*"), body);
        assertTrue(body.contains("Preferred-Languages: de, en\n"));
        assertTrue(body.endsWith("Canonical: " + BASE + "/.well-known/security.txt\n"));
    }

    @Test
    void documentsAreNotShadowedByContentRoutes() {
        // Reserved first segments never resolve to content, so these paths stay the documents' own.
        get("/sitemap.xml/").statusCode(301).header("Location", equalTo("/sitemap.xml"));
        get("/feed/x").statusCode(404);
    }
}
