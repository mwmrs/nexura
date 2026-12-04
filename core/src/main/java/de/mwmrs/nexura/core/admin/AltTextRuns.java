package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.admin.AiUnavailableException.Reason;
import de.mwmrs.nexura.core.admin.AltTextRun.RunPauseReason;
import de.mwmrs.nexura.core.admin.AltTextRun.RunStatus;
import de.mwmrs.nexura.core.admin.AltTexts.Candidate;
import de.mwmrs.nexura.core.ai.AiSettings;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Failure;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Kind;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Outcome;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Text;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.auth.IpHasher;
import de.mwmrs.nexura.core.auth.SecurityEvents;
import de.mwmrs.nexura.core.auth.SecurityEvents.Type;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.media.Media;
import de.mwmrs.nexura.core.media.MediaBusyException;
import de.mwmrs.nexura.core.media.MediaFormat;
import de.mwmrs.nexura.core.media.MediaKind;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.jboss.logging.Logger;

/**
 * Background runs that ask the AI for every image that may be sent and has no alt text (#101,
 * SPEC §11). One run at a time, one request after another with {@code nexura.ai.min-interval}
 * between them, in ID order from a cursor, so a paused or interrupted run goes on where it
 * stopped. Image scaling and requests run outside transactions; a text is written only if the
 * image still has none, so a person's text is never replaced.
 *
 * <p>The cost limit is checked before each request, so the last request can exceed it by its own
 * cost. Provider errors pause the run (401, 402, an answer without cost, several failures in a
 * row); 429 waits for {@code Retry-After}. A claim with a heartbeat marks the worker; one that is not
 * renewed for {@link #STALE} is taken over ({@link #resumeStale}), and at startup every one
 * ({@link #resumeAfterStart}).
 */
@ApplicationScoped
public class AltTextRuns {

    private static final Logger LOG = AltTexts.LOG;

    /** Texts written before cached pages are dropped; also at every pause and end. */
    static final int SITE_BATCH = 20;
    /** Failed requests in a row that pause the run. */
    static final int MAX_ERRORS = 5;
    /** A claim not renewed for this long belongs to a worker that is gone. */
    static final Duration STALE = Duration.ofMinutes(15);
    static final Duration DEFAULT_RETRY_AFTER = Duration.ofSeconds(30);
    static final Duration MAX_RETRY_AFTER = Duration.ofMinutes(5);
    /** The image workers are shared with visitors; a busy one is asked again. */
    static final Duration BUSY_WAIT = Duration.ofSeconds(2);
    static final int BUSY_TRIES = 30;

    private static final String COLUMNS = "id, status, pause_reason, model, cost_limit, cost_spent, total,"
            + " processed, written, failed, started_at, finished_at";

    /** What the worker does next. */
    private sealed interface Step {
    }

    private record Describe(Candidate candidate) implements Step {
    }

    private record Stop() implements Step {
    }

