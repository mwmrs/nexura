package de.mwmrs.nexura.app.api;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.admin.MediaUploads;
import de.mwmrs.nexura.core.media.Fixtures;
import de.mwmrs.nexura.core.media.MediaFormat;
import de.mwmrs.nexura.core.media.MediaStorage;
import de.mwmrs.nexura.core.testing.GarageTestResource;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** {@code /api/v1/media/uploads}: large audio and video files in parts (SPEC §11). */
@QuarkusTest
@WithTestResource(PostgresTestResource.class)
@WithTestResource(GarageTestResource.class)
class MediaUploadApiTest {

    private static final String UPLOADS = "/api/v1/media/uploads";
    private static final int PART = MediaUploads.PART_SIZE;

    @Inject
    Accounts accounts;

    @Inject
    EntityManager entityManager;

    @Inject
    MediaStorage storage;

    @Inject
    MediaUploads uploads;

    @Inject
    S3Client s3;

    private static int users;
    private long userId;
    private Browser author;

    @BeforeEach
    void signIn() {
        author = user(Role.AUTHOR);
        userId = accountId(author);
    }

    @Test
    void storageJoinsPartsAndAborts() {
        byte[] data = Fixtures.uniqueMp3(PART + 1000);
        String key = "media/" + UUID.randomUUID() + "/original.mp3";
        String upload = storage.startMultipart(key, MediaFormat.MP3);
        String second = storage.putPart(key, upload, 2, part(data, 2)).orElseThrow();
        String first = storage.putPart(key, upload, 1, part(data, 1)).orElseThrow();
        assertFalse(storage.exists(key));
        assertTrue(storage.completeMultipart(key, upload, Map.of(1, first, 2, second)));
        assertFalse(storage.completeMultipart(key, upload, Map.of(1, first, 2, second)));
        assertTrue(storage.putPart(key, upload, 1, part(data, 1)).isEmpty());
        assertArrayEquals(Arrays.copyOfRange(data, PART - 10, PART + 10),
                storage.getRange(key, PART - 10, PART + 9).orElseThrow());

        String other = "media/" + UUID.randomUUID() + "/original.mp3";
        String aborted = storage.startMultipart(other, MediaFormat.MP3);
        storage.putPart(other, aborted, 1, part(data, 1));
        storage.abortMultipart(other, aborted);
        storage.abortMultipart(other, aborted);
        assertFalse(storage.exists(other));
        assertFalse(storage.completeMultipart(other, aborted, Map.of(1, first)));
    }

    @Test
    void partsBecomeAProtectedMedium() {
        byte[] data = Fixtures.uniqueMp3(PART + 5000);
        ExtractableResponse<Response> started = start(author, "..\\Ordner/Folge\u0007.txt", data.length);
        assertEquals(201, started.statusCode(), started.asString());
        assertEquals(PART, started.jsonPath().getInt("partSize"));
        String id = started.jsonPath().getString("id");
        assertEquals(409, put(author, id, 2, part(data, 2)).statusCode()); // the first part decides the type
        assertEquals(204, put(author, id, 1, part(data, 1)).statusCode());
        assertEquals(204, put(author, id, 1, part(data, 1)).statusCode()); // repeated
        assertEquals(422, complete(author, id).statusCode());
        assertEquals(204, put(author, id, 2, part(data, 2)).statusCode());
        assertEquals(404, author.get("/api/v1/media/" + id).statusCode());

        ExtractableResponse<Response> done = complete(author, id);
        assertEquals(201, done.statusCode(), done.asString());
        assertTrue(done.header("Location").endsWith("/api/v1/media/" + id));
        assertEquals("audio/mpeg", done.jsonPath().getString("mimeType"));
        assertEquals("Folge.txt", done.jsonPath().getString("filename"));
        assertEquals(data.length, done.jsonPath().getLong("sizeBytes"));
        assertEquals("protected", done.jsonPath().getString("visibility"));
        assertEquals("media/" + id + "/original.mp3", sql("SELECT storage_key FROM media WHERE public_id = ?1", id));
        assertEquals(de.mwmrs.nexura.core.media.MediaIngest.sha256(data),
                sql("SELECT sha256 FROM media WHERE public_id = ?1", id));

        String url = done.jsonPath().getString("url");
        ExtractableResponse<Response> range = author.request("GET", url, "Range",
                "bytes=" + (PART - 5) + "-" + (PART + 4));
        assertEquals(206, range.statusCode());
        assertArrayEquals(Arrays.copyOfRange(data, PART - 5, PART + 5), range.asByteArray());
        assertEquals(404, new Browser().get(url).statusCode());

        // The answer got lost: the same medium again. Nothing else works on a finished upload.
        ExtractableResponse<Response> again = complete(author, id);
        assertEquals(200, again.statusCode());
        assertEquals(id, again.jsonPath().getString("id"));
        assertEquals(409, put(author, id, 1, part(data, 1)).statusCode());
        assertEquals(404, abort(author, id).statusCode());

        // Expiry removes only the bookkeeping.
        age(id, "25 hours");
        uploads.purge();
        assertFalse(exists(id));
        assertEquals(200, author.get("/api/v1/media/" + id).statusCode());
        assertTrue(storage.exists("media/" + id + "/original.mp3"));
    }

