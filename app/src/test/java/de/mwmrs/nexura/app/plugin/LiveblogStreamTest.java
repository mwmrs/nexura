package de.mwmrs.nexura.app.plugin;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.auth.SessionCookies;
import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.app.testing.Plugins;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The live stream of the plugin {@code liveblog} (SPEC §12): only for signed-in readers who may
 * read the post, replay after {@code ?after=} and {@code Last-Event-ID}, entries as upserts,
 * deletions, closing and the limit per user.
 */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
class LiveblogStreamTest {

    private static final String API = "/api/v1/plugins/liveblog/blogs";
    private static final String STREAMS = "/api/v1/plugins/liveblog/streams";
    private static final AtomicInteger NAMES = new AtomicInteger();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @Inject
    Plugins plugins;

    private long authorId;
    private Browser author;
    private Browser reader;
    private final List<Stream<String>> open = new ArrayList<>();

    @BeforeEach
    void setUp() {
        plugins.enabled("liveblog", true);
        String name = name("author");
        authorId = accounts.create(name, Role.AUTHOR, true);
        author = accounts.signedIn(name, authorId);
        String readerName = name("member");
        reader = accounts.signedIn(readerName, accounts.create(readerName, Role.MEMBER, true));
    }

    @AfterEach
    void tearDown() {
        open.forEach(Stream::close);
        plugins.reset("liveblog");
        plugins.enabled("liveblog", false);
    }

    @Test
    void guestsHaveNoStreamAndSignedInReadersGetItsAddress() {
        long post = liveblog(Visibility.PUBLIC);
        create(post, "Erster");
        assertEquals(401, given().get(STREAMS + "/" + post).then().extract().statusCode());
        String html = reader.get(url(post)).body().asString();
        assertTrue(html.contains("data-liveblog-stream=\"" + STREAMS + "/" + post + "\" data-liveblog-after=\"1\""),
                html);
    }

    @Test
    void newEntriesArriveAndReconnectingReplaysEditsAndDeletions() throws Exception {
        long post = liveblog(Visibility.PUBLIC);
        long first = create(post, "Erster");
        Events events = connect(reader, post, 1, null);
        assertEquals(200, events.status);
        assertTrue(events.contentType.startsWith("text/event-stream"), events.contentType);

        long second = create(post, "Zweiter mit https://example.org");
        Event entry = events.next("entry");
        assertEquals("2", entry.id);
        assertTrue(entry.data.contains("\"id\":" + second), entry.data);
        assertTrue(entry.data.contains("\"anchor\":\"eintrag-" + second + "\""), entry.data);
        assertTrue(entry.data.contains("\"html\":\"<li id=\\\"eintrag-" + second + "\\\""), entry.data);
        assertTrue(entry.data.contains("<a href=\\\"https://example.org\\\" rel=\\\"noopener\\\">example.org</a>"),
                entry.data);
        Event highlights = events.next("highlights");
        assertNull(highlights.id);
        assertTrue(highlights.data.contains("nx-liveblog-highlights") && highlights.data.contains(" hidden>"),
                "no highlighted entry yet: " + highlights.data);
        events.close();

        assertEquals(200, author.api("PUT", API + "/" + post + "/entries/" + first, Map.of("body", "Erster, korrigiert"),
                null).statusCode());
        assertEquals(204, author.api("DELETE", API + "/" + post + "/entries/" + second, null, null).statusCode());

        Events resumed = connect(reader, post, 1, "2");
        Event edited = resumed.next("entry");
        assertEquals("3", edited.id);
        assertTrue(edited.data.contains("Erster, korrigiert") && edited.data.contains("bearbeitet"), edited.data);
        Event deleted = resumed.next("delete");
        assertEquals("4", deleted.id);
        assertTrue(deleted.data.contains("\"id\":" + second), deleted.data);
        resumed.next("highlights");
    }

    @Test
    void highlightedEntriesUpdateTheBoxLive() throws Exception {
        long post = liveblog(Visibility.PUBLIC);
        Events events = connect(reader, post, 0, null);
        assertEquals(200, events.status);
        ExtractableResponse<Response> created = author.api("POST", API + "/" + post + "/entries",
                Map.of("body", "Text", "title", "Ergebnis <da>", "label", "Wichtig"), null);
        assertEquals(201, created.statusCode(), created.asString());
        Event entry = events.next("entry");
        assertTrue(entry.data.contains("nx-liveblog-label is-highlighted\\\">Wichtig</span>"), entry.data);
        Event highlights = events.next("highlights");
        assertTrue(highlights.data.contains(">Ergebnis &lt;da&gt;</a>") && !highlights.data.contains(" hidden>"),
                highlights.data);
    }

    @Test
    void theStreamChecksReadAccessAndTheFormat() throws Exception {
        long restricted = liveblog(Visibility.RESTRICTED);
        assertEquals(404, connect(reader, restricted, 0, null).status);
        long plain = fixtures.content(ContentType.POST, name("plain"), Visibility.PUBLIC, authorId, null, false, null);
        assertEquals(404, connect(reader, plain, 0, null).status);
        assertEquals(404, connect(reader, 999_999_999L, 0, null).status);
    }

