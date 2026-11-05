package de.mwmrs.nexura.core.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RenderCacheTest {

    private final MutableClock clock = new MutableClock();

    @Test
    void returnsWhatWasStored() {
        RenderCache cache = cache(10, 1_000_000);
        CachedPage page = CachedPage.of("<p>a</p>", "text/html");
        cache.store("a", cache.generation(), page);

        assertEquals(page, cache.lookup("a").orElseThrow());
        assertTrue(cache.lookup("b").isEmpty());
    }

    @Test
    void invalidationEmptiesEverything() {
        RenderCache cache = cache(10, 1_000_000);
        cache.store("a", cache.generation(), CachedPage.of("a", "text/html"));
        cache.store("b", cache.generation(), CachedPage.of("b", "text/html"));

        cache.onChange(new SiteChanged("test"));

        assertTrue(cache.lookup("a").isEmpty());
        assertTrue(cache.lookup("b").isEmpty());
        assertEquals(0, cache.size());
    }

    @Test
    void dropsPagesRenderedBeforeAnInvalidation() {
        RenderCache cache = cache(10, 1_000_000);
        long before = cache.generation();
        cache.invalidateAll(); // a change committed while the page was being rendered

        cache.store("a", before, CachedPage.of("stale", "text/html"));

        assertTrue(cache.lookup("a").isEmpty());
        cache.store("a", cache.generation(), CachedPage.of("fresh", "text/html"));
        assertEquals("fresh", cache.lookup("a").orElseThrow().body());
    }

    @Test
    void evictsLeastRecentlyUsedBeyondMaxEntries() {
        RenderCache cache = cache(2, 1_000_000);
        cache.store("a", cache.generation(), CachedPage.of("a", "text/html"));
        cache.store("b", cache.generation(), CachedPage.of("b", "text/html"));
        cache.lookup("a");
        cache.store("c", cache.generation(), CachedPage.of("c", "text/html"));

        assertTrue(cache.lookup("a").isPresent());
        assertTrue(cache.lookup("b").isEmpty());
        assertTrue(cache.lookup("c").isPresent());
    }

    @Test
    void evictsBeyondMaxBytesAndSkipsOversizedPages() {
        RenderCache cache = cache(100, 40); // two bytes per character: 20 characters
        cache.store("a", cache.generation(), CachedPage.of("x".repeat(10), "text/html"));
        cache.store("b", cache.generation(), CachedPage.of("y".repeat(10), "text/html"));
        cache.store("c", cache.generation(), CachedPage.of("z".repeat(10), "text/html"));

        assertTrue(cache.lookup("a").isEmpty());
        assertTrue(cache.lookup("b").isPresent());
        assertTrue(cache.lookup("c").isPresent());

        cache.store("big", cache.generation(), CachedPage.of("w".repeat(21), "text/html"));
        assertTrue(cache.lookup("big").isEmpty());
        assertTrue(cache.lookup("c").isPresent());
    }

    @Test
    void replacingAnEntryKeepsTheSizeAccount() {
        RenderCache cache = cache(100, 40);
        for (int i = 0; i < 10; i++) {
            cache.store("a", cache.generation(), CachedPage.of("x".repeat(15), "text/html"));
        }
        cache.store("b", cache.generation(), CachedPage.of("y".repeat(5), "text/html"));

        assertTrue(cache.lookup("a").isPresent());
        assertTrue(cache.lookup("b").isPresent());
    }

    @Test
    void entriesExpire() {
        RenderCache cache = cache(10, 1_000_000);
        cache.store("a", cache.generation(), CachedPage.of("a", "text/html"));

        clock.advance(Duration.ofSeconds(299));
        assertTrue(cache.lookup("a").isPresent());
        clock.advance(Duration.ofSeconds(1));
        assertTrue(cache.lookup("a").isEmpty());
        assertEquals(0, cache.size());
    }

    @Test
    void disabledCacheStoresNothing() {
        RenderCache cache = new RenderCache(false, 10, 1_000_000, Duration.ofSeconds(300), clock);
        cache.store("a", cache.generation(), CachedPage.of("a", "text/html"));

        assertFalse(cache.lookup("a").isPresent());
    }

    @Test
    void etagDependsOnTheBody() {
        assertEquals(CachedPage.of("a", "text/html").etag(), CachedPage.of("a", "text/plain").etag());
        assertFalse(CachedPage.of("a", "text/html").etag().equals(CachedPage.of("b", "text/html").etag()));
        assertEquals(22, CachedPage.of("a", "text/html").etag().length());
    }

    private RenderCache cache(int maxEntries, long maxBytes) {
        return new RenderCache(true, maxEntries, maxBytes, Duration.ofSeconds(300), clock);
    }

    private static final class MutableClock extends Clock {

        private Instant now = Instant.parse("2026-11-05T10:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
