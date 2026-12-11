package de.mwmrs.nexura.plugins.liveblog;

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
     * @param lastSeq the liveblog's newest change number
     */
    record Changes(List<LiveblogRepository.Change> items, boolean closed, long lastSeq) {
    }

    private final LiveblogRepository repository;

    LiveblogChanges(LiveblogRepository repository) {
        this.repository = repository;
    }

    @Transactional
    Changes since(long contentId, long afterSeq) {
        LiveblogRepository.Blog blog = repository.blog(contentId).orElse(null);
        if (blog == null) {
            return new Changes(List.of(), false, 0);
        }
        List<LiveblogRepository.Change> items = afterSeq >= blog.lastSeq() ? List.of()
                : repository.changes(contentId, afterSeq);
        return new Changes(items, blog.closed(), blog.lastSeq());
    }
}
