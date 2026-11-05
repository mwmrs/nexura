package de.mwmrs.nexura.plugins.fixture;

import de.mwmrs.nexura.plugin.ForPlugin;
import de.mwmrs.nexura.plugin.event.ContentPublished;
import de.mwmrs.nexura.plugin.event.ContentSaved;
import de.mwmrs.nexura.plugin.event.ContentTrashed;
import de.mwmrs.nexura.plugin.event.MediaUploaded;
import de.mwmrs.nexura.plugin.event.UserCreated;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Records every event it receives; {@link #failing} makes it throw. */
@ApplicationScoped
public class FixtureObserver {

    public static final List<Object> RECEIVED = new CopyOnWriteArrayList<>();
    public static volatile boolean failing;

    void saved(@Observes(during = TransactionPhase.AFTER_SUCCESS) @ForPlugin("fixture") ContentSaved event) {
        record(event);
    }

    void published(@Observes(during = TransactionPhase.AFTER_SUCCESS) @ForPlugin("fixture") ContentPublished event) {
        record(event);
    }

    void trashed(@Observes(during = TransactionPhase.AFTER_SUCCESS) @ForPlugin("fixture") ContentTrashed event) {
        record(event);
    }

    void uploaded(@Observes(during = TransactionPhase.AFTER_SUCCESS) @ForPlugin("fixture") MediaUploaded event) {
        record(event);
    }

    void created(@Observes(during = TransactionPhase.AFTER_SUCCESS) @ForPlugin("fixture") UserCreated event) {
        record(event);
    }

    private static void record(Object event) {
        RECEIVED.add(event);
        if (failing) {
            throw new IllegalStateException("fixture observer fails on purpose");
        }
    }
}