    @Test
    void onlyAudioAndVideoSignaturesAreAccepted() throws Exception {
        Map<String, byte[]> files = Map.of(
                "png", Fixtures.read("alpha.png"),
                "mov", Fixtures.mp4("qt  "),
                "svg", "<svg onload=\"alert(1)\"/>".getBytes(StandardCharsets.UTF_8));
        for (var file : files.entrySet()) {
            String id = started(author, file.getValue().length);
            ExtractableResponse<Response> rejected = put(author, id, 1, file.getValue());
            assertEquals(422, rejected.statusCode(), file.getKey());
            assertEquals("file", rejected.jsonPath().getString("errors[0].field"));
            assertEquals("must be an MP3, M4A, MP4 or WebM file", rejected.jsonPath().getString("errors[0].message"));
            assertFalse(exists(id));
        }
        // A second first part of another type ends the upload.
        byte[] mp4 = Fixtures.mp4("mp42");
        String id = started(author, mp4.length);
        assertEquals(204, put(author, id, 1, mp4).statusCode());
        byte[] m4a = Arrays.copyOf(Fixtures.mp4("M4A "), mp4.length);
        assertEquals(422, put(author, id, 1, m4a).statusCode());
        assertFalse(exists(id));
        assertEquals(files.size() + 1, accounts.events(userId, "media_rejected"));
    }

    @Test
    void sizesAndNumbersAreEnforced() {
        byte[] data = Fixtures.uniqueMp3(PART + 5000);
        String id = started(author, data.length);
        assertEquals(422, put(author, id, 0, part(data, 1)).statusCode());
        assertEquals(422, put(author, id, 3, part(data, 1)).statusCode());
        assertEquals(422, put(author, id, 1, Arrays.copyOf(data, PART - 1)).statusCode());
        assertEquals(422, put(author, id, 1, Arrays.copyOf(data, PART + 1)).statusCode());
        assertEquals(422, put(author, id, 1, new byte[0]).statusCode());
        assertEquals(204, put(author, id, 1, part(data, 1)).statusCode());
        assertEquals(422, put(author, id, 2, Arrays.copyOf(part(data, 2), 5001)).statusCode());
        assertEquals(422, complete(author, id).statusCode());

        ExtractableResponse<Response> tooLarge = start(author, "a.mp4", 1024L * 1024 * 1024 + 1);
        assertEquals(422, tooLarge.statusCode());
        assertEquals("must not be larger than 1024 MB", tooLarge.jsonPath().getString("errors[0].message"));
        assertEquals(422, start(author, "a.mp4", 0).statusCode());
        assertEquals(1, accounts.events(userId, "media_rejected"));
    }

    @Test
    void othersGuestsAndRequestsWithoutTokenAreRefused() {
        byte[] data = Fixtures.uniqueMp3(5000);
        String id = started(author, data.length);
        Browser admin = user(Role.ADMIN);
        for (Browser other : new Browser[] {admin, user(Role.AUTHOR)}) {
            assertEquals(404, put(other, id, 1, data).statusCode());
            assertEquals(404, complete(other, id).statusCode());
            assertEquals(404, abort(other, id).statusCode());
        }
        for (Role role : new Role[] {Role.CONTRIBUTOR, Role.MEMBER}) {
            Browser browser = user(role);
            assertEquals(403, start(browser, "a.mp3", 10).statusCode());
            assertEquals(403, put(browser, id, 1, data).statusCode());
        }
        assertEquals(403, author.put(false, UPLOADS + "/" + id + "/parts/1", data).statusCode());
        assertEquals(404, put(author, UUID.randomUUID().toString(), 1, data).statusCode());
        assertEquals(204, put(author, id, 1, data).statusCode());
        assertEquals(201, complete(author, id).statusCode());
    }

