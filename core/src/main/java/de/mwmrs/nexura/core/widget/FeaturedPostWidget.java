package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentFilter;
import de.mwmrs.nexura.core.content.ContentLookup;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import de.mwmrs.nexura.core.term.TermService;
import de.mwmrs.nexura.core.view.ViewMapper;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A lead post: the chosen post if the viewer may read it, otherwise the newest readable post
 * (optionally from one category or tag). With {@code unique}, posts other {@code unique} widgets
 * have already shown are skipped, and the lead post is not repeated further down.
 */
@ApplicationScoped
public class FeaturedPostWidget implements WidgetType {

    private static final SettingsSchema SCHEMA = Schemas.parse("""
            {'type':'object','additionalProperties':false,'properties':{
              'post':{'type':'string','maxLength':200,'title':'Beitrag (Slug)'},
              'category':{'type':'string','maxLength':200,'title':'Kategorie (Slug)'},
              'tag':{'type':'string','maxLength':200,'title':'Schlagwort (Slug)'},
              'unique':{'type':'boolean','default':false,'title':'Keine Beiträge, die schon weiter oben stehen'}}}""");

    private final ContentService contentService;
    private final TermFilters termFilters;
    private final ViewMapper viewMapper;

    FeaturedPostWidget(ContentService contentService, TermService termService, ViewMapper viewMapper) {
        this.contentService = contentService;
        this.termFilters = new TermFilters(termService);
        this.viewMapper = viewMapper;
    }

    @Override
    public String id() {
        return "featured-post";
    }

    @Override
    public SettingsSchema settingsSchema() {
        return SCHEMA;
    }

    @Override
    public String dataName() {
        return "post";
    }

    @Override
    public Optional<Object> data(WidgetContext context, Map<String, Object> settings) {
        boolean unique = (Boolean) settings.get("unique");
        Optional<Content> post = Optional.empty();
        if (settings.get("post") instanceof String slug
                && contentService.findPost(context.viewer(), slug) instanceof ContentLookup.Found found
                && !(unique && context.shown().ids().contains(found.content().id))) {
            post = Optional.of(found.content());
        }
        if (post.isEmpty()) {
            Optional<ContentFilter> filter = termFilters.from(settings)
                    .map(f -> unique ? f.excluding(context.shown().ids()) : f);
            post = filter.flatMap(f -> contentService.latestPost(context.viewer(), f));
        }
        if (unique) {
            post.ifPresent(p -> context.shown().add(List.of(p.id)));
        }
        return post.map(p -> viewMapper.summaries(List.of(p), context.site()).getFirst());
    }
}
