package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.inject.Singleton;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Throttling of login and related actions (SPEC §13.4).
 *
 * <p>Per IP hash: a fixed window per action, kept in memory. A restart resets the counters; that
 * is acceptable because Nexura runs as one instance and the per-account lock is stored in the
 * database ({@code app_user.failed_logins}, {@code locked_until}, see {@link #lockFor}).
 */
@Singleton
public class LoginThrottle {

    public enum Action {
        /** Failed password logins. */
        LOGIN,
        /** Failed TOTP or recovery codes, at login and re-authentication. */
        SECOND_FACTOR,
        /** Requests for a password reset e-mail (every request counts). */
        RESET_REQUEST,
        /** Invalid invitation or reset tokens. */
        TOKEN
    }

    private record Key(Action action, String ipHash) {
    }

    private record Window(Instant start, int count) {
    }

    private final ConcurrentHashMap<Key, Window> windows = new ConcurrentHashMap<>();
    private final NexuraConfig.Throttle config;
    private final Clock clock;

    LoginThrottle(NexuraConfig config, Clock clock) {
        this.config = config.auth().throttle();
        this.clock = clock;
    }

    /** True if this IP hash has used up its attempts for the action in the current window. */
    public boolean blocked(Action action, String ipHash) {
        if (ipHash == null) {
            return false;
        }
        Window window = windows.get(new Key(action, ipHash));
        return window != null && !expired(window) && window.count >= config.ipLimit();
    }

    /** Counts an attempt (or failure) of this IP hash. */
    public void record(Action action, String ipHash) {
        if (ipHash == null) {
            return;
        }
        windows.compute(new Key(action, ipHash), (key, window) -> window == null || expired(window)
                ? new Window(clock.instant(), 1)
                : new Window(window.start, window.count + 1));
    }

    /**
     * How long an account stays locked after {@code failures} consecutive failed logins: nothing
     * for the first free attempts, then one second, doubling up to {@code nexura.auth.throttle.max-lock}.
     */
    public Duration lockFor(int failures) {
        int over = failures - config.freeAttempts();
        if (over <= 0) {
            return Duration.ZERO;
        }
        Duration max = config.maxLock();
        if (over > 40) {
            return max;
        }
        Duration lock = Duration.ofSeconds(1L << (over - 1));
        return lock.compareTo(max) > 0 ? max : lock;
    }

    /** Drops expired windows; called by the scheduler. */
    public void purge() {
        windows.values().removeIf(this::expired);
    }

    int size() {
        return windows.size();
    }

    private boolean expired(Window window) {
        return !clock.instant().isBefore(window.start.plus(config.ipWindow()));
    }
}