    @Test
    void aDuplicateAnswersWithTheMediumAndLeavesNoObject() {
        byte[] data = Fixtures.uniqueMp3(5000);
        String first = started(author, data.length);
        put(author, first, 1, data);
        assertEquals(201, complete(author, first).statusCode());
        String second = started(author, data.length);
        put(author, second, 1, data);
        ExtractableResponse<Response> duplicate = complete(author, second);
        assertEquals(200, duplicate.statusCode());
        assertEquals(first, duplicate.jsonPath().getString("id"));
        assertFalse(storage.exists("media/" + second + "/original.mp3"));
        assertEquals(first, complete(author, second).jsonPath().getString("id"));
        age(second, "25 hours");
        uploads.purge();
        assertTrue(storage.exists("media/" + first + "/original.mp3"));
        // Someone who cannot see it gets a medium of their own.
        Browser other = user(Role.AUTHOR);
        String third = started(other, data.length);
        put(other, third, 1, data);
        assertEquals(third, complete(other, third).jsonPath().getString("id"));
    }

    @Test
    void completingContinuesAfterACrash() {
        byte[] data = Fixtures.uniqueMp3(5000);
        String id = started(author, data.length);
        put(author, id, 1, data);
        // As if the app had died after joining the parts: the claim is left behind.
        String key = "media/" + id + "/original.mp3";
        storage.completeMultipart(key, (String) sql("SELECT s3_upload_id FROM media_upload WHERE id = ?1", id),
                Map.of(1, (String) sql("SELECT etag FROM media_upload_part WHERE upload_id = ?1", id)));
        update("UPDATE media_upload SET claim = gen_random_uuid(), claimed_at = now() WHERE id = ?1", id);
        ExtractableResponse<Response> busy = complete(author, id);
        assertEquals(503, busy.statusCode());
        assertEquals("10", busy.header("Retry-After"));
        assertEquals(503, abort(author, id).statusCode());
        assertEquals(409, put(author, id, 1, data).statusCode());
        update("UPDATE media_upload SET claimed_at = now() - interval '2 hours' WHERE id = ?1", id);
        assertEquals(201, complete(author, id).statusCode());
    }

    @Test
    void theJoinedFileIsCheckedAgain() {
        byte[] data = Fixtures.uniqueMp3(5000);
        String id = started(author, data.length);
        put(author, id, 1, data);
        String key = "media/" + id + "/original.mp3";
        storage.abortMultipart(key, (String) sql("SELECT s3_upload_id FROM media_upload WHERE id = ?1", id));
        storage.put(key, "<html>".getBytes(StandardCharsets.UTF_8), MediaFormat.MP3);
        ExtractableResponse<Response> rejected = complete(author, id);
        assertEquals(422, rejected.statusCode());
        assertEquals(1, accounts.events(userId, "media_rejected"));
        assertFalse(storage.exists(key));
        assertFalse(exists(id));

        // The S3 upload is gone and nothing was joined.
        String lost = started(author, data.length);
        put(author, lost, 1, data);
        storage.abortMultipart("media/" + lost + "/original.mp3",
                (String) sql("SELECT s3_upload_id FROM media_upload WHERE id = ?1", lost));
        assertEquals(404, put(author, lost, 1, data).statusCode());
        assertEquals(404, complete(author, lost).statusCode());
        assertFalse(exists(lost));
    }

