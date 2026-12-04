package de.mwmrs.nexura.app.content;

import de.mwmrs.nexura.core.admin.AltTextRuns;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

/**
 * Takes up running alt text runs (#101) whose worker is gone: at startup, and regularly for a
 * claim of a crashed instance that only expires later.
 */
@ApplicationScoped
public class AltTextRunResumer {

    private final AltTextRuns runs;

    AltTextRunResumer(AltTextRuns runs) {
        this.runs = runs;
    }

    void onStart(@Observes StartupEvent event) {
        runs.resumeStale();
    }

    @Scheduled(every = "5m", delayed = "5m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void check() {
        runs.resumeStale();
    }
}
