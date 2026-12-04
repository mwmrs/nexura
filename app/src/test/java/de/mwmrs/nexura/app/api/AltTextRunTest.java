package de.mwmrs.nexura.app.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.app.testing.Accounts;
import de.mwmrs.nexura.app.testing.Browser;
import de.mwmrs.nexura.app.testing.FakeOpenRouter;
import de.mwmrs.nexura.app.testing.Fixtures;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.admin.AltTextRuns;
import de.mwmrs.nexura.core.testing.GarageTestResource;
import de.mwmrs.nexura.core.testing.PostgresTestResource;
import de.mwmrs.nexura.core.testing.VipsTestResource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.TestProfile;
import io.restassured.path.json.JsonPath;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The background run for missing alt texts, {@code /api/v1/ai/alt-text/run} (#101, SPEC §11). */
@QuarkusTest
@TestProfile(AltTextApiTest.Configured.class)
@WithTestResource(PostgresTestResource.class)
@WithTestResource(GarageTestResource.class)
@WithTestResource(VipsTestResource.class)
class AltTextRunTest {

    private static final String P = "run-";
    private static final String MEDIA = "/api/v1/media";
    private static final String RUN = "/api/v1/ai/alt-text/run";

    @Inject
    Accounts accounts;

    @Inject
    Fixtures fixtures;

    @Inject
    FakeOpenRouter openRouter;

    @Inject
    AltTextRuns runs;

    private static Map<String, Browser> browsers;
    private static long adminId;

    @BeforeEach
    void prepare() throws InterruptedException {
        // Close runs of earlier tests and wait for their worker, then let only this test's images be candidates.
        fixtures.sql("UPDATE ai_run SET status = 'cancelled', pause_reason = NULL, finished_at = now()"
                + " WHERE status IN ('running', 'paused')");
        for (int i = 0; i < 200 && fixtures.sql("UPDATE ai_run SET claim = claim WHERE claim IS NOT NULL") > 0; i++) {
            Thread.sleep(50);
        }
        fixtures.sql("UPDATE media SET ai_allowed = false WHERE ai_allowed");
        openRouter.reset();
        if (browsers != null) {
            return;
        }
        Map<String, Browser> signedIn = new HashMap<>();
        for (var entry : Map.of("admin", Role.ADMIN, "editor", Role.EDITOR).entrySet()) {
            long id = accounts.create(P + entry.getKey(), entry.getValue(), true);
            if (entry.getValue() == Role.ADMIN) {
                adminId = id;
            }
            signedIn.put(entry.getKey(), accounts.signedIn(P + entry.getKey(), id));
        }
        browsers = signedIn;
    }

    @Test
    void writesMissingTextsOfAllowedImagesOnly() throws InterruptedException {
        UUID first = upload("public", null);
        UUID second = upload("public", null);
        UUID human = upload("public", "Von Hand");
        UUID closed = upload("protected", null);
        JsonPath before = as("admin").get(RUN).jsonPath();
        assertTrue(before.getBoolean("configured"));
        assertEquals(2, before.getLong("candidates"));

        long events = accounts.events(adminId, "ai_run_started");
        ExtractableResponse<Response> started = post("");
        assertEquals(200, started.statusCode(), started.asString());
        assertEquals(2, started.jsonPath().getInt("run.total"));
        assertEquals("google/gemini-2.5-flash", started.jsonPath().getString("run.model"));
        assertEquals(events + 1, accounts.events(adminId, "ai_run_started"));

        JsonPath run = awaitEnd();
        assertEquals("done", run.getString("status"));
        assertEquals(2, run.getInt("processed"));
        assertEquals(2, run.getInt("written"));
        assertEquals(0, run.getInt("failed"));
        assertEquals(0.0002, run.getDouble("costSpent"), 1e-9);
        assertEquals(2, openRouter.requests().size());

        for (UUID written : new UUID[] {first, second}) {
            JsonPath medium = medium(written);
            assertEquals(FakeOpenRouter.DEFAULT_TEXT, medium.getString("alt"));
            assertTrue(medium.getBoolean("altAi"));
            assertEquals(1, medium.getLong("version"), "a written text raises the version");
        }
        assertEquals("Von Hand", medium(human).getString("alt"));
        assertFalse(medium(human).getBoolean("altAi"));
        assertNull(medium(closed).getString("alt"));
        assertEquals(0, as("admin").get(RUN).jsonPath().getLong("candidates"));
    }

    @Test
    void aTextWrittenMeanwhileIsKept() throws InterruptedException {
        UUID image = upload("public", null);
        openRouter.whenAsked(() -> fixtures.sql("UPDATE media SET alt_text = 'Mensch' WHERE public_id = ?1", image));
        assertEquals(200, post("").statusCode());
        JsonPath run = awaitEnd();
        assertEquals("done", run.getString("status"));
        assertEquals(1, run.getInt("processed"));
        assertEquals(0, run.getInt("written"));
        assertEquals("Mensch", medium(image).getString("alt"));
        assertFalse(medium(image).getBoolean("altAi"));
    }

    @Test
    void noCreditsPauseAndResumingGoesOn() throws InterruptedException {
        UUID first = upload("public", null);
        upload("public", null);
        openRouter.answer(FakeOpenRouter.status(402, null));
        post("");
        JsonPath paused = awaitEnd();
        assertEquals("paused", paused.getString("status"));
        assertEquals("no_credits", paused.getString("pauseReason"));
        assertEquals(0, paused.getInt("processed"));
        assertEquals(409, post("").statusCode(), "one run at a time");

        ExtractableResponse<Response> resumed = post("/resume");
        assertEquals(200, resumed.statusCode(), resumed.asString());
        JsonPath run = awaitEnd();
        assertEquals("done", run.getString("status"));
        assertEquals(2, run.getInt("written"));
        assertEquals(FakeOpenRouter.DEFAULT_TEXT, medium(first).getString("alt"));
    }

    @Test
    void anAnswerWithoutCostPausesAfterSavingTheText() throws InterruptedException {
        UUID first = upload("public", null);
        UUID second = upload("public", null);
        openRouter.answer(FakeOpenRouter.text("Ohne Kosten", null));
        post("");
        JsonPath run = awaitEnd();
        assertEquals("paused", run.getString("status"));
        assertEquals("cost_unknown", run.getString("pauseReason"));
        assertEquals(1, run.getInt("written"));
        assertEquals("Ohne Kosten", medium(first).getString("alt"));
        assertNull(medium(second).getString("alt"));
    }

    @Test
    void theCostLimitEndsTheRun() throws InterruptedException {
        upload("public", null);
        upload("public", null);
        UUID third = upload("public", null);
        // The limit is 1.00 USD; it is checked before each request, so the second one exceeds it.
        openRouter.answer(FakeOpenRouter.text("Teuer", "0.6"), FakeOpenRouter.text("Teuer", "0.6"));
        post("");
        JsonPath run = awaitEnd();
        assertEquals("limit_reached", run.getString("status"));
        assertEquals(2, run.getInt("written"));
        assertEquals(1.2, run.getDouble("costSpent"), 1e-9);
        assertNull(medium(third).getString("alt"));
    }

    @Test
    void rateLimitsAreWaitedOutAndFailuresCounted() throws InterruptedException {
        UUID image = upload("public", null);
        UUID broken = upload("public", null);
        openRouter.answer(FakeOpenRouter.status(429, "1"), FakeOpenRouter.text("Nach der Pause", "0.0001"),
                FakeOpenRouter.status(500, null));
        post("");
        JsonPath run = awaitEnd();
        assertEquals("done", run.getString("status"));
        assertEquals(2, run.getInt("processed"));
        assertEquals(1, run.getInt("written"));
        assertEquals(1, run.getInt("failed"));
        assertEquals(3, openRouter.requests().size());
        assertEquals("Nach der Pause", medium(image).getString("alt"));
        assertNull(medium(broken).getString("alt"));
    }

    @Test
    void aDamagedImageCountsAsFailedAndTheRunGoesOn() throws InterruptedException {
        // A PDF posing as a JPEG: vips cannot scale it, which must not stall the run.
        UUID damaged = UUID.fromString(as("admin").upload(MEDIA, "kaputt.pdf",
                de.mwmrs.nexura.core.media.Fixtures.uniquePdf(), "visibility", "public").jsonPath().getString("id"));
        fixtures.sql("UPDATE media SET mime_type = 'image/jpeg', width = 100, height = 100, ai_allowed = true WHERE public_id = ?1", damaged);
        UUID image = upload("public", null);
        post("");
        JsonPath run = awaitEnd();
        assertEquals("done", run.getString("status"));
        assertEquals(1, run.getInt("failed"));
        assertEquals(1, run.getInt("written"));
        assertEquals(1, openRouter.requests().size(), "nothing is sent for the damaged file");
        assertNull(medium(damaged).getString("alt"));
        assertEquals(FakeOpenRouter.DEFAULT_TEXT, medium(image).getString("alt"));
    }

    @Test
    void aRunWhoseWorkerIsGoneIsTakenUpAgain()throws InterruptedException {
        UUID image = upload("public", null);
        fixtures.sql("INSERT INTO ai_run (status, model, cost_limit, total, claim, claimed_at)"
                + " VALUES ('running', 'google/gemini-2.5-flash', 1, 1, ?1, now() - interval '1 hour')", UUID.randomUUID());
        runs.resumeStale();
        JsonPath run = awaitEnd();
        assertEquals("done", run.getString("status"));
        assertEquals(1, run.getInt("written"));
        assertEquals(FakeOpenRouter.DEFAULT_TEXT, medium(image).getString("alt"));
    }

    @Test
    void atStartupARunIsTakenOverEvenWithAFreshClaim() throws InterruptedException {
        // A hot restart can leave the claim of the previous process behind, renewed a moment ago.
        UUID image = upload("public", null);
        fixtures.sql("INSERT INTO ai_run (status, model, cost_limit, total, claim, claimed_at)"
                + " VALUES ('running', 'google/gemini-2.5-flash', 1, 1, ?1, now())", UUID.randomUUID());
        runs.resumeAfterStart();
        JsonPath run = awaitEnd();
        assertEquals("done", run.getString("status"));
        assertEquals(FakeOpenRouter.DEFAULT_TEXT, medium(image).getString("alt"));
    }

    @Test
    void onlyAdminsControlRuns() {
        assertEquals(403, as("editor").get(RUN).statusCode());
        assertEquals(403, as("editor").api("POST", RUN, null, null).statusCode());
        assertEquals(409, post("/pause").statusCode());
        assertEquals("urn:nexura:problem:ai-run-state", post("/resume").jsonPath().getString("type"));

        fixtures.sql("INSERT INTO ai_run (status, pause_reason, model, cost_limit, total)"
                + " VALUES ('paused', 'admin', 'google/gemini-2.5-flash', 1, 0)");
        assertEquals(403, as("editor").api("POST", RUN + "/cancel", null, null).statusCode());
        ExtractableResponse<Response> cancelled = post("/cancel");
        assertEquals(200, cancelled.statusCode(), cancelled.asString());
        assertEquals("cancelled", cancelled.jsonPath().getString("run.status"));
        assertTrue(openRouter.requests().isEmpty());
    }

    // Helpers

    private Browser as(String name) {
        return browsers.get(name);
    }

    private ExtractableResponse<Response> post(String action) {
        return as("admin").api("POST", RUN + action, null, null);
    }

    private JsonPath medium(UUID id) {
        return as("admin").get(MEDIA + "/" + id).jsonPath();
    }

    /** The run once it no longer runs. */
    private JsonPath awaitEnd() throws InterruptedException {
        for (int i = 0; i < 300; i++) {
            JsonPath state = as("admin").get(RUN).jsonPath();
            if (!"running".equals(state.getString("run.status"))) {
                return state.setRootPath("run");
            }
            Thread.sleep(100);
        }
        throw new AssertionError("the run did not end");
    }

    private UUID upload(String visibility, String alt) {
        byte[] png = de.mwmrs.nexura.core.media.Fixtures.uniquePng(400, 300);
        ExtractableResponse<Response> created = alt == null
                ? as("admin").upload(MEDIA, "IMG_1.png", png, "visibility", visibility)
                : as("admin").upload(MEDIA, "IMG_1.png", png, "visibility", visibility, "alt", alt);
        assertEquals(201, created.statusCode(), created.asString());
        return UUID.fromString(created.jsonPath().getString("id"));
    }
}
