package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.schema.SettingsSchema;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A widget type (SPEC §10.6): supplies the data for the partial {@code widgets/<id>.html} and
 * declares its settings as a schema. Content is loaded only through services that apply the
 * viewer's permissions. Built-in types implement this; plugins implement
 * {@link de.mwmrs.nexura.plugin.widget.WidgetType}, which {@link WidgetTypes} adapts.
 */
public interface WidgetType {

    /** Type name, also the partial name, e.g. {@code recent-posts}. */
    String id();

    SettingsSchema settingsSchema();

    /** Name of the data object in the partial (e.g. {@code posts}), or null if the type has none. */
    String dataName();

    /**
     * Data for one instance. Empty hides the instance, e.g. a post list without readable posts.
     *
     * @param settings settings validated against {@link #settingsSchema()}, defaults applied
     */
    Optional<Object> data(WidgetContext context, Map<String, Object> settings);

    /** Checks settings that depend on the theme, e.g. a menu location. */
    default List<String> checkAgainstTheme(Map<String, Object> settings, Set<String> menuLocations) {
        return List.of();
    }
}
