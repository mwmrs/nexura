package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.app.testing.Themes;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.regex.Matcher;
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

    @Inject
    Fixtures fixtures;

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

    /** A cloud of the tags used in the last 90 days, weighted with a half-life of 10 days. */
    @Test
    void tagCloudPrefersFrequentRecentTagsAndDropsOldOnes() {
        long author = fixtures.user("cloud-author", Role.AUTHOR);
        OffsetDateTime fortyDaysAgo = OffsetDateTime.now().minusDays(40);
        long older = fixtures.term(Taxonomy.TAG, "wolke-aelter");
        for (int i = 0; i < 3; i++) {
            fixtures.content(ContentType.POST, "wolke-aelter-" + i, Visibility.PUBLIC, author, null, false, older,
                    ContentStatus.PUBLISHED, fortyDaysAgo);
        }
        long outside = fixtures.term(Taxonomy.TAG, "wolke-ausserhalb");
        fixtures.content(ContentType.POST, "wolke-ausserhalb", Visibility.PUBLIC, author, null, false, outside,
                ContentStatus.PUBLISHED, OffsetDateTime.now().minusDays(200));
        long hidden = fixtures.term(Taxonomy.TAG, "wolke-mitglieder");
        fixtures.content(ContentType.POST, "wolke-mitglieder", Visibility.MEMBERS, author, null, false, hidden,
                ContentStatus.PUBLISHED, fortyDaysAgo);

        String cloud = between(given().get("/").then().statusCode(200).extract().asString(),
                "nx-widget-tags", "</section>");
        assertTrue(cloud.contains("<ul class=\"nx-term-list nx-style-cloud\">"), cloud);
        // Seed: Anleitung has two posts from the last two days, Termine one from three days ago. Three
        // posts from 40 days ago weigh less than either.
        int howto = cloud.indexOf(">Anleitung<");
        int dates = cloud.indexOf(">Termine<");
        int aged = cloud.indexOf(">wolke-aelter<");
        assertTrue(howto >= 0 && howto < dates && dates < aged, cloud);
        // Other test classes add tags too, so compare sizes instead of expecting particular levels.
        assertTrue(level(cloud, "anleitung") > level(cloud, "wolke-aelter"), cloud);
        assertTrue(cloud.contains("/tag/wolke-aelter\">wolke-aelter</a> <span class=\"nx-term-count\">(3)</span>"),
                cloud);
        // Outside the window, and content guests may not read, never count.
        assertFalse(cloud.contains("wolke-ausserhalb"), cloud);
        assertFalse(cloud.contains("wolke-mitglieder"), cloud);
    }

    private static int level(String cloud, String slug) {
        Matcher m = Pattern.compile("nx-term-level-(\\d)\"><a href=\"/tag/" + slug + "\"").matcher(cloud);
        assertTrue(m.find(), slug + " in " + cloud);
        return Integer.parseInt(m.group(1));
    }

    private static String between(String html, String start, String end) {
        int from = html.indexOf(start);
        assertTrue(from >= 0, "missing " + start + " in " + html);
        int to = html.indexOf(end, from);
        assertTrue(to >= 0, "missing " + end);
        return html.substring(from, to);
    }
}
