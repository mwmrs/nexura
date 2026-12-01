package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.importing.ImportMappings;
import de.mwmrs.nexura.core.importing.ImportedContents;
import de.mwmrs.nexura.core.importing.ImportedMedia;
import de.mwmrs.nexura.core.importing.ImportedUsers;
import de.mwmrs.nexura.core.importing.Mapping;
import de.mwmrs.nexura.core.importing.Outcome;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.importer.convert.CommentText;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.wp.WpComment;
import de.mwmrs.nexura.importer.wp.WpText;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Step 5: comments (SPEC §16.2), only while the plugin {@code comments} is enabled and its table
 * exists; otherwise the step is skipped with a note. Only normal comments of imported content are
 * taken; pingbacks, trackbacks and comments trashed with their post are dropped. The HTML becomes
 * plain text ({@link CommentText}), the author an imported account or a guest name. IP addresses
 * are not stored: the daily salt of {@code IpHasher} would make a hash of an old address
 * worthless. Replies deeper than the plugin's {@code maxDepth} hang on the deepest allowed
 * ancestor. A second run only adds new comments and never changes or restores existing ones,
 * because they are moderated in Nexura.
 */
@ApplicationScoped
public class CommentsStep implements ImportStep {

    static final String TYPE = "comment";
    static final int MAX_NAME = 200;
    static final String NOTES = "Hinweise";

    private final PluginComments comments;
    private final ImportMappings mappings;
    private final ImportedMedia media;
    private final SettingsService settings;
    private final Event<SiteChanged> siteChanged;
    private final Optional<String> baseUrl;
    private final Clock clock;

    CommentsStep(PluginComments comments, ImportMappings mappings, ImportedMedia media, SettingsService settings,
            Event<SiteChanged> siteChanged, NexuraConfig config, Clock clock) {
        this.clock = clock;
        this.comments = comments;
        this.mappings = mappings;
        this.media = media;
        this.settings = settings;
        this.siteChanged = siteChanged;
        this.baseUrl = config.site().baseUrl();
    }

    @Override
    public Step step() {
        return Step.COMMENTS;
    }

    @Override
    public void run(StepContext context) throws Exception {
        ImportReport.Section report = context.report();
        List<WpComment> all = context.source().comments();
        Optional<String> unavailable = comments.unavailable();
        if (unavailable.isPresent()) {
            report.skip(unavailable.get() + " (" + all.size() + " Kommentare in WordPress)");
            return;
        }
        int maxDepth = comments.maxDepth();
        Map<String, String> options = context.source().options(List.of("home", "siteurl"));
        WpLinks links = new WpLinks(mappings, media, WpLinks.origins(context.options().siteUrl(), options, baseUrl),
                context.source().attachments(), context.options().extraDirs());
        ZoneId zone = settings.site().timezone();
        boolean created = false;

        for (WpComment comment : order(all)) {
            String label = "Kommentar " + comment.id();
            Optional<String> status = status(comment.approved());
            if (!isComment(comment.type())) {
                report.count("verworfen (Ping- oder Trackback)");
                continue;
            }
            if (status.isEmpty()) {
                report.count("verworfen (mit dem Beitrag gelöscht)");
                continue;
            }
            Optional<Mapping> mapping = mappings.find(SYSTEM, TYPE, Long.toString(comment.id()));
            if (mapping.isPresent()) {
                report.count(comments.depth(mapping.get().targetId()).isPresent() ? Outcome.UNCHANGED : Outcome.KEPT);
                continue;
            }
            Optional<Long> content = content(comment.postId());
            if (content.isEmpty()) {
                report.count("übersprungen (Inhalt nicht importiert)");
                continue;
            }
            String body = CommentText.of(comment.content(), links);
            if (body.isEmpty()) {
                report.count(Outcome.SKIPPED);
                report.remark(NOTES, label + ": ohne Text, übersprungen");
                continue;
            }
            if (body.length() > CommentText.MAX_LENGTH) {
                body = body.substring(0, CommentText.MAX_LENGTH).strip();
                report.remark(NOTES, label + ": auf " + CommentText.MAX_LENGTH + " Zeichen gekürzt");
            }

            Long parentId = null;
            int depth = 0;
            if (comment.parent() > 0) {
                Optional<Long> parent = mappings.find(SYSTEM, TYPE, Long.toString(comment.parent()))
                        .map(Mapping::targetId)
                        .filter(id -> comments.depth(id).isPresent());
                if (parent.isEmpty()) {
                    report.remark(NOTES, label + ": Antwort auf einen nicht übernommenen Kommentar,"
                            + " als eigener Kommentar übernommen");
                } else {
                    parentId = parent.get();
                    depth = comments.depth(parentId).orElseThrow() + 1;
                    if (depth > maxDepth - 1) {
                        // the deepest allowed ancestor has depth maxDepth - 2
                        while (parentId != null && comments.depth(parentId).orElseThrow() > maxDepth - 2) {
                            parentId = comments.parent(parentId);
                        }
                        depth = parentId == null ? 0 : maxDepth - 1;
                        report.remark(NOTES, label + ": tiefer als " + maxDepth + " Ebenen, weiter oben eingehängt");
                    }
                }
            }

            Long userId = comment.userId() > 0
                    ? mappings.find(SYSTEM, ImportedUsers.TYPE, Long.toString(comment.userId()))
                            .map(Mapping::targetId).orElse(null)
                    : null;
            OffsetDateTime createdAt = ContentStep.time(comment.dateGmt(), comment.date(), zone);
            long id = comments.insert(new PluginComments.Row(content.get(), parentId, depth, userId,
                    authorName(comment.author()),
                    userId == null ? limited(comment.authorEmail(), 100) : null,
                    userId == null ? url(comment.authorUrl()) : null,
                    body, status.get(), createdAt == null ? OffsetDateTime.now(clock) : createdAt));
            mappings.put(SYSTEM, TYPE, Long.toString(comment.id()), id, false);
            report.count(Outcome.CREATED);
            created = true;
        }
        if (created) {
            siteChanged.fire(new SiteChanged("comments imported"));
        }
    }

