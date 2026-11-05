package de.mwmrs.nexura.app.site;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentSearch;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.SearchHit;
import de.mwmrs.nexura.core.content.SearchIndex;
import de.mwmrs.nexura.core.content.SearchPage;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.response.ValidatableResponse;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Full-text search of the public site (SPEC §8.1, M5.2). Access per viewer: {@code AccessControlMatrixTest}. */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class SearchTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    EntityManager entityManager;

    @Inject
    ContentSearch contentSearch;

    @Inject
    SearchIndex searchIndex;

    private static ValidatableResponse get(String path) {
        return given().redirects().follow(false).get(path).then();
    }

    private long post(String slug, String title, String excerpt, String body, String legacy, Visibility visibility,
            OffsetDateTime publishedAt) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Content content = new Content();
            content.type = ContentType.POST;
            content.slug = slug;
            content.title = title;
            content.excerpt = excerpt;
            content.body = body == null ? null : JSON.readTree(body);
            content.bodyLegacyHtml = legacy;
            content.visibility = visibility;
            content.authorId = entityManager.createQuery("select u.id from AppUser u where u.username = 'admin'",
                    Long.class).getSingleResult();
            content.status = ContentStatus.PUBLISHED;
            content.publishedAt = publishedAt;
            entityManager.persist(content);
            return content.id;
        });
    }

    private long post(String slug, String title, String body) {
        return post(slug, title, null, body, null, Visibility.PUBLIC, OffsetDateTime.parse("2001-01-01T00:00:00Z"));
    }

    private static String paragraph(String text) throws Exception {
        return JSON.writeValueAsString(JSON.createObjectNode().put("type", "doc").set("content",
                JSON.createArrayNode().add(JSON.createObjectNode().put("type", "paragraph").set("content",
                        JSON.createArrayNode().add(JSON.createObjectNode().put("type", "text").put("text", text))))));
    }

    private List<String> titles(String query) {
        return contentSearch.search(Viewer.ANONYMOUS, query, 1, 50).hits().stream()
                .map(h -> h.content().title).toList();
    }

    private static String snippet(SearchHit hit) {
        return hit.snippet().stream().map(f -> f.match() ? "[" + f.text() + "]" : f.text())
                .collect(Collectors.joining());
    }

    @Test
    void findsTextExcerptCaptionButtonAndLegacyHtml() throws Exception {
        post("search-body", "Search Body", paragraph("Im Garten wächst ein Quokkabaum."));
        post("search-excerpt", "Search Excerpt", "Ein Auszug über Wombatwiesen.", null, null, Visibility.PUBLIC,
                OffsetDateTime.parse("2001-01-01T00:00:00Z"));
        post("search-caption", "Search Caption", """
                {"type":"doc","content":[
                  {"type":"image","attrs":{"mediaId":"00000000-0000-0000-0000-000000000000",
                    "alt":"","caption":"Ein Kiwivogel im Busch","align":"content"}},
                  {"type":"button","attrs":{"text":"Gürteltierkurs buchen","url":"https://example.test/fennek",
                    "variant":"primary"}}]}""");
        post("search-legacy", "Search Legacy", null, null, "<p>Futter &amp; <b>Kakaponest</b></p>",
                Visibility.PUBLIC, OffsetDateTime.parse("2001-01-01T00:00:00Z"));

        assertEquals(List.of("Search Body"), titles("quokkabaum"));
        assertEquals(List.of("Search Excerpt"), titles("wombatwiesen"));
        assertEquals(List.of("Search Caption"), titles("kiwivogel"));
        assertEquals(List.of("Search Caption"), titles("gürteltierkurs"));
        // Attributes such as URLs are not searchable.
        assertEquals(List.of(), titles("fennek"));
        assertEquals(List.of("Search Legacy"), titles("kakaponest"));

        SearchHit legacy = contentSearch.search(Viewer.ANONYMOUS, "kakaponest", 1, 5).hits().getFirst();
        assertEquals("Futter & [Kakaponest]", snippet(legacy));
        SearchHit body = contentSearch.search(Viewer.ANONYMOUS, "quokkabaum", 1, 5).hits().getFirst();
        assertEquals("Im Garten wächst ein [Quokkabaum].", snippet(body));
    }

    @Test
    void stemsInTheSiteLanguage() throws Exception {
        post("search-stem", "Search Stem", paragraph("Hier stehen viele Zitronenbäume."));
        assertEquals(List.of("Search Stem"), titles("Zitronenbaum"));
    }

    @Test
    void titleHitsComeBeforeTextHitsThenNewerFirst() throws Exception {
        post("search-rank-title", "Numbatratgeber", null, null, null, Visibility.PUBLIC,
                OffsetDateTime.parse("2001-01-01T00:00:00Z"));
        post("search-rank-body", "Search Rank Body", null, paragraph("Ein Text über den Numbatratgeber."), null,
                Visibility.PUBLIC, OffsetDateTime.parse("2005-01-01T00:00:00Z"));
        post("search-rank-body-old", "Search Rank Body Old", null, paragraph("Noch ein Numbatratgeber."), null,
                Visibility.PUBLIC, OffsetDateTime.parse("2003-01-01T00:00:00Z"));
        List<String> titles = titles("numbatratgeber");
        assertEquals("Numbatratgeber", titles.getFirst());
        assertEquals(List.of("Search Rank Body", "Search Rank Body Old"), titles.subList(1, 3));
    }

    @Test
    void savedChangesAreSearchableAtOnce() throws Exception {
        long id = post("search-update", "Search Update", paragraph("Vorher."));
        assertEquals(List.of(), titles("erdferkel"));
        QuarkusTransaction.requiringNew().run(() -> entityManager.find(Content.class, id).title = "Erdferkel");
        assertEquals(List.of("Erdferkel"), titles("erdferkel"));
        // Status changes keep the vector: the content is no longer live, so it is not found.
        QuarkusTransaction.requiringNew().run(() -> entityManager.find(Content.class, id).status = ContentStatus.DRAFT);
        assertEquals(List.of(), titles("erdferkel"));
    }

    @Test
    void pageShowsMarkedSnippetsEscapedAndNotIndexed() throws Exception {
        post("search-page", "Search Page", paragraph("<script>alert(1)</script> Ein Pangolinpfad <b>fett</b>."));
        get("/search?q=pangolinpfad").statusCode(200)
                .header("Cache-Control", "public, max-age=60, s-maxage=300")
                .header("X-Robots-Tag", "noindex")
                .body(containsString("nx-template-search"))
                .body(containsString("<meta name=\"robots\" content=\"noindex\">"))
                .body(containsString("value=\"pangolinpfad\""))
                .body(containsString("1 Treffer"))
                .body(containsString(">Search Page</a>"))
                .body(containsString("<mark>Pangolinpfad</mark>"))
                // ts_headline drops what its parser takes for tags; anything else would be escaped.
                .body(not(containsString("<script>alert")))
                .body(not(containsString("<b>fett")));
    }

    /** Legacy HTML keeps entities through ts_headline; decoded, they must still reach the page escaped. */
    @Test
    void decodedLegacyEntitiesAreEscaped() {
        post("search-legacy-script", "Search Legacy Script", null, null,
                "<p>&lt;script&gt;alert(1)&lt;/script&gt; Pangolinlegacy</p>", Visibility.PUBLIC,
                OffsetDateTime.parse("2001-01-01T00:00:00Z"));
        SearchHit hit = contentSearch.search(Viewer.ANONYMOUS, "pangolinlegacy", 1, 5).hits().getFirst();
        assertTrue(snippet(hit).contains("<script>alert(1)</script>"), snippet(hit));
        get("/search?q=pangolinlegacy").statusCode(200)
                .body(containsString("&lt;script&gt;alert(1)&lt;/script&gt;"))
                .body(not(containsString("<script>alert")));
    }

    @Test
    void emptyStopWordAndOverlongQueriesAnswerWithoutHits() {
        get("/search").statusCode(200)
                .body(containsString("Was suchen Sie?"))
                .body(not(containsString("Treffer")));
        get("/search?q=der+die+das").statusCode(200).body(containsString("Keine Treffer"));
        get("/search?q=" + "a".repeat(1000)).statusCode(200).body(containsString("Keine Treffer"));
        get("/search?q=%22unbalanced+-or+OR").statusCode(200);
        assertEquals(ContentSearch.MAX_QUERY_LENGTH, ContentSearch.normalize(" " + "b".repeat(300)).length());
    }

    @Test
    void membersContentIsFoundOnlyBySignedInViewers() throws Exception {
        post("search-members", "Okapihaus", null, null, null, Visibility.MEMBERS,
                OffsetDateTime.parse("2001-01-01T00:00:00Z"));
        post("search-restricted", "Okapistall", null, null, null, Visibility.RESTRICTED,
                OffsetDateTime.parse("2001-01-01T00:00:00Z"));
        get("/search?q=okapihaus").statusCode(200)
                .body(containsString("Keine Treffer"))
                .body(not(containsString(">Okapihaus</a>")));
        get("/search?q=okapistall").statusCode(200).body(not(containsString(">Okapistall</a>")));
    }

    @Test
    @TestSecurity(user = "mitglied")
    void signedInMemberFindsMembersContentWithoutPublicCaching() throws Exception {
        post("search-members-signed-in", "Okapigehege", null, null, null, Visibility.MEMBERS,
                OffsetDateTime.parse("2001-01-01T00:00:00Z"));
        post("search-restricted-signed-in", "Okapiweide", null, null, null, Visibility.RESTRICTED,
                OffsetDateTime.parse("2001-01-01T00:00:00Z"));
        get("/search?q=okapigehege").statusCode(200)
                .header("Cache-Control", "private, no-store")
                .body(containsString(">Okapigehege</a>"));
        get("/search?q=okapiweide").statusCode(200).body(not(containsString(">Okapiweide</a>")));
    }

    @Test
    void resultsArePaginated() throws Exception {
        // Seed setting: five posts per page.
        for (int i = 0; i < 7; i++) {
            post("search-tapir-" + i, "Tapirfest " + i, null);
        }
        get("/search?q=tapirfest").statusCode(200)
                .body(containsString("Seite 1 von 2"))
                .body(containsString("href=\"/search?q=tapirfest&amp;page=2\""));
        get("/search?q=tapirfest&page=2").statusCode(200)
                .body(containsString("Seite 2 von 2"))
                .body(containsString("href=\"/search?q=tapirfest\" rel=\"prev\""));
        get("/search?q=tapirfest&page=3").statusCode(404);
        get("/search?q=tapirfest&page=0").statusCode(404);
        get("/search?q=tapirfest&page=abc").statusCode(404);
        SearchPage second = contentSearch.search(Viewer.ANONYMOUS, "tapirfest", 2, 5);
        assertEquals(7, second.total());
        assertEquals(2, second.hits().size());
    }

    @Test
    void indexFollowsTheSiteLanguage() throws Exception {
        post("search-language", "Search Language", paragraph("Viele Beutelratten."));
        assertEquals(List.of("Search Language"), titles("beutelratte"));
        try {
            searchIndex.sync(Locale.forLanguageTag("xx"));
            assertEquals("simple", config());
            assertEquals(List.of(), titles("beutelratte"));
            assertEquals(List.of("Search Language"), titles("beutelratten"));
        } finally {
            searchIndex.sync(Locale.GERMANY);
        }
        assertEquals("german", config());
        assertEquals(List.of("Search Language"), titles("beutelratte"));
    }

    @Test
    void searchUsesTheIndex() {
        String plan = QuarkusTransaction.requiringNew().call(() -> {
            entityManager.createNativeQuery("SET LOCAL enable_seqscan = off").executeUpdate();
            @SuppressWarnings("unchecked")
            List<String> lines = entityManager.createNativeQuery(
                    "EXPLAIN SELECT content_id FROM content_search WHERE vector @@ search_query('tapir')")
                    .getResultList();
            return String.join("\n", lines);
        });
        assertTrue(plan.contains("content_search_vector_idx"), plan);
    }

    private String config() {
        return QuarkusTransaction.requiringNew().call(() ->
                (String) entityManager.createNativeQuery("SELECT config FROM search_config").getSingleResult());
    }
}
