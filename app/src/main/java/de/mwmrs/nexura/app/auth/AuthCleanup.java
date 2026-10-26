package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.auth.LoginThrottle;
import de.mwmrs.nexura.core.auth.SessionService;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;

/** Deletes expired sessions and one-time tokens and old throttling windows. */
@ApplicationScoped
public class AuthCleanup {

    private final SessionService sessions;
    private final LoginThrottle throttle;

    AuthCleanup(SessionService sessions, LoginThrottle throttle) {
        this.sessions = sessions;
        this.throttle = throttle;
    }

    @Scheduled(every = "10m", delayed = "1m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void purge() {
        sessions.purgeExpired();
        throttle.purge();
    }
}