    /** Plugin status for {@code comment_approved}; empty for comments trashed with their post. */
    static Optional<String> status(String approved) {
        return Optional.ofNullable(switch (approved == null ? "" : approved.strip()) {
            case "1" -> "approved";
            case "0" -> "pending";
            case "spam" -> "spam";
            case "trash" -> "trash";
            default -> null;
        });
    }

    /** Normal comments have the type {@code comment}, in WordPress before 5.5 an empty one. */
    static boolean isComment(String type) {
        return type == null || type.isBlank() || type.equals("comment");
    }

    private Optional<Long> content(long postId) {
        String id = Long.toString(postId);
        return mappings.find(SYSTEM, ImportedContents.POST, id)
                .or(() -> mappings.find(SYSTEM, ImportedContents.PAGE, id))
                .map(Mapping::targetId);
    }

    static String authorName(String author) {
        String name = author == null ? "" : WpText.decodeEntities(author).strip();
        if (name.isEmpty()) {
            return "Anonym";
        }
        return name.length() > MAX_NAME ? name.substring(0, MAX_NAME).strip() : name;
    }

    private static String limited(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.strip();
        return v.length() > max ? null : v;
    }

    /** Only http(s) addresses are kept as the author's website. */
    private static String url(String value) {
        String url = limited(value, 200);
        if (url == null) {
            return null;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        return lower.startsWith("https://") || lower.startsWith("http://") ? url : null;
    }

    /** Every parent before its replies (a cycle is broken where it is found). */
    static List<WpComment> order(List<WpComment> comments) {
        Map<Long, WpComment> byId = new HashMap<>();
        comments.forEach(c -> byId.put(c.id(), c));
        Set<WpComment> ordered = new LinkedHashSet<>();
        for (WpComment comment : comments) {
            List<WpComment> chain = new ArrayList<>();
            Set<Long> seen = new HashSet<>();
            for (WpComment c = comment; c != null && !ordered.contains(c) && seen.add(c.id()); c = byId.get(c.parent())) {
                chain.add(c);
            }
            for (int i = chain.size() - 1; i >= 0; i--) {
                ordered.add(chain.get(i));
            }
        }
        return new ArrayList<>(ordered);
    }
}
