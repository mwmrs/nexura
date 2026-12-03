package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.auth.ApiTokens;
import de.mwmrs.nexura.core.auth.LoginThrottle;
import de.mwmrs.nexura.core.auth.OneTimeTokens;
import de.mwmrs.nexura.core.auth.SessionService;
import de.mwmrs.nexura.core.auth.TrustedDevices;
import de.mwmrs.nexura.core.media.UploadThrottle;
import de.mwmrs.nexura.core.plugin.PluginRateLimiter;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;

/** Deletes expired sessions, trusted devices, API tokens and one-time tokens and old throttling windows (login, uploads, plugins). */
@ApplicationScoped
public class AuthCleanup {

    private final SessionService sessions;
    private final TrustedDevices devices;
    private final OneTimeTokens tokens;
    private final LoginThrottle throttle;
    private final UploadThrottle uploads;
    private final PluginRateLimiter pluginLimits;
    private final ApiTokens apiTokens;

    AuthCleanup(SessionService sessions, TrustedDevices devices, OneTimeTokens tokens, LoginThrottle throttle,
            UploadThrottle uploads, PluginRateLimiter pluginLimits, ApiTokens apiTokens) {
        this.apiTokens = apiTokens;
        this.sessions = sessions;
        this.devices = devices;
        this.tokens = tokens;
        this.throttle = throttle;
        this.uploads = uploads;
        this.pluginLimits = pluginLimits;
    }

    @Scheduled(every = "10m", delayed = "1m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void purge() {
        sessions.purgeExpired();
        devices.purgeExpired();
        apiTokens.purgeExpired();
        tokens.purge();
        throttle.purge();
        uploads.purge();
        pluginLimits.purge();
    }
}
