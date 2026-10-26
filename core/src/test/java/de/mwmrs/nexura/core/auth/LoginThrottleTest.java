package de.mwmrs.nexura.core.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.auth.LoginThrottle.Action;
import de.mwmrs.nexura.core.config.NexuraConfig;
import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LoginThrottleTest {

    private final MutableClock clock = new MutableClock();
    private final LoginThrottle throttle = new LoginThrottle(config(), clock);

    @Test
    void blocksAnIpAfterTheLimitWithinTheWindow() {
        for (int i = 0; i < 3; i++) {
            assertFalse(throttle.blocked(Action.LOGIN, "ip"));
            throttle.record(Action.LOGIN, "ip");
        }
        assertTrue(throttle.blocked(Action.LOGIN, "ip"));
        assertFalse(throttle.blocked(Action.LOGIN, "other"), "per IP hash");
        assertFalse(throttle.blocked(Action.SECOND_FACTOR, "ip"), "per action");

        clock.advance(Duration.ofMinutes(10));
        assertFalse(throttle.blocked(Action.LOGIN, "ip"), "window expired");
        throttle.purge();
        assertEquals(0, throttle.size());
    }

    @Test
    void accountLockGrowsUpToTheMaximum() {
        assertEquals(Duration.ZERO, throttle.lockFor(3));
        assertEquals(Duration.ofSeconds(1), throttle.lockFor(4));
        assertEquals(Duration.ofSeconds(2), throttle.lockFor(5));
        assertEquals(Duration.ofSeconds(512), throttle.lockFor(13));
        assertEquals(Duration.ofMinutes(15), throttle.lockFor(14));
        assertEquals(Duration.ofMinutes(15), throttle.lockFor(1000));
    }

    private static NexuraConfig config() {
        return new SmallRyeConfigBuilder()
                .withMapping(NexuraConfig.class)
                .withSources(new PropertiesConfigSource(Map.of("nexura.auth.throttle.ip-limit", "3"), "test", 100))
                .build()
                .getConfigMapping(NexuraConfig.class);
    }

    static final class MutableClock extends Clock {

        private Instant now = Instant.parse("2026-10-26T12:00:00Z");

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
