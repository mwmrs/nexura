package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.auth.LoginThrottle;
import de.mwmrs.nexura.core.auth.OneTimeTokens;
import de.mwmrs.nexura.core.auth.SessionService;
import de.mwmrs.nexura.core.media.UploadThrottle;
import de.mwmrs.nexura.core.plugin.PluginRateLimiter;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;

/** Deletes expired sessions and one-time tokens and old throttling windows (login, uploads, plugins). */
@ApplicationScoped
public class AuthCleanup {

    private final SessionService sessions;
    private final OneTimeTokens tokens;
    private final LoginThrottle throttle;
    private final UploadThrottle uploads;
    private final PluginRateLimiter pluginLimits;

    AuthCleanup(SessionService sessions, OneTimeTokens tokens, LoginThrottle throttle, UploadThrottle uploads,
            PluginRateLimiter pluginLimits) {
        this.sessions = sessions;
        this.tokens = tokens;
        this.throttle = throttle;
        this.uploads = uploads;
        this.pluginLimits = pluginLimits;
    }

    @Scheduled(every = "10m", delayed = "1m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void purge() {
        sessions.purgeExpired();
        tokens.purge();
        throttle.purge();
        uploads.purge();
        pluginLimits.purge();
    }
}
