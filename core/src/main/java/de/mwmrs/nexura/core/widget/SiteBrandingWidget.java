package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.schema.SettingsSchema;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;
import java.util.Optional;

/** Site title and tagline (the partial reads them from {@code site}). Logo follows with media in M4. */
@ApplicationScoped
public class SiteBrandingWidget implements WidgetType {

    private static final SettingsSchema SCHEMA = Schemas.parse("""
            {'type':'object','additionalProperties':false,'properties':{
              'showTagline':{'type':'boolean','default':true,'title':'Untertitel anzeigen'}}}""");

    @Override
    public String id() {
        return "site-branding";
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
