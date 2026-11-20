package de.mwmrs.nexura.core.importing;

import com.fasterxml.jackson.databind.JsonNode;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.setting.Setting;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import java.util.Set;

/**
 * Writes imported site settings (SPEC §16.2, step 7) without an acting user. Only the keys the
 * importer maps are accepted. Must run in a transaction.
 */
@ApplicationScoped
public class ImportedSettings {

    static final Set<String> KEYS = Set.of("site.title", "site.tagline", "site.timezone",
            "reading.posts_per_page", "reading.front_page_public", "permalink.post_pattern");

    private final EntityManager entityManager;
    private final Event<SiteChanged> siteChanged;

    ImportedSettings(EntityManager entityManager, Event<SiteChanged> siteChanged) {
        this.entityManager = entityManager;
        this.siteChanged = siteChanged;
    }

    /** Sets one setting; returns false if it already had this value. */
    public boolean put(String key, JsonNode value) {
        if (!KEYS.contains(key) || value == null) {
            throw new IllegalArgumentException("not an importable setting: " + key);
        }
        Setting setting = entityManager.find(Setting.class, key);
        if (setting != null && value.equals(setting.value)) {
            return false;
        }
        if (setting == null) {
            setting = new Setting();
            setting.key = key;
            setting.value = value;
            entityManager.persist(setting);
        } else {
            setting.value = value;
            setting.updatedBy = null;
        }
        siteChanged.fire(new SiteChanged("setting imported"));
        return true;
    }
}
