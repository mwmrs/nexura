package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.PluginSettings;
import de.mwmrs.nexura.plugin.SiteSettingsInfo;
import de.mwmrs.nexura.plugin.text.Markup;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;

/**
 * Entries as the partials and the stream show them, with times in the site's zone and language,
 * and "Das Wichtigste in Kürze".
 */
@ApplicationScoped
class EntryViews {

    /** Most characters of an entry's text that stand in for a missing title in the box. */
    static final int TEASER_LENGTH = 120;

    private final SiteSettingsInfo site;
    private final PluginSettings pluginSettings;
    private final LiveblogRepository repository;

    EntryViews(SiteSettingsInfo site, PluginSettings pluginSettings, LiveblogRepository repository) {
        this.site = site;
        this.pluginSettings = pluginSettings;
        this.repository = repository;
    }

    EntryView of(LiveblogRepository.Entry entry) {
        return of(entry, Liveblog.Settings.of(pluginSettings));
    }

    EntryView of(LiveblogRepository.Entry entry, Liveblog.Settings settings) {
        ZonedDateTime created = entry.createdAt().atZone(site.timezone());
        DateTimeFormatter time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(site.locale());
        DateTimeFormatter date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(site.locale());
        return new EntryView(entry.id(), anchor(entry.id()), entry.authorName(), created.toOffsetDateTime().toString(),
                created.format(time), created.format(date), entry.updatedAt() != null, entry.title(), entry.label(),
                settings.highlighted(entry.label()), BlockView.of(Markup.blocks(entry.body())));
    }

    /** "Das Wichtigste in Kürze": the newest entries with a highlighted label. Must run in a transaction. */
    List<HighlightView> highlights(long contentId, Liveblog.Settings settings) {
        return repository.labelled(contentId, settings.highlightLabels().toArray(String[]::new),
                        settings.highlightCount()).stream()
                .map(entry -> new HighlightView(anchor(entry.id()),
                        entry.title() != null ? entry.title() : teaser(Markup.plain(entry.body()))))
                .toList();
    }

    static String anchor(long entryId) {
        return "eintrag-" + entryId;
    }

    /** The beginning of a text, cut after a whole word with an ellipsis. */
    static String teaser(String text) {
        if (text.codePointCount(0, text.length()) <= TEASER_LENGTH) {
            return text;
        }
        String cut = text.substring(0, text.offsetByCodePoints(0, TEASER_LENGTH));
        int space = cut.lastIndexOf(' ');
        return (space > TEASER_LENGTH / 2 ? cut.substring(0, space) : cut).stripTrailing() + "…";
    }
}
