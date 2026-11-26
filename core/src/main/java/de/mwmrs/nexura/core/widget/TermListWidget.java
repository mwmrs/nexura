package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.schema.SettingsSchema;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.TermRanking;
import de.mwmrs.nexura.core.term.TermService;
import de.mwmrs.nexura.core.view.TermView;
import de.mwmrs.nexura.core.view.ViewMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Categories or tags with posts the viewer may read; counters count only those (SPEC §6.3).
 * Optionally only the heaviest few, weighted by how many recent posts use them, as a cloud with
 * size levels (SPEC §10.6, {@link TermRanking}).
 */
abstract class TermListWidget implements WidgetType {

    private static final SettingsSchema SCHEMA = Schemas.parse("""
            {'type':'object','additionalProperties':false,'properties':{
              'title':{'type':'string','maxLength':100,'title':'Überschrift'},
              'showCount':{'type':'boolean','default':true,'title':'Anzahl anzeigen'},
              'limit':{'type':'integer','minimum':0,'maximum':200,'default':0,'title':'Höchstens so viele (0 = alle)'},
              'days':{'type':'integer','minimum':0,'maximum':3650,'default':0,
                'title':'Nur Beiträge der letzten Tage zählen (0 = alle)'},
              'halfLife':{'type':'integer','minimum':0,'maximum':3650,'default':0,
                'title':'Halbwertszeit in Tagen: ältere Beiträge zählen weniger (0 = alle gleich)'},
              'order':{'type':'string','enum':['name','weight'],'default':'name','title':'Reihenfolge'},
              'style':{'type':'string','maxLength':40,'default':'list','title':'Darstellung'}}}""");

    /** Styles the default partials implement. */
    static final Set<String> STYLES = Set.of("list", "cloud");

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
        List<TermView> terms = TermRanking.select(
                        termService.scored(context.viewer(), taxonomy, (Integer) settings.get("days"),
                                (Integer) settings.get("halfLife")),
                        (Integer) settings.get("limit"), "weight".equals(settings.get("order")))
                .stream()
                .map(ranked -> ViewMapper.term(ranked.term(), ranked.count(), ranked.level()))
                .toList();
        return terms.isEmpty() ? Optional.empty() : Optional.of(terms);
    }

    @Override
    public List<String> checkAgainstTheme(Map<String, Object> settings, ThemeFacts theme) {
        return theme.checkStyle(id(), STYLES, settings);
    }
}
