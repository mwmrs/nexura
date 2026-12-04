package de.mwmrs.nexura.app.content;

import de.mwmrs.nexura.core.admin.AltTextRuns;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;

/**
 * Takes up running alt text runs (#101) whose worker is gone: at startup all of them (the worker
 * of the previous process may not have released its claim), and regularly those whose claim
 * was not renewed.
 */
@ApplicationScoped
public class AltTextRunResumer {

    private final AltTextRuns runs;

    AltTextRunResumer(AltTextRuns runs) {
        this.runs = runs;
    }

    void onStart(@Observes StartupEvent event) {
        runs.resumeAfterStart();
    }

    @Scheduled(every = "5m", delayed = "5m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void check() {
        runs.resumeStale();
    }
}
