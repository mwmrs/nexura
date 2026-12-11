package de.mwmrs.nexura.plugins.liveblog;

import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * An entry of a liveblog. The labels are absolute times in the site's time zone and language;
 * relative ones ("vor 5 Minuten") would go stale in the render cache.
 *
 * @param anchor      the fragment of the entry, e.g. {@code eintrag-12}
 * @param createdIso  ISO-8601 time with offset, for {@code <time datetime>}
 * @param timeLabel   the time of day, e.g. {@code 14:32}
 * @param dateLabel   the date, e.g. {@code 11.12.2026}
 * @param edited      whether the entry was changed after it was posted
 */
@TemplateData
public record EntryView(long id, String anchor, String authorName, String createdIso, String timeLabel,
        String dateLabel, boolean edited, List<ParagraphView> paragraphs) {
}
