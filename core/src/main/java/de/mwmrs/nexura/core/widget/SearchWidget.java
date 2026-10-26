package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.schema.SettingsSchema;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;
import java.util.Optional;

/** Search form pointing to {@code /search}; the search itself follows in M6. */
@ApplicationScoped
public class SearchWidget implements WidgetType {

    private static final SettingsSchema SCHEMA = Schemas.parse("""
            {'type':'object','additionalProperties':false,'properties':{
              'label':{'type':'string','maxLength':60,'default':'Suche','title':'Beschriftung'}}}""");

    @Override
    public String id() {
        return "search";
    }

    @Override
    public SettingsSchema settingsSchema() {
        return SCHEMA;
    }

    @Override
    public String dataName() {
        return null;
    }

    @Override
    public Optional<Object> data(WidgetContext context, Map<String, Object> settings) {
        return Optional.of(Boolean.TRUE);
    }
}
