package de.mwmrs.nexura.plugin.widget;

import java.util.Map;
import java.util.Optional;

/**
 * A widget type of a plugin (SPEC §10.6, §12): supplies the data for the partial
 * {@code widgets/<id>.html}, which the plugin ships as
 * {@code nexura/plugins/<plugin id>/widgets/<id>.html} and themes may override. The ID is the
 * plugin ID or starts with it and a hyphen. Content is loaded only through services that apply
 * the viewer's permissions. While the plugin is disabled, its widgets are hidden.
 */
public interface WidgetType {

    String id();

    /**
     * The settings as JSON Schema subset: an object with flat {@code boolean}, {@code integer}
     * and {@code string} properties ({@code default}, {@code minimum}, {@code maximum},
     * {@code enum}, {@code maxLength}, {@code required}, {@code title}, {@code description}).
     */
    default String settingsSchema() {
        return "{\"type\": \"object\", \"properties\": {}, \"additionalProperties\": false}";
    }

    /** Name of the data object in the partial, or null if the type has none. */
    String dataName();

    /**
     * Data for one instance. Empty hides the instance.
     *
     * @param settings validated against {@link #settingsSchema()}, defaults applied
     */
    Optional<Object> data(WidgetRequest request, Map<String, Object> settings);
}
