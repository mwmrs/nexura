package de.mwmrs.nexura.app.content;

import de.mwmrs.nexura.core.admin.MediaUploads;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

/** Discards unfinished uploads in parts that nobody continues (SPEC §11). */
@ApplicationScoped
public class UploadCleanup {

    private static final Logger LOG = Logger.getLogger(UploadCleanup.class);

    private final MediaUploads uploads;

    UploadCleanup(MediaUploads uploads) {
        this.uploads = uploads;
    }

    @Scheduled(every = "10m", delayed = "2m", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void purge() {
        int removed = uploads.purge();
        if (removed > 0) {
            LOG.infof("Removed %d old upload(s)", removed);
        }
    }
}
