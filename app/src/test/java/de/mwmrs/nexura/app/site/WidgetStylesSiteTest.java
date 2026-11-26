package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Themes;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Widget display styles a theme declares itself, the link to more and posts shown only once
 * (SPEC §10.6), with the default partials: the test theme {@code widget-styles} overrides none.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class WidgetStylesSiteTest {

    private static final Pattern LINK = Pattern.compile("class=\"nx-post-title\"><a href=\"([^\"]+)\"");

    @Inject
    Themes themes;

    @BeforeEach
    void activate() {
        themes.activate("widget-styles");
    }

    @AfterEach
    void restore() {
        themes.reset();
    }

    @Test
    void defaultPartialsHandleThemeStylesMoreLinksAndUniquePosts() {
        String html = given().get("/").then().statusCode(200).extract().asString();

        // A style the default partial does not know is shown as a list: no excerpts.
        String ticker = between(html, "nx-style-ticker", "</section>");
        assertFalse(ticker.contains("nx-post-excerpt"), ticker);
        List<String> tickerPosts = LINK.matcher(ticker).results().map(m -> m.group(1)).toList();
        assertEquals(3, tickerPosts.size(), ticker);

        // The lead post (unique) does not come up again in the unique list below it.
        String lead = between(html, "nx-widget-featured-post", "</section>");
        assertFalse(tickerPosts.stream().anyMatch(url -> lead.contains("href=\"" + url + "\"")), lead);

        // The category list links its heading and a "more" line to the archive.
        String club = between(html, "id=\"nx-widget-front-page-3\"", "</section>");
        assertTrue(club.contains("<a href=\"/category/vereinsleben\">Vereinsleben</a></h2>"), club);
        assertTrue(club.contains("<p class=\"nx-widget-more\"><a href=\"/category/vereinsleben\">"), club);
        assertFalse(between(html, "nx-style-ticker", "</section>").contains("nx-widget-more"));
    }

    private static String between(String html, String start, String end) {
        int from = html.indexOf(start);
        assertTrue(from >= 0, "missing " + start + " in " + html);
        int to = html.indexOf(end, from);
        assertTrue(to >= 0, "missing " + end);
        return html.substring(from, to);
    }
}