    private final EntityManager entityManager;
    private final AltTexts altTexts;
    private final AiSettings settings;
    private final SecurityEvents events;
    private final IpHasher ipHasher;
    private final Event<SiteChanged> siteChanged;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofVirtual()
            .name("nexura-ai-run").factory());

    AltTextRuns(EntityManager entityManager, AltTexts altTexts, AiSettings settings, SecurityEvents events,
            IpHasher ipHasher, Event<SiteChanged> siteChanged) {
        this.entityManager = entityManager;
        this.altTexts = altTexts;
        this.settings = settings;
        this.events = events;
        this.ipHasher = ipHasher;
        this.siteChanged = siteChanged;
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    /** Configuration, candidates and the open or last run. */
    public AltTextRunState state(Viewer viewer) {
        requireAdmin(viewer);
        return inTransaction(() -> new AltTextRunState(settings.configured(), candidates(),
                latest().orElse(null)));
    }

    /** Starts a run with the configured model and cost limit; refused while one is open. */
    public AltTextRunState start(Viewer viewer, Client client) {
        requireAdmin(viewer);
        if (!settings.configured()) {
            throw new AiUnavailableException(Reason.NOT_CONFIGURED);
        }
        String model = altTexts.model();
        BigDecimal limit = settings.config().costLimit();
        long id = inTransaction(() -> {
            // The unique index allows one open run; a concurrent start inserts nothing.
            List<?> rows = entityManager.createNativeQuery("INSERT INTO ai_run (started_by, status, model, cost_limit,"
                            + " total) VALUES (?1, 'running', ?2, ?3, ?4) ON CONFLICT DO NOTHING RETURNING id")
                    .setParameter(1, viewer.userId())
                    .setParameter(2, model)
                    .setParameter(3, limit)
                    .setParameter(4, (int) Math.min(Integer.MAX_VALUE, candidates()))
                    .getResultList();
            if (rows.isEmpty()) {
                throw new AiRunStateException("a run is open");
            }
            return ((Number) rows.getFirst()).longValue();
        });
        events.record(Type.AI_RUN_STARTED, viewer.userId(), ipHasher.hash(client.ip()),
                Map.of("run", id, "model", model, "costLimit", limit.toPlainString()));
        LOG.infof("Alt text run %d started by user %d with %s, cost limit %s", id, viewer.userId(), model,
                limit.toPlainString());
        worker.submit(() -> work(id, false));
        return state(viewer);
    }

    /** Pauses the running run after its current request. */
    public AltTextRunState pause(Viewer viewer) {
        requireAdmin(viewer);
        int changed = inTransaction(() -> entityManager.createNativeQuery("UPDATE ai_run SET status = 'paused',"
                        + " pause_reason = 'admin' WHERE status = 'running'")
                .executeUpdate());
        if (changed == 0) {
            throw new AiRunStateException("no run is running");
        }
        return state(viewer);
    }

    /** Goes on with a paused run from where it stopped. */
    public AltTextRunState resume(Viewer viewer) {
        requireAdmin(viewer);
        if (!settings.configured()) {
            throw new AiUnavailableException(Reason.NOT_CONFIGURED);
        }
        List<?> rows = inTransaction(() -> entityManager.createNativeQuery("UPDATE ai_run SET status = 'running',"
                        + " pause_reason = NULL WHERE status = 'paused' RETURNING id")
                .getResultList());
        if (rows.isEmpty()) {
            throw new AiRunStateException("no run is paused");
        }
        long id = ((Number) rows.getFirst()).longValue();
        LOG.infof("Alt text run %d resumed by user %d", id, viewer.userId());
        worker.submit(() -> work(id, false));
        return state(viewer);
    }

    /** Ends the open run; texts written so far stay. */
    public AltTextRunState cancel(Viewer viewer) {
        requireAdmin(viewer);
        int changed = inTransaction(() -> entityManager.createNativeQuery("UPDATE ai_run SET status = 'cancelled',"
                        + " pause_reason = NULL, finished_at = now() WHERE status IN ('running', 'paused')")
                .executeUpdate());
        if (changed == 0) {
            throw new AiRunStateException("no run is open");
        }
        LOG.infof("Alt text run cancelled by user %d", viewer.userId());
        return state(viewer);
    }

    /**
     * At startup: takes over every running run, whatever its claim. Nexura runs as one instance,
     * so the worker that holds it belonged to the process before; its claim may not have been
     * released (hot restart, crash). A worker of the old process that is still alive finds its
     * claim gone at its next step and stops; it never writes over a text.
     */
    public void resumeAfterStart() {
        resume(true);
    }

    /** Regularly: takes over running runs without a claim or with one not renewed for {@link #STALE}. */
    public void resumeStale() {
        resume(false);
    }

    private void resume(boolean takeOver) {
        List<?> ids = inTransaction(() -> entityManager.createNativeQuery("SELECT id FROM ai_run"
                        + " WHERE status = 'running' AND (?1 OR claim IS NULL OR claimed_at < ?2)")
                .setParameter(1, takeOver)
                .setParameter(2, OffsetDateTime.now().minus(STALE))
                .getResultList());
        for (Object id : ids) {
            long runId = ((Number) id).longValue();
            LOG.infof("Alt text run %d taken up again", runId);
            worker.submit(() -> work(runId, takeOver));
        }
    }

    // --- worker ---------------------------------------------------------------------------------

    private void work(long id, boolean takeOver) {
        UUID claim = UUID.randomUUID();
        if (!claim(id, claim, takeOver)) {
            return;
        }
        int unannounced = 0;
        int errors = 0;
        try {
            while (!Thread.currentThread().isInterrupted()) {
                Step step = inTransaction(() -> next(id, claim));
                if (!(step instanceof Describe(Candidate candidate))) {
                    break;
                }
                Outcome outcome = describe(candidate);
                if (Thread.currentThread().isInterrupted()) {
                    // Shutting down: the image was not really tried, so the cursor stays before it.
                    break;
                }
                altTexts.log(outcome, candidate, "run " + id);
                if (outcome instanceof Text text) {
                    errors = 0;
                    if (inTransaction(() -> save(id, claim, candidate, text))) {
                        unannounced++;
                    }
                    if (unannounced >= SITE_BATCH) {
                        siteChanged.fire(new SiteChanged("AI alt texts written"));
                        unannounced = 0;
                    }
                    if (text.cost().isEmpty()) {
                        // Without the cost the limit cannot be kept; an admin decides whether to go on.
                        pause(id, RunPauseReason.COST_UNKNOWN);
                        break;
                    }
                } else if (outcome instanceof Failure failure) {
                    if (failure.kind() == Kind.RATE_LIMITED) {
                        Duration wait = failure.retryAfter().orElse(DEFAULT_RETRY_AFTER);
                        sleep(wait.compareTo(MAX_RETRY_AFTER) > 0 ? MAX_RETRY_AFTER : wait);
                        continue;
                    }
                    if (failure.kind() == Kind.KEY_INVALID || failure.kind() == Kind.NO_CREDITS) {
                        pause(id, failure.kind() == Kind.KEY_INVALID ? RunPauseReason.KEY_INVALID
                                : RunPauseReason.NO_CREDITS);
                        break;
                    }
                    inTransaction(() -> failed(id, claim, candidate));
                    if (++errors >= MAX_ERRORS) {
                        pause(id, RunPauseReason.ERRORS);
                        break;
                    }
                }
                sleep(settings.config().minInterval());
            }
        } catch (RuntimeException e) {
            // The claim is released below; resumeStale takes the run up again later.
            LOG.errorf(e, "Alt text run %d stopped unexpectedly", id);
        } finally {
            try {
                inTransaction(() -> entityManager.createNativeQuery("UPDATE ai_run SET claim = NULL, claimed_at = NULL"
                                + " WHERE id = ?1 AND claim = ?2")
                        .setParameter(1, id)
                        .setParameter(2, claim)
                        .executeUpdate());
            } catch (RuntimeException e) {
                LOG.warnf("Alt text run %d: releasing the claim failed (%s)", id, e.getMessage());
            }
            if (unannounced > 0) {
                siteChanged.fire(new SiteChanged("AI alt texts written"));
            }
        }
    }

    /** Claims a running run that has no live worker, or any running run with {@code takeOver}. */
    private boolean claim(long id, UUID claim, boolean takeOver) {
        return inTransaction(() -> entityManager.createNativeQuery("UPDATE ai_run SET claim = ?1, claimed_at = now()"
                        + " WHERE id = ?2 AND status = 'running' AND (?4 OR claim IS NULL OR claimed_at < ?3)")
                .setParameter(1, claim)
                .setParameter(2, id)
                .setParameter(3, OffsetDateTime.now().minus(STALE))
                .setParameter(4, takeOver)
                .executeUpdate()) == 1;
    }

    /** Renews the claim, checks state, configuration and limit, and finds the next image. */
    private Step next(long id, UUID claim) {
        List<?> rows = entityManager.createNativeQuery("SELECT status, cost_spent, cost_limit, last_media_id"
                        + " FROM ai_run WHERE id = ?1 AND claim = ?2 FOR UPDATE")
                .setParameter(1, id)
                .setParameter(2, claim)
                .getResultList();
        if (rows.isEmpty()) {
            return new Stop();
        }
        Object[] row = (Object[]) rows.getFirst();
        entityManager.createNativeQuery("UPDATE ai_run SET claimed_at = now() WHERE id = ?1")
                .setParameter(1, id)
                .executeUpdate();
        if (RunStatus.of((String) row[0]) != RunStatus.RUNNING) {
            return new Stop();
        }
        if (!settings.configured()) {
            setPaused(id, RunPauseReason.NOT_CONFIGURED);
            return new Stop();
        }
        if (((BigDecimal) row[1]).compareTo((BigDecimal) row[2]) >= 0) {
            finish(id, RunStatus.LIMIT_REACHED);
            return new Stop();
        }
        Optional<Media> media = entityManager.createQuery("from Media m where m.id > :after and m.aiAllowed = true"
                        + " and m.deletedAt is null and coalesce(m.altText, '') = '' and m.format in :images"
                        + " order by m.id", Media.class)
                .setParameter("after", ((Number) row[3]).longValue())
                .setParameter("images", MediaFormat.of(MediaKind.IMAGE))
                .setMaxResults(1)
                .getResultStream()
                .findFirst();
        if (media.isEmpty()) {
            finish(id, RunStatus.DONE);
            return new Stop();
        }
        return new Describe(altTexts.candidate(media.get()));
    }

    /** Asks the provider; a busy image worker is asked again a few times. */
    private Outcome describe(Candidate candidate) {
        for (int tries = 1; ; tries++) {
            try {
                return altTexts.describe(candidate);
            } catch (MediaBusyException e) {
                if (tries >= BUSY_TRIES || !sleep(BUSY_WAIT)) {
                    return new Failure(Kind.FAILED, Optional.empty(), "image workers busy");
                }
            }
        }
    }

    /** Writes the text if the image still has none, and counts it; true if written. */
    private boolean save(long id, UUID claim, Candidate candidate, Text text) {
        int written = entityManager.createNativeQuery("UPDATE media SET alt_text = ?1, alt_ai = true,"
                        + " version = version + 1, updated_at = now() WHERE id = ?2 AND ai_allowed"
                        + " AND deleted_at IS NULL AND coalesce(alt_text, '') = ''")
                .setParameter(1, text.alt())
                .setParameter(2, candidate.id())
                .executeUpdate();
        entityManager.createNativeQuery("UPDATE ai_run SET processed = processed + 1, written = written + ?1,"
                        + " cost_spent = cost_spent + ?2, last_media_id = ?3, claimed_at = now()"
                        + " WHERE id = ?4 AND claim = ?5")
                .setParameter(1, written)
                .setParameter(2, text.cost().orElse(BigDecimal.ZERO))
                .setParameter(3, candidate.id())
                .setParameter(4, id)
                .setParameter(5, claim)
                .executeUpdate();
        return written == 1;
    }

    private int failed(long id, UUID claim, Candidate candidate) {
        return entityManager.createNativeQuery("UPDATE ai_run SET processed = processed + 1, failed = failed + 1,"
                        + " last_media_id = ?1, claimed_at = now() WHERE id = ?2 AND claim = ?3")
                .setParameter(1, candidate.id())
                .setParameter(2, id)
                .setParameter(3, claim)
                .executeUpdate();
    }

    private void pause(long id, RunPauseReason reason) {
        inTransaction(() -> setPaused(id, reason));
    }

    private int setPaused(long id, RunPauseReason reason) {
        LOG.warnf("Alt text run %d paused: %s", id, reason.code());
        return entityManager.createNativeQuery("UPDATE ai_run SET status = 'paused', pause_reason = ?1"
                        + " WHERE id = ?2 AND status = 'running'")
                .setParameter(1, reason.code())
                .setParameter(2, id)
                .executeUpdate();
    }

    private void finish(long id, RunStatus status) {
        LOG.infof("Alt text run %d ended: %s", id, status.code());
        entityManager.createNativeQuery("UPDATE ai_run SET status = ?1, finished_at = now()"
                        + " WHERE id = ?2 AND status = 'running'")
                .setParameter(1, status.code())
                .setParameter(2, id)
                .executeUpdate();
    }

    /** False if interrupted. */
    private static boolean sleep(Duration duration) {
        try {
            Thread.sleep(duration);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    // --- reading --------------------------------------------------------------------------------

    private long candidates() {
        return entityManager.createQuery("select count(m) from Media m where m.aiAllowed = true"
                        + " and m.deletedAt is null and coalesce(m.altText, '') = '' and m.format in :images",
                        Long.class)
                .setParameter("images", MediaFormat.of(MediaKind.IMAGE))
                .getSingleResult();
    }

    private Optional<AltTextRun> latest() {
        List<?> rows = entityManager.createNativeQuery("SELECT " + COLUMNS + " FROM ai_run ORDER BY id DESC LIMIT 1")
                .getResultList();
        return rows.stream().findFirst().map(row -> run((Object[]) row));
    }

    private static AltTextRun run(Object[] row) {
        return new AltTextRun(((Number) row[0]).longValue(), RunStatus.of((String) row[1]),
                RunPauseReason.of((String) row[2]), (String) row[3], (BigDecimal) row[4], (BigDecimal) row[5],
                ((Number) row[6]).intValue(), ((Number) row[7]).intValue(), ((Number) row[8]).intValue(),
                ((Number) row[9]).intValue(), time(row[10]), time(row[11]));
    }

    private static OffsetDateTime time(Object value) {
        return switch (value) {
            case null -> null;
            case OffsetDateTime time -> time;
            case Instant instant -> instant.atOffset(ZoneOffset.UTC);
            case Timestamp timestamp -> timestamp.toInstant().atOffset(ZoneOffset.UTC);
            default -> throw new IllegalStateException("unexpected time " + value.getClass());
        };
    }

    private static void requireAdmin(Viewer viewer) {
        if (!viewer.isAuthenticated() || !viewer.isAdmin()) {
            throw new ActionForbiddenException("run AI alt texts");
        }
    }

    private static <T> T inTransaction(Supplier<T> work) {
        return QuarkusTransaction.requiringNew().call(work::get);
    }
}
