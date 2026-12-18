package de.mwmrs.nexura.plugins.liveblog;

import io.quarkus.qute.Engine;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;

/**
 * Renders the partials {@code liveblog-entry} and {@code liveblog-highlights} for the live stream,
 * as the active theme has them (or the plugin's own): the page and the stream show the same markup,
 * and theme scripts only insert it. Qute escapes every value, as on the page.
 */
@ApplicationScoped
class LiveblogHtml {

    private final Engine engine;

    LiveblogHtml(Engine engine) {
        this.engine = engine;
    }

    String entry(EntryView entry) {
        return engine.getTemplate("partials/liveblog-entry").data("entry", entry).render().strip();
    }

    String highlights(List<HighlightView> highlights) {
        return engine.getTemplate("partials/liveblog-highlights").data("highlights", highlights).render().strip();
    }
}
