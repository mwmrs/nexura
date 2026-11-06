package de.mwmrs.nexura.core.plugin;

import de.mwmrs.nexura.plugin.security.RateLimiter;
import jakarta.inject.Singleton;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.logging.Logger;

/**
 * {@link RateLimiter} for plugins: fixed windows in memory, like {@code UploadThrottle}. The map is
 * capped; when it is full even after purging, attempts with new keys are refused (fail closed).
 */
@Singleton
public class PluginRateLimiter implements RateLimiter {

    static final int MAX_ENTRIES = 100_000;

    private static final Logger LOG = Logger.getLogger(PluginRateLimiter.class);

    private record Key(String bucket, String key) {
    }

    private record Window(Instant end, int count) {
    }

    private final ConcurrentHashMap<Key, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    PluginRateLimiter(Clock clock) {
        this.clock = clock;
    }

    @Override
    public Result attempt(String bucket, String key, int limit, Duration window) {
        if (bucket == null || window == null || window.isNegative() || window.isZero() || limit < 1) {
            throw new IllegalArgumentException("bucket, a positive window and a limit of at least 1 are required");
        }
        if (key == null) {
            return new Result(true, false);
        }
        Key id = new Key(bucket, key);
        if (windows.size() >= MAX_ENTRIES && !windows.containsKey(id)) {
            purge();
            if (windows.size() >= MAX_ENTRIES) {
                LOG.warnf("rate limiter full, refusing %s", bucket);
                return new Result(false, false);
            }
        }
        Instant now = clock.instant();
        Window current = windows.compute(id, (k, w) -> w == null || !now.isBefore(w.end)
                ? new Window(now.plus(window), 1)
                : new Window(w.end, w.count == Integer.MAX_VALUE ? w.count : w.count + 1));
        return new Result(current.count <= limit, current.count == limit + 1);
    }

    /** Drops expired windows; called by the scheduler. */
    public void purge() {
        Instant now = clock.instant();
        windows.values().removeIf(w -> !now.isBefore(w.end));
    }
}
