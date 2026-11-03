package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.inject.Singleton;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Upload rate limit per user (SPEC §2): a fixed window in memory, like the login throttle. Every
 * attempt counts, accepted or not, so that probing with manipulated files is limited too.
 */
@Singleton
public class UploadThrottle {

    private record Window(Instant start, int count) {
    }

    private final ConcurrentHashMap<Long, Window> windows = new ConcurrentHashMap<>();
    private final NexuraConfig.Media config;
    private final Clock clock;

    UploadThrottle(NexuraConfig config, Clock clock) {
        this.config = config.media();
        this.clock = clock;
    }

    /** Counts an upload of the user; false if the user has used up the window. */
    public boolean tryAcquire(long userId) {
        Window window = windows.compute(userId, (key, current) -> current == null || expired(current)
                ? new Window(clock.instant(), 1)
                : new Window(current.start, current.count + 1));
        return window.count <= config.uploadLimit();
    }

    /** Drops expired windows; called by the scheduler. */
    public void purge() {
        windows.values().removeIf(this::expired);
    }

    private boolean expired(Window window) {
        return !clock.instant().isBefore(window.start.plus(config.uploadWindow()));
    }
}
