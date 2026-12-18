package de.mwmrs.nexura.plugins.liveblog;

import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * An entry of a liveblog. The labels are absolute times in the site's time zone and language;
 * relative ones ("vor 5 Minuten") would go stale in the render cache, theme scripts may show them.
 *
 * @param anchor      the fragment of the entry, e.g. {@code eintrag-12}
 * @param createdIso  ISO-8601 time with offset, for {@code <time datetime>}
 * @param timeLabel   the time of day, e.g. {@code 14:32}
 * @param dateLabel   the date, e.g. {@code 11.12.2026}
 * @param edited      whether the entry was changed after it was posted
 * @param title       the headline; null without one
 * @param label       the label, e.g. {@code Eilmeldung}; null without one
 * @param highlighted whether the label puts the entry into "Das Wichtigste in Kürze"
 */
@TemplateData
public record EntryView(long id, String anchor, String authorName, String createdIso, String timeLabel,
        String dateLabel, boolean edited, String title, String label, boolean highlighted, List<BlockView> blocks) {
}
