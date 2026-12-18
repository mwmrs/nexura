package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.PluginSettings;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.util.List;

/**
 * Reads what changed in a liveblog for the streams, in a transaction of its own: the hub calls it
 * after the commit of a change and when a stream opens.
 */
@ApplicationScoped
class LiveblogChanges {

    /**
     * @param items   changes after the requested number, oldest first
     * @param closed  whether the liveblog is closed now
     * @param lastSeq    the liveblog's newest change number
     * @param highlights "Das Wichtigste in Kürze" as it is now; empty when nothing changed
     */
    record Changes(List<LiveblogRepository.Change> items, boolean closed, long lastSeq,
            List<HighlightView> highlights) {
    }

    private final LiveblogRepository repository;
    private final EntryViews views;
    private final PluginSettings pluginSettings;

    LiveblogChanges(LiveblogRepository repository, EntryViews views, PluginSettings pluginSettings) {
        this.repository = repository;
        this.views = views;
        this.pluginSettings = pluginSettings;
    }

    @Transactional
    Changes since(long contentId, long afterSeq) {
        LiveblogRepository.Blog blog = repository.blog(contentId).orElse(null);
        if (blog == null) {
            return new Changes(List.of(), false, 0, List.of());
        }
        List<LiveblogRepository.Change> items = afterSeq >= blog.lastSeq() ? List.of()
                : repository.changes(contentId, afterSeq);
        List<HighlightView> highlights = items.isEmpty() ? List.of()
                : views.highlights(contentId, Liveblog.Settings.of(pluginSettings));
        return new Changes(items, blog.closed(), blog.lastSeq(), highlights);
    }
}
