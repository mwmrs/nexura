package de.mwmrs.nexura.core.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.mwmrs.nexura.plugin.security.RateLimiter.Result;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PluginRateLimiterTest {

    private final MutableClock clock = new MutableClock();
    private final PluginRateLimiter limiter = new PluginRateLimiter(clock);

    @Test
    void limitsPerBucketAndKeyWithinTheWindow() {
        Duration hour = Duration.ofHours(1);
        assertEquals(new Result(true, false), limiter.attempt("x:user", "1", 2, hour));
        assertEquals(new Result(true, false), limiter.attempt("x:user", "1", 2, hour));
        assertEquals(new Result(false, true), limiter.attempt("x:user", "1", 2, hour), "first rejection");
        assertEquals(new Result(false, false), limiter.attempt("x:user", "1", 2, hour));
        assertEquals(new Result(true, false), limiter.attempt("x:user", "2", 2, hour), "per key");
        assertEquals(new Result(true, false), limiter.attempt("x:ip", "1", 2, hour), "per bucket");
        assertEquals(new Result(true, false), limiter.attempt("x:user", null, 2, hour), "no key, no limit");

        clock.advance(hour);
        assertEquals(new Result(true, false), limiter.attempt("x:user", "1", 2, hour), "new window");
    }

    @Test
    void refusesNonsenseLimits() {
        assertThrows(IllegalArgumentException.class, () -> limiter.attempt("x", "1", 0, Duration.ofMinutes(1)));
        assertThrows(IllegalArgumentException.class, () -> limiter.attempt("x", "1", 1, Duration.ZERO));
    }

    static final class MutableClock extends Clock {

        private Instant now = Instant.parse("2026-11-06T12:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
