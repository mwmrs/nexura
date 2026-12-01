package de.mwmrs.nexura.core.importing;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentLookup;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.redirect.Redirect;
import de.mwmrs.nexura.core.redirect.RedirectPaths;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.site.ReservedPaths;
import de.mwmrs.nexura.core.term.Term;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Redirects from the addresses of the old site (SPEC §16.2, step 8). Those of content lead to the
 * content, not to its path, so that only its readers learn the address (#70). A redirect
 * that existed in Nexura with the same source is kept; one created by an earlier import gets the
 * new target. Must run in a transaction.
 */
@ApplicationScoped
public class ImportedRedirects {

    public static final String TYPE = "redirect";

    private final EntityManager entityManager;
    private final ImportMappings mappings;
    private final ContentService contents;
    private final Clock clock;
    private final Permalinks permalinks;
    private final SettingsService settings;

    ImportedRedirects(EntityManager entityManager, ImportMappings mappings, ContentService contents, Clock clock,
            Permalinks permalinks, SettingsService settings) {
        this.entityManager = entityManager;
        this.mappings = mappings;
        this.contents = contents;
        this.clock = clock;
        this.permalinks = permalinks;
        this.settings = settings;
    }

    /** The address of the content if it is live and guests may read it; empty otherwise. */
    public Optional<String> publicPath(long contentId) {
        if (contents.findById(Viewer.ANONYMOUS, contentId) instanceof ContentLookup.Found found) {
            return Optional.of(permalinks.of(found.content(), settings.site()));
        }
        return Optional.empty();
    }

    /** The address of the content if it is live, whoever may read it; empty otherwise. */
    public Optional<String> livePath(long contentId) {
        Content content = entityManager.find(Content.class, contentId);
        if (content == null || content.status != ContentStatus.PUBLISHED || content.publishedAt == null
                || content.publishedAt.isAfter(OffsetDateTime.now(clock))) {
            return Optional.empty();
        }
        return Optional.of(permalinks.of(content, settings.site()));
    }

    /** The archive address of the term; empty if it no longer exists. */
    public Optional<String> termPath(long termId) {
        return Optional.ofNullable(entityManager.find(Term.class, termId)).map(Permalinks::term);
    }

    /**
     * Creates or updates the 301 redirect from {@code source} (an old path, as WordPress built it) to
     * {@code target} (a path of this site), or to the content with that path if {@code contentId} is
     * given; then the path itself is not stored. Returns SKIPPED if the source is no valid redirect
     * source, a system path, the target itself, or if the target is a redirect source (no chains).
     */
    public Outcome put(String system, String source, String target, Long contentId) {
        String path = source == null ? "" : source.strip();
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (!RedirectPaths.isValidSource(path)
                || ReservedPaths.NOT_REDIRECTABLE.contains(ReservedPaths.firstSegment(path).toLowerCase(Locale.ROOT))) {
            return Outcome.SKIPPED;
        }
        path = RedirectPaths.normalize(path);
        if (path.equals(RedirectPaths.normalize(target)) || find(RedirectPaths.normalize(target)).isPresent()) {
            return Outcome.SKIPPED;
        }
        String fixedTarget = contentId == null ? target : null;
        Optional<Redirect> existing = find(path);
        Optional<Mapping> mapping = mappings.find(system, TYPE, ImportMappings.pathId(path));
        if (existing.isPresent()) {
            Redirect redirect = existing.get();
            if (mapping.isEmpty() || mapping.get().targetId() != redirect.id) {
                return Outcome.KEPT;
            }
            if (redirect.statusCode == 301 && Objects.equals(fixedTarget, redirect.targetPath)
                    && Objects.equals(contentId, redirect.contentId)) {
                return Outcome.UNCHANGED;
            }
            redirect.statusCode = 301;
            redirect.targetPath = fixedTarget;
            redirect.contentId = contentId;
            entityManager.flush();
            return Outcome.UPDATED;
        }
        Redirect redirect = new Redirect();
        redirect.sourcePath = path;
        redirect.targetPath = fixedTarget;
        redirect.contentId = contentId;
        redirect.statusCode = 301;
        entityManager.persist(redirect);
        entityManager.flush();
        mappings.put(system, TYPE, ImportMappings.pathId(path), redirect.id, false);
        return Outcome.CREATED;
    }

    private Optional<Redirect> find(String path) {
        return entityManager.createQuery("from Redirect r where r.sourcePath = :path", Redirect.class)
                .setParameter("path", path)
                .getResultStream()
                .findFirst();
    }
}
