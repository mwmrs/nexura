package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.PageContext;
import de.mwmrs.nexura.plugin.PluginSettings;
import de.mwmrs.nexura.plugin.TemplateDataContributor;
import de.mwmrs.nexura.plugin.content.ContentAccess;
import de.mwmrs.nexura.plugin.content.ContentInfo;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Template data {@code liveblog} for single posts with the format {@code liveblog} that the visitor
 * may read. For guests it depends on the page alone, so their pages can be cached; every change of
 * a liveblog reports to {@code SiteCache}. Signed-in visitors also get the stream of an open
 * liveblog. Not in previews.
 */
@ApplicationScoped
public class LiveblogData implements TemplateDataContributor {

    private final ContentAccess contents;
    private final EntryViews views;
    private final LiveblogRepository repository;
    private final PluginSettings pluginSettings;

    LiveblogData(ContentAccess contents, EntryViews views, LiveblogRepository repository,
            PluginSettings pluginSettings) {
        this.contents = contents;
        this.views = views;
        this.repository = repository;
        this.pluginSettings = pluginSettings;
    }

    @Override
    public Map<String, Object> contribute(PageContext page) {
        if (page.content() == null || page.content().id() == null || page.path().startsWith("/preview/")) {
            return Map.of();
        }
        Optional<ContentInfo> found = contents.readable(page.content().id())
                .filter(content -> "post".equals(content.type()) && Liveblog.FORMAT.equals(content.format()));
        if (found.isEmpty()) {
            return Map.of();
        }
        long contentId = found.get().id();
        Optional<LiveblogRepository.Blog> blog = repository.blog(contentId);
        boolean closed = blog.map(LiveblogRepository.Blog::closed).orElse(false);
        Liveblog.Settings settings = Liveblog.Settings.of(pluginSettings);
        List<EntryView> entries = repository.entries(contentId, LiveblogRepository.LIMIT).stream()
                .map(entry -> views.of(entry, settings))
                .toList();
        // signed-in visitors only: their pages are never cached, and the stream needs a session
        StreamView stream = closed || !page.viewer().signedIn() ? null
                : new StreamView(Liveblog.STREAMS + "/" + contentId,
                        blog.map(LiveblogRepository.Blog::lastSeq).orElse(0L));
        return Map.of("liveblog",
                new LiveblogView(closed, entries.size(), views.highlights(contentId, settings), entries, stream));
    }
}
