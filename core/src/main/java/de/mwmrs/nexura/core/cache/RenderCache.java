package de.mwmrs.nexura.core.cache;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.jboss.logging.Logger;

/**
 * Server-side cache of public pages rendered for anonymous visitors (SPEC §8.3). Only the caller
 * decides what may be stored; it must only store what every anonymous visitor would get.
 *
 * <p>Every {@link SiteChanged} empties the whole cache after its transaction has committed. A
 * caller takes the {@link #generation()} <em>before</em> rendering and passes it to
 * {@link #store}; a page rendered while a change was committed is then dropped instead of being
 * kept with stale data. Entries are bounded by count, estimated size and lifetime (least recently
 * used first); the lifetime only matters for changes made outside the application, such as the
 * importer or manual SQL.
 *
 * <p>The cache lives in one process. With several instances, each one only learns about its own
 * changes.
 */
@ApplicationScoped
public class RenderCache {

    private static final Logger LOG = Logger.getLogger(RenderCache.class);

    private final boolean enabled;
    private final int maxEntries;
    private final long maxBytes;
    private final Duration ttl;
    private final Clock clock;
    private final AtomicLong generation = new AtomicLong();
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>(64, 0.75f, true);
    private long bytes;

    @Inject
    RenderCache(NexuraConfig config, Clock clock) {
        this(config.site().cache().render().enabled() && !config.themes().devMode(),
                config.site().cache().render().maxEntries(), config.site().cache().render().maxBytes(),
                Duration.ofSeconds(config.site().cache().render().ttl()), clock);
    }

    RenderCache(boolean enabled, int maxEntries, long maxBytes, Duration ttl, Clock clock) {
        this.enabled = enabled && maxEntries > 0 && maxBytes > 0 && ttl.isPositive();
        this.maxEntries = maxEntries;
        this.maxBytes = maxBytes;
        this.ttl = ttl;
        this.clock = clock;
    }

    /** To be read before rendering and handed to {@link #store}. */
    public long generation() {
        return generation.get();
    }

    public Optional<CachedPage> lookup(String key) {
        if (!enabled) {
            return Optional.empty();
        }
        synchronized (entries) {
            Entry entry = entries.get(key);
            if (entry == null) {
                return Optional.empty();
            }
            if (entry.generation != generation.get() || !clock.instant().isBefore(entry.expires)) {
                remove(key);
                return Optional.empty();
            }
            return Optional.of(entry.page);
        }
    }

    /** Stores the page unless the cache was emptied since {@code generation} was read. */
    public void store(String key, long generation, CachedPage page) {
        if (!enabled || page.weight() > maxBytes) {
            return;
        }
        synchronized (entries) {
            if (generation != this.generation.get()) {
                return;
            }
            remove(key);
            entries.put(key, new Entry(generation, clock.instant().plus(ttl), page));
            bytes += page.weight();
            Iterator<Map.Entry<String, Entry>> eldest = entries.entrySet().iterator();
            while ((entries.size() > maxEntries || bytes > maxBytes) && eldest.hasNext()) {
                bytes -= eldest.next().getValue().page.weight();
                eldest.remove();
            }
        }
    }

    public void invalidateAll() {
        synchronized (entries) {
            generation.incrementAndGet();
            entries.clear();
            bytes = 0;
        }
    }

    void onChange(@Observes(during = TransactionPhase.AFTER_SUCCESS) SiteChanged change) {
        invalidateAll();
        LOG.debugf("Render cache emptied: %s", change.reason());
    }

    int size() {
        synchronized (entries) {
            return entries.size();
        }
    }

    private void remove(String key) {
        Entry old = entries.remove(key);
        if (old != null) {
            bytes -= old.page.weight();
        }
    }

    private record Entry(long generation, Instant expires, CachedPage page) {
    }
}
