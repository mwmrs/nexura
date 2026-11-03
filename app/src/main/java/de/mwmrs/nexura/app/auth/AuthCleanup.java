package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.auth.LoginThrottle;
import de.mwmrs.nexura.core.auth.OneTimeTokens;
import de.mwmrs.nexura.core.auth.SessionService;
import de.mwmrs.nexura.core.media.UploadThrottle;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;

/** Deletes expired sessions and one-time tokens and old throttling windows (login and uploads). */
@ApplicationScoped
public class AuthCleanup {

    private final SessionService sessions;
    private final OneTimeTokens tokens;
    private final LoginThrottle throttle;
    private final UploadThrottle uploads;

    AuthCleanup(SessionService sessions, OneTimeTokens tokens, LoginThrottle throttle, UploadThrottle uploads) {
        this.sessions = sessions;
        this.tokens = tokens;
        this.throttle = throttle;
        this.uploads = uploads;
    }

    @Scheduled(every = "10m", delayed = "1m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void purge() {
        sessions.purgeExpired();
        tokens.purge();
        throttle.purge();
        uploads.purge();
    }
}
