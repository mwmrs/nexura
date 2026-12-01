package de.mwmrs.nexura.core.importing;

import com.fasterxml.jackson.databind.JsonNode;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.editing.ContentSlugs;
import de.mwmrs.nexura.core.editing.Slugs;
import de.mwmrs.nexura.core.link.SiteUrls;
import de.mwmrs.nexura.core.media.ContentMedia;
import de.mwmrs.nexura.core.render.DocumentLinks;
import de.mwmrs.nexura.core.render.DocumentSchema;
import de.mwmrs.nexura.core.render.HtmlSanitizer;
import de.mwmrs.nexura.core.term.ContentTerm;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Creates and updates imported posts and pages (SPEC §16.2, step 4). Must run in a transaction.
 * The body is a document; links to the own site become paths ({@link SiteUrls#relativize}) and
 * the document is validated like an admin's. If it is still invalid, the sanitized source HTML
 * is stored as legacy HTML instead (SPEC §7.3) and the result says so.
 *
 * <p>Content counts as untouched while {@code updated_by} is null: the importer never sets it,
 * every save in the editor does. Only untouched content is updated by a second run.
 */
@ApplicationScoped
public class ImportedContents {

    public static final String POST = "post";
    public static final String PAGE = "page";
    static final int MAX_TITLE = 300;
    static final int MAX_EXCERPT = 2000;

    /**
     * Content as read from the source, already converted.
     *
     * @param slugHint     preferred slug (made valid and unique)
     * @param fallbackHtml the source HTML, stored sanitized if {@code body} fails validation
     * @param termIds      Nexura IDs of categories and tags
     */
    public record ImportedContent(
            String sourceId,
            ContentType type,
            ContentStatus status,
            Visibility visibility,
            String title,
            String slugHint,
            String excerpt,
            JsonNode body,
            String fallbackHtml,
            Long authorId,
            Long parentId,
            int menuOrder,
            Long featuredMediaId,
            boolean commentsEnabled,
            OffsetDateTime publishedAt,
            OffsetDateTime createdAt,
            Collection<Long> termIds) {
    }

    private final EntityManager entityManager;
    private final ImportMappings mappings;
    private final ContentSlugs slugs;
    private final SiteUrls urls;
    private final Event<SiteChanged> siteChanged;

    ImportedContents(EntityManager entityManager, ImportMappings mappings, ContentSlugs slugs, SiteUrls urls,
            Event<SiteChanged> siteChanged) {
        this.entityManager = entityManager;
        this.mappings = mappings;
        this.slugs = slugs;
        this.urls = urls;
        this.siteChanged = siteChanged;
    }

    public Result upsert(String system, ImportedContent source) {
        String type = source.type() == ContentType.PAGE ? PAGE : POST;
        List<String> notes = new ArrayList<>();
        Optional<Mapping> mapping = mappings.find(system, type, source.sourceId());
        Optional<Content> mapped = mapping.map(m -> entityManager.find(Content.class, m.targetId()));
        if (mapped.isPresent() && mapped.get().updatedBy != null) {
            notes.add("seit dem Import in Nexura bearbeitet, nicht aktualisiert");
            return Result.of(Outcome.KEPT, mapped.get().id, notes);
        }
        if (mapping.isPresent() && mapped.isEmpty()) {
            notes.add("in Nexura gelöscht, neu angelegt");
        }
        Content content = mapped.orElseGet(Content::new);
        boolean created = content.id == null;
        Snapshot before = created ? null : Snapshot.of(content, terms(content.id));

        content.type = source.type();
        content.status = status(source);
        content.visibility = source.visibility();
        content.title = text(source.title(), MAX_TITLE);
        if (content.title == null) {
            content.title = "(ohne Titel)";
        }
        content.excerpt = text(source.excerpt(), MAX_EXCERPT);
        content.authorId = source.authorId() != null ? source.authorId() : fallbackAuthor(notes);
        content.parentId = source.type() == ContentType.PAGE ? parent(source.parentId(), content.id) : null;
        content.menuOrder = source.menuOrder();
        content.featuredMediaId = source.featuredMediaId();
        content.commentsEnabled = source.commentsEnabled();
        content.publishedAt = source.publishedAt();
        body(content, source, notes);
        slug(content, source.slugHint(), notes);

        List<Long> termIds = List.copyOf(new LinkedHashSet<>(source.termIds()));
        if (!created && Snapshot.of(content, termIds).equals(before)) {
            replaceMedia(content); // the rules for references may have changed since the last run
            return Result.of(Outcome.UNCHANGED, content.id, notes);
        }
        if (created) {
            entityManager.persist(content);
        }
        entityManager.flush();
        if (created && source.createdAt() != null) {
            entityManager.createNativeQuery("UPDATE content SET created_at = ?1 WHERE id = ?2")
                    .setParameter(1, source.createdAt()).setParameter(2, content.id).executeUpdate();
        }
        replaceTerms(content.id, termIds);
        replaceMedia(content);
        mappings.put(system, type, source.sourceId(), content.id, false);
        siteChanged.fire(new SiteChanged(created ? "content imported" : "content import updated"));
        return Result.of(created ? Outcome.CREATED : Outcome.UPDATED, content.id, notes);
    }

    /** Content needs an author: without an imported one, the first active admin takes it. */
    private Long fallbackAuthor(List<String> notes) {
        Long admin = entityManager.createQuery("select u.id from AppUser u where u.role = ?1 and u.active = true"
                        + " order by u.id", Long.class)
                .setParameter(1, Role.ADMIN).setMaxResults(1).getResultStream().findFirst()
                .orElseThrow(() -> new IllegalStateException("no active admin to own content without author"));
        notes.add("Autor nicht importiert, dem ersten Admin zugeordnet");
        return admin;
    }

    /** True if the document contains an {@code html} block, which only admins may save (SPEC §7.1). */
    public static boolean hasHtmlBlock(JsonNode node) {
        if (node == null) {
            return false;
        }
        if ("html".equals(node.path("type").asText())) {
            return true;
        }
        for (JsonNode child : node.path("content")) {
            if (hasHtmlBlock(child)) {
                return true;
            }
        }
        return false;
    }

    private static ContentStatus status(ImportedContent source) {
        if (source.status() == ContentStatus.SCHEDULED
                && (source.publishedAt() == null || !source.publishedAt().isAfter(OffsetDateTime.now()))) {
            return ContentStatus.PUBLISHED;
        }
        return source.status();
    }

    private void body(Content content, ImportedContent source, List<String> notes) {
        JsonNode body = source.body() == null ? null : DocumentLinks.rewrite(source.body(), urls::relativize);
        List<String> errors = body == null ? List.of("no document") : DocumentSchema.check(body, Role.ADMIN);
        if (errors.isEmpty()) {
            content.body = body;
            content.bodyLegacyHtml = null;
            return;
        }
        notes.add("Inhalt nicht als Dokument darstellbar (" + errors.getFirst()
                + "), als bereinigtes HTML übernommen");
        content.body = null;
        content.bodyLegacyHtml = HtmlSanitizer.sanitize(source.fallbackHtml()).toString();
    }

    private void slug(Content content, String hint, List<String> notes) {
        String wanted = hint != null && Slugs.isValid(hint) ? hint : Slugs.fromTitle(hint == null ? "" : hint);
        if (wanted.isEmpty()) {
            wanted = Slugs.fromTitle(content.title);
        }
        if (content.slug != null && content.slug.equals(wanted)) {
            return;
        }
        String slug = slugs.unique(content, wanted);
        if (!slug.equals(hint) && hint != null && !hint.isEmpty()) {
            notes.add("Slug „" + hint + "“ → „" + slug + "“");
        }
        content.slug = slug;
    }

    /** A parent must be an existing page and must not create a cycle. */
    private Long parent(Long parentId, Long self) {
        if (parentId == null) {
            return null;
        }
        Content parent = entityManager.find(Content.class, parentId);
        if (parent == null || parent.type != ContentType.PAGE) {
            return null;
        }
        Set<Long> seen = new java.util.HashSet<>();
        for (Long id = parentId; id != null && seen.add(id); ) {
            if (id.equals(self)) {
                return null;
            }
            Content c = entityManager.find(Content.class, id);
            id = c == null ? null : c.parentId;
        }
        return parentId;
    }

    private List<Long> terms(long contentId) {
        return entityManager.createQuery("select ct.termId from ContentTerm ct where ct.contentId = ?1 order by ct.termId",
                Long.class).setParameter(1, contentId).getResultList();
    }

    private void replaceTerms(long contentId, List<Long> termIds) {
        entityManager.createQuery("delete from ContentTerm ct where ct.contentId = ?1")
                .setParameter(1, contentId).executeUpdate();
        termIds.forEach(id -> entityManager.persist(ContentTerm.of(contentId, id)));
    }

    /** Like ContentEditor: images, galleries and linked media of the body plus the featured image. */
    private void replaceMedia(Content content) {
        Set<Long> ids = new LinkedHashSet<>();
        Set<UUID> publicIds = new LinkedHashSet<>();
        if (content.body != null) {
            publicIds.addAll(DocumentSchema.mediaIds(content.body));
            publicIds.addAll(DocumentLinks.mediaIds(content.body));
        } else {
            publicIds.addAll(DocumentLinks.mediaIds(content.bodyLegacyHtml));
        }
        if (!publicIds.isEmpty()) {
            ids.addAll(entityManager.createQuery("select m.id from Media m where m.publicId in ?1", Long.class)
                    .setParameter(1, publicIds).getResultList());
        }
        if (content.featuredMediaId != null) {
            ids.add(content.featuredMediaId);
        }
        entityManager.createQuery("delete from ContentMedia cm where cm.contentId = ?1")
                .setParameter(1, content.id).executeUpdate();
        ids.forEach(id -> entityManager.persist(ContentMedia.of(content.id, id)));
    }

    private static String text(String value, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        return text.length() > max ? text.substring(0, max).strip() : text;
    }

    /** The imported fields, to tell whether a second run changes anything. */
    private record Snapshot(ContentType type, ContentStatus status, Visibility visibility, String title, String slug,
            String excerpt, JsonNode body, String legacy, Long author, Long parent, int menuOrder, Long featured,
            boolean comments, OffsetDateTime publishedAt, List<Long> terms) {

        static Snapshot of(Content c, List<Long> terms) {
            return new Snapshot(c.type, c.status, c.visibility, c.title, c.slug, c.excerpt, c.body, c.bodyLegacyHtml,
                    c.authorId, c.parentId, c.menuOrder, c.featuredMediaId, c.commentsEnabled,
                    c.publishedAt == null ? null : c.publishedAt.withOffsetSameInstant(java.time.ZoneOffset.UTC),
                    terms.stream().sorted().toList());
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Snapshot s && type == s.type && status == s.status && visibility == s.visibility
                    && Objects.equals(title, s.title) && Objects.equals(slug, s.slug)
                    && Objects.equals(excerpt, s.excerpt) && Objects.equals(body, s.body)
                    && Objects.equals(legacy, s.legacy) && Objects.equals(author, s.author)
                    && Objects.equals(parent, s.parent) && menuOrder == s.menuOrder
                    && Objects.equals(featured, s.featured) && comments == s.comments
                    && Objects.equals(publishedAt == null ? null : publishedAt.toInstant(),
                            s.publishedAt == null ? null : s.publishedAt.toInstant())
                    && terms.equals(s.terms);
        }

        @Override
        public int hashCode() {
            return Objects.hash(type, status, slug);
        }
    }
}
