package de.mwmrs.nexura.app.testing;

import de.mwmrs.nexura.core.theme.ThemesChanged;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;

/** Switches the active theme behind the application's back and reloads it, as the admin would. */
@ApplicationScoped
public class Themes {

    private final EntityManager entityManager;
    private final Event<ThemesChanged> changed;

    Themes(EntityManager entityManager, Event<ThemesChanged> changed) {
        this.entityManager = entityManager;
        this.changed = changed;
    }

    public void activate(String name) {
        QuarkusTransaction.requiringNew().run(() -> entityManager
                .createNativeQuery("INSERT INTO setting (key, value) VALUES ('theme.active', CAST(?1 AS jsonb))"
                        + " ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value")
                .setParameter(1, "\"" + name + "\"")
                .executeUpdate());
        // Without a transaction the after-commit observers run at once.
        changed.fire(new ThemesChanged(name));
    }

    /** Saves settings of a theme, as JSON, and activates it with them. */
    public void activate(String name, String settings) {
        QuarkusTransaction.requiringNew().run(() -> entityManager
                .createNativeQuery("INSERT INTO theme (name, settings) VALUES (?1, CAST(?2 AS jsonb))"
                        + " ON CONFLICT (name) DO UPDATE SET settings = EXCLUDED.settings")
                .setParameter(1, name)
                .setParameter(2, settings)
                .executeUpdate());
        activate(name);
    }

    /** Back to the default theme without saved settings. */
    public void reset() {
        QuarkusTransaction.requiringNew().run(() -> entityManager.createNativeQuery("DELETE FROM theme")
                .executeUpdate());
        activate("default");
    }
}
