package de.mwmrs.nexura.core.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.plugin.PluginExtensions.Extension;
import de.mwmrs.nexura.core.render.DocumentText;
import de.mwmrs.nexura.plugin.ContentAnalyzer;
import de.mwmrs.nexura.plugin.ContentSnapshot;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.jboss.logging.Logger;

/**
 * Recomputes the stored analyzer data (SPEC §12) of content that was saved while a plugin was
 * disabled, imported, or analyzed by an older analyzer version. Writes only {@code meta}, with
 * native SQL, so neither {@code version} nor {@code updated_at} change and editors see no conflict.
 * Runs in the background, in batches with a transaction each.
 */
@ApplicationScoped
public class PluginMeta {

    private static final Logger LOG = Logger.getLogger(PluginMeta.class);
    static final int BATCH = 100;

    private final PluginExtensions extensions;
    private final PluginContent content;
    private final EntityManager entityManager;
    private final ObjectMapper json;
    private final Event<SiteChanged> siteChanged;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofVirtual()
            .name("nexura-plugin-meta").factory());

    PluginMeta(PluginExtensions extensions, PluginContent content, EntityManager entityManager, ObjectMapper json,
            Event<SiteChanged> siteChanged) {
        this.siteChanged = siteChanged;
        this.extensions = extensions;
        this.content = content;
        this.entityManager = entityManager;
        this.json = json;
    }

    /** At startup: content without data of an enabled analyzer, or with data of another version. */
    public void backfillOutdated() {
        for (Extension<ContentAnalyzer> analyzer : extensions.analyzers()) {
            worker.submit(() -> run(analyzer, false));
        }
    }

    void enabled(@Observes(during = TransactionPhase.AFTER_SUCCESS) PluginsChanged event) {
        if (!event.justEnabled()) {
            return;
        }
        // Content saved while the plugin was disabled kept its old data, so recompute everything.
        extensions.allAnalyzers().stream()
                .filter(analyzer -> analyzer.plugin().id().equals(event.pluginId()))
                .forEach(analyzer -> worker.submit(() -> run(analyzer, true)));
    }

    /** Recomputes now; returns the number of content items updated. */
    public int backfill(String pluginId, boolean all) {
        return extensions.allAnalyzers().stream()
                .filter(analyzer -> analyzer.plugin().id().equals(pluginId))
                .mapToInt(analyzer -> backfill(analyzer, all))
                .sum();
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    private void run(Extension<ContentAnalyzer> analyzer, boolean all) {
        try {
            int count = backfill(analyzer, all);
            if (count > 0) {
                LOG.infof("Plugin %s: analyzed %d content items", analyzer.plugin().id(), count);
                // Pages cached meanwhile lack the new data; without a transaction the cache empties at once.
                siteChanged.fire(new SiteChanged("plugin " + analyzer.plugin().id() + " recomputed content data"));
            }
        } catch (RuntimeException e) {
            LOG.errorf(e, "Plugin %s: recomputing content data failed", analyzer.plugin().id());
        }
    }

    private int backfill(Extension<ContentAnalyzer> analyzer, boolean all) {
        long after = 0;
        int count = 0;
        while (!Thread.currentThread().isInterrupted() && extensions.enabled(analyzer.plugin())) {
            long from = after;
            List<Object[]> rows = QuarkusTransaction.requiringNew().call(() -> batch(analyzer, all, from));
            if (rows.isEmpty()) {
                break;
            }
            after = ((Number) rows.getLast()[0]).longValue();
            count += rows.size();
        }
        return count;
    }

    @SuppressWarnings("unchecked")
    private List<Object[]> batch(Extension<ContentAnalyzer> analyzer, boolean all, long after) {
        String id = analyzer.plugin().id();
        List<Object[]> rows = entityManager.createNativeQuery("SELECT id, type, title, excerpt, CAST(body AS text),"
                        + " body_legacy_html FROM content WHERE id > ?1 AND (?2 OR meta -> ?3 IS NULL"
                        + " OR (meta -> ?3 ->> 'v') IS DISTINCT FROM CAST(?4 AS text)) ORDER BY id LIMIT ?5")
                .setParameter(1, after)
                .setParameter(2, all)
                .setParameter(3, id)
                .setParameter(4, String.valueOf(analyzer.value().version()))
                .setParameter(5, BATCH)
                .getResultList();
        for (Object[] row : rows) {
            long contentId = ((Number) row[0]).longValue();
            ContentSnapshot snapshot = new ContentSnapshot(contentId, (String) row[1], (String) row[2],
                    (String) row[3], DocumentText.of(parse((String) row[4]), (String) row[5]));
            content.entry(analyzer, snapshot).ifPresent(entry -> entityManager.createNativeQuery(
                            "UPDATE content SET meta = jsonb_set(meta, ARRAY[?1], CAST(?2 AS jsonb)) WHERE id = ?3")
                    .setParameter(1, id)
                    .setParameter(2, entry.toString())
                    .setParameter(3, contentId)
                    .executeUpdate());
        }
        return rows;
    }

    private JsonNode parse(String body) {
        if (body == null) {
            return null;
        }
        try {
            return json.readTree(body);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
