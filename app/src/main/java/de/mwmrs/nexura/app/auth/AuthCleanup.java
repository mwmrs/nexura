package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.auth.LoginThrottle;
import de.mwmrs.nexura.core.auth.OneTimeTokens;
import de.mwmrs.nexura.core.auth.SessionService;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;

/** Deletes expired sessions and one-time tokens and old throttling windows. */
@ApplicationScoped
public class AuthCleanup {

    private final SessionService sessions;
    private final OneTimeTokens tokens;
    private final LoginThrottle throttle;

    AuthCleanup(SessionService sessions, OneTimeTokens tokens, LoginThrottle throttle) {
        this.sessions = sessions;
        this.tokens = tokens;
        this.throttle = throttle;
    }

    @Scheduled(every = "10m", delayed = "1m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void purge() {
        sessions.purgeExpired();
        tokens.purge();
        throttle.purge();
    }
}
