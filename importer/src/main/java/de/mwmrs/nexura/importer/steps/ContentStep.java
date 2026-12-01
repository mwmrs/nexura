package de.mwmrs.nexura.importer.steps;

import com.fasterxml.jackson.databind.node.ObjectNode;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.config.NexuraConfig.DefaultVisibility;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.importing.ImportMappings;
import de.mwmrs.nexura.core.importing.ImportedContents;
import de.mwmrs.nexura.core.importing.ImportedMedia;
import de.mwmrs.nexura.core.importing.ImportedTerms;
import de.mwmrs.nexura.core.importing.ImportedUsers;
import de.mwmrs.nexura.core.importing.Mapping;
import de.mwmrs.nexura.core.importing.Outcome;
import de.mwmrs.nexura.core.importing.Result;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.importer.convert.DocumentBuilder;
import de.mwmrs.nexura.importer.convert.Remarks;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.wp.WpContent;
import de.mwmrs.nexura.importer.wp.WpText;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Step 4: posts and pages (SPEC §16.2, §16.3). The content is converted into a document by
 * {@link DocumentBuilder}; status, visibility, author, parent page, terms and featured image are
 * mapped. Content gets the default visibility ({@code nexura.content.default-visibility}) unless
 * {@code --public-ids} names it. Private content becomes restricted without ACL entries; password-protected content as
 * well, and it is listed for manual release. Afterwards the visibility of imported media follows
 * their use ({@link ImportedMedia#adjustVisibility}).
 */
@ApplicationScoped
public class ContentStep implements ImportStep {

    static final String PASSWORD = "Passwortgeschützt (zur manuellen Freigabe)";
    static final String VISIBILITY = "Sichtbarkeit der Inhalte";
    static final String MEDIA_VISIBILITY = "Sichtbarkeit der Medien";
    static final String MEDIA_UNUSED = "Geschützte Medien ohne Verwendung in Inhalten (nur Redaktion und Hochladende)";
    static final String ADMIN_ONLY = "Mit html-Block (nur Admins können speichern)";
    private static final DateTimeFormatter WP_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ImportedContents contents;
    private final ImportedMedia media;
    private final ImportMappings mappings;
    private final SettingsService settings;
    private final Optional<String> baseUrl;
    private final Visibility defaultVisibility;

    ContentStep(ImportedContents contents, ImportedMedia media, ImportMappings mappings, SettingsService settings,
            NexuraConfig config) {
        this.contents = contents;
        this.media = media;
        this.mappings = mappings;
        this.settings = settings;
        this.baseUrl = config.site().baseUrl();
        this.defaultVisibility = config.content().defaultVisibility() == DefaultVisibility.PUBLIC
                ? Visibility.PUBLIC : Visibility.MEMBERS;
    }

    @Override
    public Step step() {
        return Step.CONTENT;
    }

    @Override
    public void run(StepContext context) throws Exception {
        ImportReport.Section report = context.report();
        Map<String, String> options = context.source().options(List.of("home", "siteurl"));
        WpLinks links = new WpLinks(mappings, media, WpLinks.origins(context.options().siteUrl(), options, baseUrl),
                context.source().attachments());
        Map<Long, List<Long>> relationships = context.source().termRelationships();
        Map<Long, List<String>> oembeds = context.source().oembeds();
        ZoneId zone = settings.site().timezone();

        Set<Long> publicIds = context.options().publicIds();
        Set<Long> unknownIds = new TreeSet<>(publicIds);
        Map<Visibility, Integer> levels = new EnumMap<>(Visibility.class);
        for (WpContent item : order(context.source().contents(), report)) {
            String label = (item.type().equals("page") ? "Seite " : "Beitrag ") + item.id() + " („"
                    + WpText.decodeEntities(item.title()) + "“)";
            Remarks remarks = new Remarks();
            DocumentBuilder builder = new DocumentBuilder(links, remarks, oembeds.getOrDefault(item.id(), List.of()));
            ObjectNode body = builder.document(item.content());
            boolean page = item.type().equals("page");
            boolean protectedByPassword = item.password() != null && !item.password().isEmpty();
            if (protectedByPassword) {
                report.remark(PASSWORD, label);
            }
            unknownIds.remove(item.id());
            boolean restricted = item.status().equals("private") || protectedByPassword;
            boolean released = publicIds.contains(item.id());
            if (restricted && released) {
                report.remark(VISIBILITY, label + ": in --public-ids genannt, bleibt aber geschützt (privat oder"
                        + " passwortgeschützt)");
            }
            Visibility visibility = restricted ? Visibility.RESTRICTED
                    : released ? Visibility.PUBLIC : defaultVisibility;
            levels.merge(visibility, 1, Integer::sum);
            OffsetDateTime date = time(item.dateGmt(), item.date(), zone);
            Result result = contents.upsert(SYSTEM, new ImportedContents.ImportedContent(
                    Long.toString(item.id()),
                    page ? ContentType.PAGE : ContentType.POST,
                    status(item.status()),
                    visibility,
                    WpText.decodeEntities(item.title()),
                    item.name() == null || item.name().isBlank() ? null : WpText.percentDecode(item.name()),
                    WpText.plainText(item.excerpt()),
                    body,
                    builder.cleanHtml(item.content()),
                    target(ImportedUsers.TYPE, item.author()).orElse(null),
                    page && item.parent() > 0 ? target(ImportedContents.PAGE, item.parent()).orElse(null) : null,
                    item.menuOrder(),
                    item.thumbnail() > 0 ? featured(item.thumbnail()) : null,
                    "open".equals(item.commentStatus()),
                    item.status().equals("draft") || item.status().equals("pending") ? null : date,
                    date,
                    terms(relationships.getOrDefault(item.id(), List.of()))));
            report.count(result.outcome());
            result.notes().forEach(note -> report.remark("Hinweise", label + ": " + note));
            if (result.outcome() != Outcome.KEPT && ImportedContents.hasHtmlBlock(body)) {
                report.remark(ADMIN_ONLY, label);
            }
            remarks.all().forEach(r -> report.remark(r.category(), label + ": " + r.text()));
        }
        for (Visibility level : Visibility.values()) {
            report.remark(VISIBILITY, levels.getOrDefault(level, 0) + " " + level.code() + " (aus WordPress;"
                    + " in Nexura geänderte Inhalte behalten ihre Sichtbarkeit)");
        }
        unknownIds.forEach(id -> report.remark(VISIBILITY, "--public-ids: kein Beitrag und keine Seite mit der ID " + id));
        ImportedMedia.VisibilityReport visibility = media.adjustVisibility(SYSTEM);
        report.remark(MEDIA_VISIBILITY, visibility.publicMedia() + " öffentlich, " + visibility.protectedMedia()
                + " geschützt (" + visibility.published() + " in diesem Lauf öffentlich geworden)");
        if (visibility.restricted() > 0) {
            report.remark(MEDIA_VISIBILITY, visibility.restricted() + " bisher öffentliche Medien sind jetzt geschützt;"
                    + " bereits zwischengespeicherte Kopien bleiben in Browsern und Caches");
        }
        visibility.unused().forEach(name -> report.remark(MEDIA_UNUSED, name));
    }

    private static ContentStatus status(String status) {
        return switch (status) {
            case "draft" -> ContentStatus.DRAFT;
            case "pending" -> ContentStatus.PENDING;
            case "future" -> ContentStatus.SCHEDULED;
            default -> ContentStatus.PUBLISHED;
        };
    }

    /** Posts as they come, pages with every parent before its children (a cycle is broken). */
    private static List<WpContent> order(List<WpContent> items, ImportReport.Section report) {
        Map<Long, WpContent> pages = new HashMap<>();
        items.stream().filter(c -> c.type().equals("page")).forEach(c -> pages.put(c.id(), c));
        Set<WpContent> ordered = new LinkedHashSet<>();
        for (WpContent item : items) {
            if (!item.type().equals("page")) {
                ordered.add(item);
                continue;
            }
            List<WpContent> chain = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            for (WpContent c = item; c != null && !ordered.contains(c); c = pages.get(c.parent())) {
                if (!seen.add(c.id())) {
                    report.remark("Hinweise", "Seite " + chain.getLast().id() + ": Seiten verweisen im Kreis"
                            + " aufeinander, ohne Elternseite übernommen");
                    break;
                }
                chain.add(c);
            }
            for (int i = chain.size() - 1; i >= 0; i--) {
                ordered.add(chain.get(i));
            }
        }
        return new ArrayList<>(ordered);
    }

    private Optional<Long> target(String type, long sourceId) {
        return sourceId <= 0 ? Optional.empty()
                : mappings.find(SYSTEM, type, Long.toString(sourceId)).map(Mapping::targetId);
    }

    private Long featured(long attachmentId) {
        return target(ImportedMedia.TYPE, attachmentId)
                .filter(id -> media.ref(id).map(ImportedMedia.Ref::image).orElse(false))
                .orElse(null);
    }

    private List<Long> terms(List<Long> taxonomyIds) {
        List<Long> ids = new ArrayList<>();
        for (Long id : taxonomyIds) {
            target(ImportedTerms.TYPE, id).ifPresent(ids::add);
        }
        return ids;
    }

    /** {@code post_date_gmt}, or {@code post_date} in the site's time zone if that is unset. */
    static OffsetDateTime time(String gmt, String local, ZoneId zone) {
        OffsetDateTime utc = UsersStep.registered(gmt);
        if (utc != null) {
            return utc;
        }
        if (local == null || local.startsWith("0000")) {
            return null;
        }
        try {
            return LocalDateTime.parse(local.length() > 19 ? local.substring(0, 19) : local, WP_TIME)
                    .atZone(zone).toOffsetDateTime();
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