    @Test
    void abortAndExpiryRemoveEverything() {
        byte[] data = Fixtures.uniqueMp3(PART + 5000);
        String aborted = started(author, data.length);
        put(author, aborted, 1, part(data, 1));
        String s3Upload = (String) sql("SELECT s3_upload_id FROM media_upload WHERE id = ?1", aborted);
        assertEquals(204, abort(author, aborted).statusCode());
        assertFalse(exists(aborted));
        assertTrue(storage.putPart("media/" + aborted + "/original.mp3", s3Upload, 2, part(data, 2)).isEmpty());
        assertEquals(404, abort(author, aborted).statusCode());

        String fresh = started(author, data.length);
        String old = started(author, data.length);
        put(author, old, 1, part(data, 1));
        String oldUpload = (String) sql("SELECT s3_upload_id FROM media_upload WHERE id = ?1", old);
        age(old, "25 hours");
        // Its owner is gone.
        update("UPDATE media_upload SET user_id = NULL WHERE id = ?1", old);
        uploads.purge();
        assertTrue(exists(fresh));
        assertFalse(exists(old));
        assertTrue(storage.putPart("media/" + old + "/original.mp3", oldUpload, 2, part(data, 2)).isEmpty());
        assertThrows(NoSuchKeyException.class, () -> s3.headObject(r -> r.bucket(GarageTestResource.BUCKET)
                .key("media/" + old + "/original.mp3")));
    }

    @Test
    void unfinishedUploadsAreLimited() {
        String[] open = {started(author, 5000), started(author, 5000), started(author, 5000)};
        assertEquals(429, start(author, "a.mp3", 5000).statusCode());
        assertEquals(201, start(user(Role.AUTHOR), "a.mp3", 5000).statusCode());
        // An abandoned one makes room, the active ones stay.
        age(open[1], "20 minutes");
        assertEquals(201, start(author, "a.mp3", 5000).statusCode());
        assertTrue(exists(open[0]));
        assertFalse(exists(open[1]));
        assertTrue(exists(open[2]));
        assertEquals(429, start(author, "a.mp3", 5000).statusCode());
    }

    @Test
    void announcingCountsTowardsTheUploadLimit() {
        for (int i = 0; i < 60; i++) {
            assertEquals(422, start(author, "a.mp3", 0).statusCode());
        }
        assertEquals(429, start(author, "a.mp3", 5000).statusCode());
    }

    // Helpers

    private static final Map<Browser, Long> IDS = new HashMap<>();

    private Browser user(Role role) {
        String name = "mup-" + users++;
        long id = accounts.create(name, role, true);
        Browser browser = accounts.signedIn(name, id);
        IDS.put(browser, id);
        return browser;
    }

    private static long accountId(Browser browser) {
        return IDS.get(browser);
    }

    private static byte[] part(byte[] data, int number) {
        return Arrays.copyOfRange(data, (number - 1) * PART, Math.min(data.length, number * PART));
    }

    private static ExtractableResponse<Response> start(Browser who, String filename, long size) {
        return who.api("POST", UPLOADS, Map.of("filename", filename, "sizeBytes", size), null);
    }

    private static String started(Browser who, long size) {
        ExtractableResponse<Response> response = start(who, "folge.mp3", size);
        assertEquals(201, response.statusCode(), response.asString());
        return response.jsonPath().getString("id");
    }

    private static ExtractableResponse<Response> put(Browser who, String id, int number, byte[] data) {
        return who.put(true, UPLOADS + "/" + id + "/parts/" + number, data);
    }

    private static ExtractableResponse<Response> complete(Browser who, String id) {
        return who.api("POST", UPLOADS + "/" + id + "/complete", null, null);
    }

    private static ExtractableResponse<Response> abort(Browser who, String id) {
        return who.api("DELETE", UPLOADS + "/" + id, null, null);
    }

    private boolean exists(String id) {
        return ((Number) sql("SELECT count(*) FROM media_upload WHERE id = ?1", id)).longValue() == 1;
    }

    private void age(String id, String interval) {
        update("UPDATE media_upload SET updated_at = now() - interval '" + interval + "' WHERE id = ?1", id);
    }

    private Object sql(String query, String id) {
        return QuarkusTransaction.requiringNew().call(() -> entityManager.createNativeQuery(query)
                .setParameter(1, UUID.fromString(id)).getSingleResult());
    }

    private void update(String statement, String id) {
        QuarkusTransaction.requiringNew().run(() -> assertEquals(1, entityManager.createNativeQuery(statement)
                .setParameter(1, UUID.fromString(id)).executeUpdate()));
    }
}
