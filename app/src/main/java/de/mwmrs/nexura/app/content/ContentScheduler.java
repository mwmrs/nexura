package de.mwmrs.nexura.app.content;

import de.mwmrs.nexura.core.editing.ContentEditor;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

/** Publishes scheduled content once its time has come, every minute (SPEC §5.4). */
@ApplicationScoped
public class ContentScheduler {

    private static final Logger LOG = Logger.getLogger(ContentScheduler.class);

    private final ContentEditor editor;

    ContentScheduler(ContentEditor editor) {
        this.editor = editor;
    }

    @Scheduled(every = "1m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void publishDue() {
        int published = editor.publishDue();
        if (published > 0) {
            LOG.infof("Published %d scheduled item(s)", published);
        }
    }
}
