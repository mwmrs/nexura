package de.mwmrs.nexura.plugin.security;

import java.time.Duration;

/**
 * Fixed-window rate limits in memory (SPEC §2.2), like the login throttle: they apply to one
 * instance and start again after a restart.
 */
public interface RateLimiter {

    /**
     * @param allowed         whether the attempt is within the limit
     * @param firstRejection  true for the first rejected attempt of a window, so that it can be
     *                        logged once
     */
    record Result(boolean allowed, boolean firstRejection) {
    }

    /**
     * Counts one attempt. Every attempt counts, allowed or not.
     *
     * @param bucket the kind of limit, prefixed with the plugin ID, e.g. {@code comments:user}
     * @param key    whom it limits, e.g. a user ID or IP hash; null is always allowed
     */
    Result attempt(String bucket, String key, int limit, Duration window);
}