    @Test
    void closingSendsClosedAndEndsTheStream() throws Exception {
        long post = liveblog(Visibility.PUBLIC);
        create(post, "Vorher");
        Events events = connect(reader, post, 1, null);
        assertEquals(200, author.api("PUT", API + "/" + post + "/closed", Map.of("closed", true), null).statusCode());
        Event closed = events.next("closed");
        assertEquals("2", closed.id);
        assertTrue(events.ended(), "the server ends the stream");

        Events late = connect(reader, post, 2, null);
        assertNotNull(late.next("closed"));
        assertTrue(late.ended());
        String html = reader.get(url(post)).body().asString();
        assertTrue(!html.contains("data-liveblog-stream"), "no stream for a closed liveblog");
    }

    @Test
    void aUserHasAtMostTheConfiguredNumberOfStreams() throws Exception {
        plugins.settings("liveblog", "{\"maxStreamsPerUser\": 1}");
        long post = liveblog(Visibility.PUBLIC);
        assertEquals(200, connect(reader, post, 0, null).status);
        assertEquals(429, connect(reader, post, 0, null).status);
        assertEquals(200, connect(author, post, 0, null).status, "other users are not affected");
    }

    @Test
    void aReloadDoesNotCountTheStreamTheBrowserLeft() throws Exception {
        plugins.settings("liveblog", "{\"maxStreamsPerUser\": 1}");
        long post = liveblog(Visibility.PUBLIC);
        for (int i = 0; i < 3; i++) {
            Events events = connect(reader, post, 0, null);
            assertEquals(200, events.status, "load " + (i + 1));
            events.close();
        }
    }

    private Events connect(Browser browser, long post, long after, String lastEventId)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + RestAssured.port + STREAMS + "/" + post + "?after=" + after))
                .header("Accept", "text/event-stream")
                .header("Cookie", SessionCookies.SESSION + "=" + browser.cookie(SessionCookies.SESSION))
                .header("X-Forwarded-For", browser.ip())
                .timeout(Duration.ofSeconds(10));
        if (lastEventId != null) {
            request.header("Last-Event-ID", lastEventId);
        }
        HttpResponse<Stream<String>> response = HTTP.send(request.GET().build(), HttpResponse.BodyHandlers.ofLines());
        open.add(response.body());
        return new Events(response);
    }

    private long liveblog(Visibility visibility) {
        long post = fixtures.content(ContentType.POST, name("live"), visibility, authorId, null, false, null);
        fixtures.sql("UPDATE content SET format = 'liveblog' WHERE id = ?1", post);
        return post;
    }

    private long create(long post, String body) {
        ExtractableResponse<Response> created = author.api("POST", API + "/" + post + "/entries", Map.of("body", body),
                null);
        assertEquals(201, created.statusCode(), created.asString());
        return created.jsonPath().getLong("id");
    }

    private String url(long post) {
        return author.get(API + "/" + post).jsonPath().getString("url");
    }

    private static String name(String prefix) {
        return prefix + "ls" + NAMES.incrementAndGet();
    }

    record Event(String name, String id, String data) {
    }

    /** The events of one stream, read in the background; heartbeat comments are skipped. */
    private static final class Events {

        private static final Event END = new Event("", "", "");

        final int status;
        final String contentType;
        private final Stream<String> lines;
        private final BlockingQueue<Event> queue = new LinkedBlockingQueue<>();

        Events(HttpResponse<Stream<String>> response) {
            status = response.statusCode();
            contentType = response.headers().firstValue("Content-Type").orElse("");
            lines = response.body();
            if (status != 200) {
                lines.close();
                return;
            }
            Thread.ofVirtual().start(() -> {
                String name = "message";
                String id = null;
                StringBuilder data = new StringBuilder();
                try {
                    for (String line : (Iterable<String>) lines::iterator) {
                        if (line.isEmpty()) {
                            if (!data.isEmpty()) {
                                queue.add(new Event(name, id, data.toString()));
                            }
                            name = "message";
                            id = null;
                            data.setLength(0);
                        } else if (line.startsWith("event:")) {
                            name = line.substring(6).strip();
                        } else if (line.startsWith("id:")) {
                            id = line.substring(3).strip();
                        } else if (line.startsWith("data:")) {
                            data.append(line.substring(5).strip());
                        }
                    }
                } catch (RuntimeException e) {
                    // closed by the test
                }
                queue.add(END);
            });
        }

        /** The next event, which must have this name. */
        Event next(String expected) throws InterruptedException {
            Event event = queue.poll(10, TimeUnit.SECONDS);
            assertNotNull(event, "no event " + expected);
            assertEquals(expected, event.name(), String.valueOf(event));
            return event;
        }

        /** Whether the server ends the stream within a few seconds, without further events. */
        boolean ended() throws InterruptedException {
            Event event = queue.poll(10, TimeUnit.SECONDS);
            assertNull(event == END ? null : event, "unexpected event");
            return event == END;
        }

        void close() {
            lines.close();
        }
    }
}
