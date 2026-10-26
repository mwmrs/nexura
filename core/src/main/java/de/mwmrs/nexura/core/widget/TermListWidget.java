package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.schema.SettingsSchema;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.TermService;
import de.mwmrs.nexura.core.view.TermView;
import de.mwmrs.nexura.core.view.ViewMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Categories or tags with posts the viewer may read; counters count only those (SPEC §6.3). */
abstract class TermListWidget implements WidgetType {

    private static final SettingsSchema SCHEMA = Schemas.parse("""
            {'type':'object','additionalProperties':false,'properties':{
              'title':{'type':'string','maxLength':100,'title':'Überschrift'},
              'showCount':{'type':'boolean','default':true,'title':'Anzahl anzeigen'}}}""");

    private final TermService termService;
    private final Taxonomy taxonomy;

    TermListWidget(TermService termService, Taxonomy taxonomy) {
        this.termService = termService;
        this.taxonomy = taxonomy;
    }

    @Override
    public SettingsSchema settingsSchema() {
        return SCHEMA;
    }

    @Override
    public String dataName() {
        return "terms";
    }

    @Override
    public Optional<Object> data(WidgetContext context, Map<String, Object> settings) {
        List<TermView> terms = termService.withReadableCounts(context.viewer(), taxonomy).stream()
                .map(count -> ViewMapper.term(count.term(), count.count()))
                .toList();
        return terms.isEmpty() ? Optional.empty() : Optional.of(terms);
    }
}
