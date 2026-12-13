package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentFilter;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import de.mwmrs.nexura.core.term.TermService;
import de.mwmrs.nexura.core.view.ViewMapper;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The newest posts the viewer may read, optionally from one category or tag, with certain formats or
 * up to a maximum age, skipping the newest few or the posts other {@code unique} widgets have already shown. Besides the built-in styles a
 * theme may declare its own ({@code widgetStyles}) and implement them in its partial.
 */
@ApplicationScoped
public class RecentPostsWidget implements WidgetType {

    private static final SettingsSchema SCHEMA = Schemas.parse("""
            {'type':'object','additionalProperties':false,'properties':{
              'title':{'type':'string','maxLength':100,'default':'Neueste Beiträge','title':'Überschrift'},
              'count':{'type':'integer','minimum':1,'maximum':24,'default':5,'title':'Anzahl'},
              'offset':{'type':'integer','minimum':0,'maximum':24,'default':0,'title':'Neueste überspringen'},
              'category':{'type':'string','maxLength':200,'title':'Kategorie (Slug)'},
              'tag':{'type':'string','maxLength':200,'title':'Schlagwort (Slug)'},
              'format':{'type':'string','maxLength':200,'title':'Formate (Codes, durch Komma getrennt)'},
              'maxAgeHours':{'type':'integer','minimum':0,'maximum':8760,'default':0,'title':'Höchstalter in Stunden (0: unbegrenzt)'},
              'style':{'type':'string','maxLength':40,'default':'list','title':'Darstellung'},
              'moreLink':{'type':'boolean','default':false,'title':'Link zum Archiv der Kategorie bzw. des Schlagworts'},
              'unique':{'type':'boolean','default':false,'title':'Keine Beiträge, die schon weiter oben stehen'}}}""");

    /** Styles the default partial implements; a theme's own partial must handle them too. */
    static final Set<String> STYLES = Set.of("list", "cards", "hero");

    private final ContentService contentService;
    private final PostFilters postFilters;
    private final ViewMapper viewMapper;

    RecentPostsWidget(ContentService contentService, TermService termService, ViewMapper viewMapper,
            Clock clock) {
        this.contentService = contentService;
        this.postFilters = new PostFilters(termService, clock);
        this.viewMapper = viewMapper;
    }

    @Override
    public String id() {
        return "recent-posts";
    }

    @Override
    public SettingsSchema settingsSchema() {
        return SCHEMA;
    }

    @Override
    public String dataName() {
        return "posts";
    }

    @Override
    public Optional<Object> data(WidgetContext context, Map<String, Object> settings) {
        Optional<ContentFilter> filter = postFilters.from(settings);
        if (filter.isEmpty()) {
            return Optional.empty();
        }
        boolean unique = (Boolean) settings.get("unique");
        List<Content> posts = contentService.recentPosts(context.viewer(),
                unique ? filter.get().excluding(context.shown().ids()) : filter.get(),
                (Integer) settings.get("offset"), (Integer) settings.get("count"));
        if (unique) {
            context.shown().add(posts.stream().map(post -> post.id).toList());
        }
        return posts.isEmpty() ? Optional.empty() : Optional.of(viewMapper.summaries(posts, context.site()));
    }

    @Override
    public List<String> checkAgainstTheme(Map<String, Object> settings, ThemeFacts theme) {
        List<String> errors = new ArrayList<>(theme.checkStyle(id(), STYLES, settings));
        errors.addAll(PostFilters.checkFormats(settings));
        return errors;
    }

    @Override
    public Set<String> settingsFromTheme() {
        return Set.of("title", "category", "tag");
    }

    @Override
    public Optional<String> moreUrl(Map<String, Object> settings) {
        return Boolean.TRUE.equals(settings.get("moreLink")) ? postFilters.archiveUrl(settings) : Optional.empty();
    }
}
