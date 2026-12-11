package de.mwmrs.nexura.plugins.liveblog;

import de.mwmrs.nexura.plugin.PageContext;
import de.mwmrs.nexura.plugin.SiteSettingsInfo;
import de.mwmrs.nexura.plugin.TemplateDataContributor;
import de.mwmrs.nexura.plugin.content.ContentAccess;
import de.mwmrs.nexura.plugin.content.ContentInfo;
import de.mwmrs.nexura.plugin.text.PlainText;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Template data {@code liveblog} for single posts with the format {@code liveblog} that the visitor
 * may read. It depends on the page alone, so guest pages can be cached; every change of a liveblog
 * reports to {@code SiteCache}. Not in previews.
 */
@ApplicationScoped
public class LiveblogData implements TemplateDataContributor {

    private final ContentAccess contents;
    private final SiteSettingsInfo site;
    private final LiveblogRepository repository;

    LiveblogData(ContentAccess contents, SiteSettingsInfo site, LiveblogRepository repository) {
        this.contents = contents;
        this.site = site;
        this.repository = repository;
    }

    @Override
    public Map<String, Object> contribute(PageContext page) {
        if (page.content() == null || page.content().id() == null || page.path().startsWith("/preview/")) {
            return Map.of();
        }
        Optional<ContentInfo> found = contents.readable(page.content().id())
                .filter(content -> "post".equals(content.type()) && Liveblog.FORMAT.equals(content.format()));
        if (found.isEmpty()) {
            return Map.of();
        }
        long contentId = found.get().id();
        boolean closed = repository.blog(contentId).map(LiveblogRepository.Blog::closed).orElse(false);
        ZoneId zone = site.timezone();
        DateTimeFormatter time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(site.locale());
        DateTimeFormatter date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(site.locale());
        List<EntryView> entries = repository.entries(contentId, LiveblogRepository.LIMIT).stream()
                .map(entry -> {
                    ZonedDateTime created = entry.createdAt().atZone(zone);
                    return new EntryView(entry.id(), "eintrag-" + entry.id(), entry.authorName(),
                            created.toOffsetDateTime().toString(), created.format(time), created.format(date),
                            entry.updatedAt() != null, ParagraphView.of(PlainText.paragraphs(entry.body())));
                })
                .toList();
        return Map.of("liveblog", new LiveblogView(closed, entries.size(), entries));
    }
}
