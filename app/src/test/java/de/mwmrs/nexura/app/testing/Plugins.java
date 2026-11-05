package de.mwmrs.nexura.app.testing;

import de.mwmrs.nexura.core.plugin.PluginsChanged;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;

/** Changes plugin states behind the application's back and reloads them, as the admin would. */
@ApplicationScoped
public class Plugins {

    private final EntityManager entityManager;
    private final Event<PluginsChanged> changed;

    Plugins(EntityManager entityManager, Event<PluginsChanged> changed) {
        this.entityManager = entityManager;
        this.changed = changed;
    }

    public void enabled(String id, boolean enabled) {
        update(id, "enabled = " + enabled);
    }

    /** {@code json}: the stored settings, e.g. {@code {"wordsPerMinute": 500}}. */
    public void settings(String id, String json) {
        update(id, "settings = CAST('" + json.replace("'", "''") + "' AS jsonb)");
    }

    /** Back to the defaults: enabled, no settings. */
    public void reset(String id) {
        update(id, "enabled = true, settings = '{}'::jsonb");
    }

    private void update(String id, String assignment) {
        QuarkusTransaction.requiringNew().run(() -> entityManager
                .createNativeQuery("UPDATE plugin SET " + assignment + ", version = version + 1 WHERE id = ?1")
                .setParameter(1, id)
                .executeUpdate());
        // Without a transaction the after-commit observers run at once.
        changed.fire(new PluginsChanged(id, false));
    }
}
