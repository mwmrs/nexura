package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentFilter;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import de.mwmrs.nexura.core.term.TermService;
import de.mwmrs.nexura.core.view.ViewMapper;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** The newest posts the viewer may read, optionally from one category or tag and skipping the newest few. */
@ApplicationScoped
public class RecentPostsWidget implements WidgetType {

    private static final SettingsSchema SCHEMA = Schemas.parse("""
            {'type':'object','additionalProperties':false,'properties':{
              'title':{'type':'string','maxLength':100,'default':'Neueste Beiträge','title':'Überschrift'},
              'count':{'type':'integer','minimum':1,'maximum':24,'default':5,'title':'Anzahl'},
              'offset':{'type':'integer','minimum':0,'maximum':24,'default':0,'title':'Neueste überspringen'},
              'category':{'type':'string','maxLength':200,'title':'Kategorie (Slug)'},
              'tag':{'type':'string','maxLength':200,'title':'Schlagwort (Slug)'},
              'style':{'type':'string','enum':['list','cards','hero'],'default':'list','title':'Darstellung'}}}""");

    private final ContentService contentService;
    private final TermFilters termFilters;
    private final ViewMapper viewMapper;

    RecentPostsWidget(ContentService contentService, TermService termService, ViewMapper viewMapper) {
        this.contentService = contentService;
        this.termFilters = new TermFilters(termService);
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
        Optional<ContentFilter> filter = termFilters.from(settings);
        if (filter.isEmpty()) {
            return Optional.empty();
        }
        List<Content> posts = contentService.recentPosts(context.viewer(), filter.get(),
                (Integer) settings.get("offset"), (Integer) settings.get("count"));
        return posts.isEmpty() ? Optional.empty() : Optional.of(viewMapper.summaries(posts, context.site()));
    }
}
