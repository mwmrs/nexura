package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.SiteSettingsInfo;
import de.mwmrs.nexura.plugin.text.PlainText;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;

/** Entries as the partial and the stream show them, with times in the site's zone and language. */
@ApplicationScoped
class EntryViews {

    private final SiteSettingsInfo site;

    EntryViews(SiteSettingsInfo site) {
        this.site = site;
    }

    EntryView of(LiveblogRepository.Entry entry) {
        ZonedDateTime created = entry.createdAt().atZone(site.timezone());
        DateTimeFormatter time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(site.locale());
        DateTimeFormatter date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(site.locale());
        return new EntryView(entry.id(), anchor(entry.id()), entry.authorName(), created.toOffsetDateTime().toString(),
                created.format(time), created.format(date), entry.updatedAt() != null,
                ParagraphView.of(PlainText.paragraphs(entry.body())));
    }

    static String anchor(long entryId) {
        return "eintrag-" + entryId;
    }
}
