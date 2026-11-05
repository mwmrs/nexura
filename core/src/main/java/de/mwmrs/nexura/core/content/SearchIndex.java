package de.mwmrs.nexura.core.content;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import java.util.Locale;
import org.jboss.logging.Logger;

/**
 * Keeps the full-text index in the language of {@code site.locale} (SPEC §8.1). A database
 * trigger updates the vector of every saved item; this rebuilds all vectors when the text search
 * configuration changes. Run at startup and after a change of {@code site.locale}.
 */
@ApplicationScoped
public class SearchIndex {

    private static final Logger LOG = Logger.getLogger(SearchIndex.class);

    private final EntityManager entityManager;

    SearchIndex(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /**
     * The PostgreSQL configuration name for a locale, e.g. {@code german} for {@code de-DE}:
     * the English name of the language. Whether PostgreSQL has it is checked by {@link #sync}.
     */
    public static String configFor(Locale locale) {
        String name = locale.getDisplayLanguage(Locale.ENGLISH).toLowerCase(Locale.ROOT);
        // "Norwegian Bokmål" and the like: the first word names the stemmer.
        int space = name.indexOf(' ');
        name = space < 0 ? name : name.substring(0, space);
        return name.matches("[a-z]+") ? name : "simple";
    }

    /** Sets the configuration for the locale and rebuilds the index if it changed. */
    @Transactional
    public void sync(Locale locale) {
        String wanted = configFor(locale);
        boolean known = ((Number) entityManager.createNativeQuery(
                        "SELECT count(*) FROM pg_catalog.pg_ts_config WHERE cfgname = ?1")
                .setParameter(1, wanted)
                .getSingleResult()).longValue() > 0;
        if (!known) {
            LOG.infof("No text search configuration for %s, searching without stemming", locale.toLanguageTag());
            wanted = "simple";
        }
        String current = (String) entityManager.createNativeQuery("SELECT config FROM search_config FOR UPDATE")
                .getSingleResult();
        boolean complete = (Boolean) entityManager.createNativeQuery(
                        "SELECT NOT EXISTS (SELECT 1 FROM content c WHERE NOT EXISTS"
                                + " (SELECT 1 FROM content_search s WHERE s.content_id = c.id))")
                .getSingleResult();
        if (current.equals(wanted) && complete) {
            return;
        }
        entityManager.createNativeQuery("UPDATE search_config SET config = ?1").setParameter(1, wanted).executeUpdate();
        int rows = entityManager.createNativeQuery("""
                        INSERT INTO content_search (content_id, vector)
                        SELECT id, content_search_vector(search_config(), title, excerpt, body, body_legacy_html)
                        FROM content
                        ON CONFLICT (content_id) DO UPDATE SET vector = EXCLUDED.vector""")
                .executeUpdate();
        LOG.infof("Rebuilt the search index (%s) for %d items", wanted, rows);
    }
}
