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
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Which posts the post widgets show: by format and age, and chosen through theme settings
 * ({@code settingsFrom}, SPEC §10.6). The test theme {@code widget-sources} has a lead post, a list
 * of more posts, breaking news of the last 12 hours and opinion pieces.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class WidgetSourcesSiteTest {

    private static final Pattern LINK = Pattern.compile("<a href=\"[^\"]*/([^/\"]+)\"");

    @Inject
    Themes themes;

    @Inject
    Fixtures fixtures;

    /** Other tests and runs share the database, so slugs carry a suffix of their own. */
    private final String run = UUID.randomUUID().toString().substring(0, 8);
    private long author;
    private long topic;

    @BeforeEach
    void content() {
        author = fixtures.user("sources-" + run, Role.AUTHOR);
        topic = fixtures.term(Taxonomy.TAG, "thema-" + run);
    }

    @AfterEach
    void restore() {
        themes.reset();
        // The posts are newer than the seed's, which other tests expect at the top.
        fixtures.sql("DELETE FROM content WHERE author_id = ?1", author);
    }

    @Test
    void widgetsFilterByFormatAndAge() {
        OffsetDateTime now = OffsetDateTime.now();
        post("eil-neu", Visibility.PUBLIC, "breaking", now.minusHours(11));
        post("eil-alt", Visibility.PUBLIC, "breaking", now.minusHours(13));
        post("eil-intern", Visibility.MEMBERS, "breaking", now.minusHours(1));
        post("kommentar", Visibility.PUBLIC, "commentary", now.minusHours(2));
        post("analyse", Visibility.PUBLIC, "analysis", now.minusHours(30));
        post("ohne", Visibility.PUBLIC, null, now.minusHours(3));
        themes.activate("widget-sources");

        List<String> breaking = widget(3);
        assertTrue(breaking.contains(slug("eil-neu")), breaking.toString());
        assertFalse(breaking.contains(slug("eil-alt")), breaking.toString());
        assertFalse(breaking.contains(slug("eil-intern")), breaking.toString());
        assertFalse(breaking.contains(slug("ohne")), breaking.toString());

        List<String> opinion = widget(4);
        assertTrue(opinion.containsAll(List.of(slug("kommentar"), slug("analyse"))), opinion.toString());
        assertFalse(opinion.contains(slug("eil-neu")), opinion.toString());
        assertFalse(opinion.contains(slug("ohne")), opinion.toString());
    }

    @Test
    void themeSettingsChooseTheLeadPostAndItsTopic() {
        OffsetDateTime now = OffsetDateTime.now();
        post("thema-a", Visibility.PUBLIC, null, now.minusDays(20), topic);
        post("thema-b", Visibility.PUBLIC, null, now.minusDays(21), topic);
        post("gewaehlt", Visibility.PUBLIC, null, now.minusDays(22), topic);
        post("neuester", Visibility.PUBLIC, null, now.minusSeconds(1));

        // Blank settings: the newest post leads.
        themes.activate("widget-sources", settings("", " "));
        assertEquals(slug("neuester"), widget(1).getFirst());

        // A topic: its newest post leads, the others follow.
        themes.activate("widget-sources", settings("", "thema-" + run));
        assertEquals(slug("thema-a"), widget(1).getFirst());
        assertEquals(List.of(slug("thema-b"), slug("gewaehlt")), widget(2));

        // A chosen post leads, and the list does not repeat it.
        themes.activate("widget-sources", settings(slug("gewaehlt"), "thema-" + run));
        assertEquals(slug("gewaehlt"), widget(1).getFirst());
        assertEquals(List.of(slug("thema-a"), slug("thema-b")), widget(2));
    }

    @Test
    void mistypedSettingsFallBackToThePreset() {
        post("neuester", Visibility.PUBLIC, null, OffsetDateTime.now().minusSeconds(1));
        themes.activate("widget-sources", settings("gibt-es-nicht", "gibt-es-nicht"));
        assertEquals(slug("neuester"), widget(1).getFirst());
        assertEquals(4, widget(2).size());
    }

    /** Choosing a post does not publish it: guests get the newest one they may read. */
    @Test
    void chosenPostsStayProtected() {
        OffsetDateTime now = OffsetDateTime.now();
        post("intern", Visibility.MEMBERS, null, now.minusSeconds(1), topic);
        post("neuester", Visibility.PUBLIC, null, now.minusSeconds(1));
        themes.activate("widget-sources", settings(slug("intern"), "thema-" + run));
        assertEquals(slug("neuester"), widget(1).getFirst());
        assertFalse(given().get("/").then().statusCode(200).extract().asString().contains(slug("intern")));
    }

    private String slug(String name) {
        return name + "-" + run;
    }

    private void post(String name, Visibility visibility, String format, OffsetDateTime publishedAt, long... term) {
        long id = fixtures.content(ContentType.POST, slug(name), visibility, author, null, false,
                term.length == 0 ? null : term[0], ContentStatus.PUBLISHED, publishedAt);
        if (format != null) {
            fixtures.sql("UPDATE content SET format = ?1 WHERE id = ?2", format, id);
        }
    }

    private static String settings(String post, String topic) {
        return "{\"leadPost\": \"" + post + "\", \"leadTopic\": \"" + topic + "\"}";
    }

    /** The slugs of the posts in the n-th widget, in order. */
    private static List<String> widget(int number) {
        String html = given().get("/").then().statusCode(200).extract().asString();
        int from = html.indexOf("id=\"nx-widget-front-page-" + number + "\"");
        assertTrue(from >= 0, "missing widget " + number + " in " + html);
        return LINK.matcher(html.substring(from, html.indexOf("</section>", from))).results()
                .map(m -> m.group(1)).filter(slug -> !slug.isBlank()).distinct().toList();
    }
}
