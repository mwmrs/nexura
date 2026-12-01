package de.mwmrs.nexura.core.editing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.auth.Client;
import de.mwmrs.nexura.core.auth.IpHasher;
import de.mwmrs.nexura.core.auth.OneTimeTokens;
import de.mwmrs.nexura.core.auth.SecurityEvents;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.content.AccessControl;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.AclPermission;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentAcl;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import de.mwmrs.nexura.core.content.ContentFormat;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.html.UrlPolicy;
import de.mwmrs.nexura.core.link.SiteUrls;
import de.mwmrs.nexura.core.media.ContentMedia;
import de.mwmrs.nexura.core.media.Media;
import de.mwmrs.nexura.core.media.MediaRules;
import de.mwmrs.nexura.core.media.MediaVisibility;
import de.mwmrs.nexura.core.plugin.PluginContent;
import de.mwmrs.nexura.core.plugin.PluginEvents;
import de.mwmrs.nexura.core.render.DocumentLinks;
import de.mwmrs.nexura.core.render.DocumentSchema;
import de.mwmrs.nexura.core.render.DocumentText;
import de.mwmrs.nexura.core.term.ContentTerm;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserGroup;
import de.mwmrs.nexura.core.user.UserService;
import de.mwmrs.nexura.plugin.ContentSnapshot;
import de.mwmrs.nexura.plugin.event.ContentPublished;
import de.mwmrs.nexura.plugin.event.ContentSaved;
import de.mwmrs.nexura.plugin.event.ContentTrashed;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.OptimisticLockException;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Creates, edits and deletes content for the admin (SPEC §5.4, §6, §14). Every lookup includes
 * the {@link AccessControl} conditions: content is visible here when it is live and readable or
 * when the viewer may edit it, so nobody sees drafts they cannot work on. Missing visibility is
 * answered like missing content; a visible item without the right for an action is forbidden.
 *
 * <p>Visibility, inheritance, parent and ACL are changed only by admins and the owner, so that
 * neither editors nor ACL entries can pass on rights.
 */
@ApplicationScoped
public class ContentEditor {

    static final int MAX_TITLE = 300;
    static final int MAX_EXCERPT = 2000;
    static final int MAX_SEO_TITLE = 300;
    static final int MAX_SEO_DESCRIPTION = 1000;
    static final int MAX_ACL_ENTRIES = 200;
    private static final int MAX_DEPTH = 64;
    static final Duration PREVIEW_VALIDITY = Duration.ofMinutes(30);
    private static final Pattern LAYOUT = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

    private final EntityManager entityManager;
    private final AccessControl accessControl;
    private final UserService users;
    private final SecurityEvents events;
    private final IpHasher ipHasher;
    private final OneTimeTokens tokens;
    private final Clock clock;
    private final SiteUrls urls;
    private final Event<SiteChanged> siteChanged;
    private final PluginContent plugins;
    private final PluginEvents pluginEvents;
    private final ContentSlugs slugs;
    private final MediaRules mediaRules;
    private final NexuraConfig config;

    ContentEditor(EntityManager entityManager, AccessControl accessControl, UserService users,
            SecurityEvents events, IpHasher ipHasher, OneTimeTokens tokens, Clock clock,
            Event<SiteChanged> siteChanged, PluginContent plugins, PluginEvents pluginEvents, SiteUrls urls,
            ContentSlugs slugs, MediaRules mediaRules, NexuraConfig config) {
        this.mediaRules = mediaRules;
        this.config = config;
        this.urls = urls;
        this.slugs = slugs;
        this.siteChanged = siteChanged;
        this.plugins = plugins;
        this.pluginEvents = pluginEvents;
        this.entityManager = entityManager;
        this.accessControl = accessControl;
        this.users = users;
        this.events = events;
        this.ipHasher = ipHasher;
        this.tokens = tokens;
        this.clock = clock;
    }

    // Reading

    public ContentList list(Viewer viewer, ContentQuery query) {
        List<Violation> violations = new ArrayList<>();
        if (query.page() < 1) {
            violations.add(new Violation("page", "must be at least 1"));
        }
        if (query.size() < 1 || query.size() > ContentQuery.MAX_SIZE) {
            violations.add(new Violation("size", "must be between 1 and " + ContentQuery.MAX_SIZE));
        }
        throwIfAny(violations);

        Map<String, Object> parameters = new HashMap<>();
        StringBuilder filters = new StringBuilder();
        if (query.type() != null) {
            filters.append(" and c.type = :type");
            parameters.put("type", query.type());
        }
        if (query.status() != null) {
            filters.append(" and c.status = :status");
            parameters.put("status", query.status());
        } else {
            filters.append(" and c.status <> :trash");
            parameters.put("trash", ContentStatus.TRASH);
        }
        if (query.visibility() != null) {
            filters.append(" and c.visibility = :visibility");
            parameters.put("visibility", query.visibility());
        }
        if (query.authorId() != null) {
            filters.append(" and c.authorId = :author");
            parameters.put("author", query.authorId());
        }
        if (query.termId() != null) {
            filters.append(" and exists (select 1 from ContentTerm ct where ct.contentId = c.id and ct.termId = :term)");
            parameters.put("term", query.termId());
        }
        if (query.search() != null && !query.search().isBlank()) {
            filters.append(" and lower(c.title) like :search escape '\\'");
            parameters.put("search", "%" + escapeLike(query.search().strip().toLowerCase()) + "%");
        }
        Condition where = visible(viewer).and(new Condition("1 = 1" + filters, parameters));

        long total = where.bind(entityManager.createQuery(
                "select count(c) from Content c where " + where.hql(), Long.class)).getSingleResult();
        ContentQuery.Sort sort = query.sort() == null ? ContentQuery.Sort.UPDATED_AT : query.sort();
        String direction = query.descending() ? " desc" : " asc";
        List<Content> items = where.bind(entityManager.createQuery("select c from Content c where " + where.hql()
                        + " order by " + sort.expression + direction + " nulls last, c.id" + direction, Content.class))
                .setFirstResult((query.page() - 1) * query.size())
                .setMaxResults(query.size())
                .getResultList();

        Map<Long, Permissions> permissions = permissions(viewer, items);
        Map<Long, AppUser> authors = users.findByIds(items.stream().map(c -> c.authorId).collect(Collectors.toSet()));
        List<ContentSummary> summaries = items.stream().map(c -> new ContentSummary(c.id, c.type, c.status,
                        c.visibility, c.title, c.slug, c.authorId, displayName(authors.get(c.authorId)), c.parentId,
                        c.publishedAt, c.updatedAt, c.version, permissions.get(c.id)))
                .toList();
        return new ContentList(summaries, total, query.page(), query.size());
    }

    public ContentDetail get(Viewer viewer, long id) {
        return detail(viewer, load(viewer, id));
    }

    // Writing

    @Transactional
    public ContentDetail create(Viewer viewer, ContentInput input) {
        if (!viewer.isAuthenticated() || !viewer.role().isStaff()) {
            throw new ContentForbiddenException("create");
        }
        if (input.type() == null) {
            throw new InvalidInputException("type", "is required");
        }
        Content content = new Content();
        content.type = input.type();
        content.authorId = viewer.userId();
        List<Violation> violations = new ArrayList<>();
        apply(viewer, content, input, violations);
        List<Long> termIds = termIds(input.termIds(), violations);
        List<Long> mediaIds = media(viewer, content, null, input.featuredMediaId(), Set.of(), violations);
        throwIfAny(violations);
        requirePublishRight(viewer, content.status);

        content.updatedBy = viewer.userId();
        analyze(content);
        entityManager.persist(content);
        replaceTerms(content.id, termIds);
        replaceMedia(content.id, mediaIds);
        flush();
        changed("content created");
        saved(content, true, false);
        entityManager.refresh(content);
        return detail(viewer, content);
    }

    /** Replaces all editable fields and discards the viewer's autosave. */
    @Transactional
    public ContentDetail update(Viewer viewer, long id, long expectedVersion, ContentInput input, Client client) {
        Content content = load(viewer, id);
        requireWrite(viewer, content);
        requireVersion(content, expectedVersion);
        List<Violation> violations = new ArrayList<>();
        if (input.type() != null && input.type() != content.type) {
            violations.add(new Violation("type", "cannot be changed"));
        }
        // Validate on a detached copy: queries in between would otherwise flush (and version) half-applied changes.
        Content draft = editableCopy(content);
        apply(viewer, draft, input, violations);
        List<Long> termIds = termIds(input.termIds(), violations);
        List<Long> mediaIds = media(viewer, draft, content, input.featuredMediaId(), mediaReferences(content),
                violations);
        throwIfAny(violations);
        Visibility visibility = content.visibility;
        boolean aclInherit = content.aclInherit;
        Long parentId = content.parentId;
        boolean accessChanged = visibility != draft.visibility || aclInherit != draft.aclInherit
                || !Objects.equals(parentId, draft.parentId);
        if (accessChanged && !accessControl.canManageAccess(viewer, content.authorId)) {
            throw new ContentForbiddenException("manage access");
        }
        requirePublishRight(viewer, draft.status);

        boolean wasPublished = content.status == ContentStatus.PUBLISHED;
        copyEditable(draft, content);
        content.updatedBy = viewer.userId();
        analyze(content);
        replaceTerms(content.id, termIds);
        replaceMedia(content.id, mediaIds);
        discardAutosave(content.id, viewer.userId());
        flush();
        if (accessChanged) {
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("content_id", content.id);
            details.put("visibility", visibility.code() + " -> " + content.visibility.code());
            details.put("acl_inherit", aclInherit + " -> " + content.aclInherit);
            details.put("parent_id", parentId + " -> " + content.parentId);
            events.record(SecurityEvents.Type.CONTENT_ACCESS_CHANGED, viewer.userId(), ipHasher.hash(client.ip()),
                    details);
        }
        changed("content updated");
        saved(content, false, wasPublished);
        entityManager.refresh(content);
        return detail(viewer, content);
    }

    /** Moves the content to the trash (SPEC §5.4). */
    @Transactional
    public void trash(Viewer viewer, long id, long expectedVersion) {
        Content content = load(viewer, id);
        requireDelete(viewer, content);
        requireVersion(content, expectedVersion);
        if (content.status != ContentStatus.TRASH) {
            content.status = ContentStatus.TRASH;
            content.updatedBy = viewer.userId();
            flush();
            changed("content trashed");
            pluginEvents.fire(new ContentTrashed(content.id, content.type.code()));
        }
    }

    /** Takes the content out of the trash as a draft. */
    @Transactional
    public ContentDetail restore(Viewer viewer, long id, long expectedVersion) {
        Content content = load(viewer, id);
        requireDelete(viewer, content);
        requireVersion(content, expectedVersion);
        if (content.status != ContentStatus.TRASH) {
            throw new InvalidInputException("status", "is not in the trash");
        }
        content.status = ContentStatus.DRAFT;
        content.updatedBy = viewer.userId();
        flush();
        changed("content restored");
        entityManager.refresh(content);
        return detail(viewer, content);
    }

    /** Deletes trashed content for good; admins only (SPEC §5.4). */
    @Transactional
    public void deletePermanently(Viewer viewer, long id, long expectedVersion, Client client) {
        Content content = load(viewer, id);
        if (!viewer.isAdmin()) {
            throw new ContentForbiddenException("delete permanently");
        }
        requireVersion(content, expectedVersion);
        if (content.status != ContentStatus.TRASH) {
            throw new InvalidInputException("status", "only trashed content can be deleted permanently");
        }
        long children = entityManager.createQuery("select count(c) from Content c where c.parentId = :id", Long.class)
                .setParameter("id", id)
                .getSingleResult();
        if (children > 0) {
            throw new InvalidInputException("id", "the page still has child pages");
        }
        events.record(SecurityEvents.Type.CONTENT_DELETED, viewer.userId(), ipHasher.hash(client.ip()),
                Map.of("content_id", id, "type", content.type.code(), "slug", content.slug));
        entityManager.remove(content);
        changed("content deleted");
    }

    // Access

    public ContentAcls acl(Viewer viewer, long id) {
        Content content = load(viewer, id);
        requireWrite(viewer, content);
        return acls(content);
    }

    /**
     * Replaces the ACL of the content. Bumps the content version, so that an editor holding the
     * old version notices the change.
     */
    @Transactional
    public ContentAcls replaceAcl(Viewer viewer, long id, long expectedVersion, List<AclEntry> entries,
            Client client) {
        Content content = load(viewer, id);
        requireWrite(viewer, content);
        if (!accessControl.canManageAccess(viewer, content.authorId)) {
            throw new ContentForbiddenException("manage access");
        }
        requireVersion(content, expectedVersion);
        validateAcl(entries);

        entityManager.createQuery("delete from ContentAcl acl where acl.contentId = :id")
                .setParameter("id", id)
                .executeUpdate();
        for (AclEntry entry : entries) {
            ContentAcl acl = new ContentAcl();
            acl.contentId = id;
            acl.principalType = entry.principalType();
            acl.principalId = entry.principalId();
            acl.permission = entry.permission();
            entityManager.persist(acl);
        }
        entityManager.lock(content, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        flush();
        events.record(SecurityEvents.Type.CONTENT_ACL_CHANGED, viewer.userId(), ipHasher.hash(client.ip()),
                Map.of("content_id", id, "entries", entries.stream()
                        .map(e -> e.principalType().code() + ":" + e.principalId() + ":" + e.permission().code())
                        .toList()));
        changed("content ACL replaced");
        return acls(content);
    }

    // Autosave

    public Optional<Autosave> autosave(Viewer viewer, long id) {
        Content content = load(viewer, id);
        requireWrite(viewer, content);
        return Optional.ofNullable(entityManager.find(ContentAutosave.class,
                        new ContentAutosave.Key(content.id, viewer.userId())))
                .map(a -> new Autosave(a.title, a.excerpt, a.body, a.updatedAt));
    }

    /** Keeps the viewer's intermediate state; one per user and content item, overwritten each time. */
    @Transactional
    public Autosave saveAutosave(Viewer viewer, long id, AutosaveInput input) {
        Content content = load(viewer, id);
        requireWrite(viewer, content);
        List<Violation> violations = new ArrayList<>();
        String title = title(input.title(), violations);
        String excerpt = excerpt(input.excerpt(), violations);
        JsonNode body = body(input.body(), viewer.role(), violations);
        throwIfAny(violations);

        ContentAutosave autosave = entityManager.find(ContentAutosave.class,
                new ContentAutosave.Key(content.id, viewer.userId()));
        boolean isNew = autosave == null;
        if (isNew) {
            autosave = new ContentAutosave();
            autosave.contentId = content.id;
            autosave.userId = viewer.userId();
        }
        autosave.title = title;
        autosave.excerpt = excerpt;
        autosave.body = body;
        autosave.updatedAt = now();
        if (isNew) {
            entityManager.persist(autosave);
        }
        return new Autosave(autosave.title, autosave.excerpt, autosave.body, autosave.updatedAt);
    }

    @Transactional
    public void deleteAutosave(Viewer viewer, long id) {
        Content content = load(viewer, id);
        discardAutosave(content.id, viewer.userId());
    }

    // Preview

    /**
     * A short-lived link to {@code /preview/{token}} for the viewer (SPEC §8.1): it shows the
     * viewer's autosave, otherwise the stored content, and works only in the viewer's own session.
     */
    @Transactional
    public PreviewLink previewToken(Viewer viewer, long id) {
        Content content = load(viewer, id);
        requireWrite(viewer, content);
        String token = tokens.issue(viewer.userId(), OneTimeTokens.Purpose.PREVIEW, content.id, PREVIEW_VALIDITY);
        return new PreviewLink("/preview/" + token, now().plus(PREVIEW_VALIDITY));
    }

    // Scheduling

    /** Publishes scheduled content whose time has come (SPEC §5.4); returns the number of items. */
    @Transactional
    public int publishDue() {
        OffsetDateTime now = now();
        // Locked, so that the update below changes exactly these rows and each gets its event.
        List<Object[]> due = entityManager.createQuery("select c.id, c.type from Content c"
                        + " where c.status = :scheduled and c.publishedAt <= :now", Object[].class)
                .setParameter("scheduled", ContentStatus.SCHEDULED)
                .setParameter("now", now)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        if (due.isEmpty()) {
            return 0;
        }
        int published = entityManager.createQuery("update Content c set c.status = :published, c.version = c.version + 1,"
                        + " c.updatedAt = :now where c.id in :ids")
                .setParameter("published", ContentStatus.PUBLISHED)
                .setParameter("now", now)
                .setParameter("ids", due.stream().map(row -> (Long) row[0]).toList())
                .executeUpdate();
        changed("scheduled content published");
        for (Object[] row : due) {
            pluginEvents.fire(new ContentPublished((Long) row[0], ((ContentType) row[1]).code()));
        }
        return published;
    }

    /** The plain text and fields plugins analyze when content is saved (SPEC §12). */
    public static ContentSnapshot snapshot(Content content) {
        return new ContentSnapshot(content.id, content.type.code(), content.title, content.excerpt,
                DocumentText.of(content.body, content.bodyLegacyHtml));
    }

    // Internals

    /** Stores the results of enabled plugins' analyzers in {@code meta}, before the single flush. */
    private void analyze(Content content) {
        content.meta = plugins.analyze(content.meta, snapshot(content));
    }

    private void saved(Content content, boolean created, boolean wasPublished) {
        pluginEvents.fire(new ContentSaved(content.id, content.type.code(), content.status.code(), created));
        if (content.status == ContentStatus.PUBLISHED && !wasPublished) {
            pluginEvents.fire(new ContentPublished(content.id, content.type.code()));
        }
    }

    /** Empties the render cache once the transaction has committed. */
    private void changed(String reason) {
        siteChanged.fire(new SiteChanged(reason));
    }

    /** Live and readable, or writable: what the viewer may see in the admin. The alias is {@code c}. */
    public Condition visible(Viewer viewer) {
        Condition live = new Condition("(c.status = :live and c.publishedAt <= :now)",
                Map.of("live", ContentStatus.PUBLISHED, "now", now()));
        return live.and(accessControl.readable(viewer, "c")).or(accessControl.writable(viewer, "c"));
    }

    private Content load(Viewer viewer, long id) {
        Condition visible = visible(viewer);
        return visible.bind(entityManager.createQuery("from Content c where c.id = :id and " + visible.hql(),
                        Content.class))
                .setParameter("id", id)
                .getResultStream()
                .findFirst()
                .orElseThrow(ContentNotFoundException::new);
    }

    private void requireWrite(Viewer viewer, Content content) {
        if (!accessControl.canWrite(viewer, content.id)) {
            throw new ContentForbiddenException("write");
        }
    }

    private void requireDelete(Viewer viewer, Content content) {
        if (!accessControl.canDelete(viewer, content.id)) {
            throw new ContentForbiddenException("delete");
        }
    }

    private static void requireVersion(Content content, long expectedVersion) {
        if (content.version != expectedVersion) {
            throw new StaleVersionException();
        }
    }

    private static void requirePublishRight(Viewer viewer, ContentStatus status) {
        if ((status == ContentStatus.PUBLISHED || status == ContentStatus.SCHEDULED)
                && !AccessControl.mayPublish(viewer)) {
            throw new ContentForbiddenException("publish");
        }
    }

    /** Validates the input and copies it onto the content; defaults keep the current values. */
    private void apply(Viewer viewer, Content content, ContentInput input, List<Violation> violations) {
        boolean isNew = content.id == null;
        content.title = title(input.title(), violations);
        content.excerpt = excerpt(input.excerpt(), violations);
        if (input.body() != null) {
            content.body = body(input.body(), viewer.role(), violations);
        } else if (isNew) {
            content.body = null;
        }
        content.visibility = input.visibility() != null ? input.visibility()
                : isNew ? Visibility.byDefault(config) : content.visibility;
        content.menuOrder = input.menuOrder() != null ? input.menuOrder() : content.menuOrder;
        content.commentsEnabled = input.commentsEnabled() != null ? input.commentsEnabled() : content.commentsEnabled;
        content.layout = layout(input.layout(), violations);
        content.format = format(content.type, input.format(), violations);
        content.seo = seo(input.seo() == null ? Seo.EMPTY : input.seo(), violations);
        hierarchy(viewer, content, input, violations);
        schedule(content, input, violations);
        slug(content, input.slug(), violations);
    }

    static Content editableCopy(Content source) {
        Content copy = new Content();
        copy.id = source.id;
        copy.type = source.type;
        copy.authorId = source.authorId;
        copyEditable(source, copy);
        return copy;
    }

    /** The fields that {@link #apply} sets. */
    private static void copyEditable(Content from, Content to) {
        to.title = from.title;
        to.slug = from.slug;
        to.excerpt = from.excerpt;
        to.body = from.body;
        to.status = from.status;
        to.visibility = from.visibility;
        to.aclInherit = from.aclInherit;
        to.parentId = from.parentId;
        to.menuOrder = from.menuOrder;
        to.layout = from.layout;
        to.format = from.format;
        to.commentsEnabled = from.commentsEnabled;
        to.seo = from.seo;
        to.featuredMediaId = from.featuredMediaId;
        to.publishedAt = from.publishedAt;
    }

    private static String title(String value, List<Violation> violations) {
        String title = value == null ? "" : value.strip();
        if (title.isEmpty()) {
            violations.add(new Violation("title", "must not be empty"));
        } else if (title.length() > MAX_TITLE) {
            violations.add(new Violation("title", "must have at most " + MAX_TITLE + " characters"));
        }
        return title;
    }

    private static String excerpt(String value, List<Violation> violations) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.length() > MAX_EXCERPT) {
            violations.add(new Violation("excerpt", "must have at most " + MAX_EXCERPT + " characters"));
        }
        return value.strip();
    }

    /**
     * Validates against the block schema with the role of the person saving (html only for admins).
     * Absolute links to the own site become paths first (SPEC §7.2).
     */
    private JsonNode body(JsonNode value, Role role, List<Violation> violations) {
        if (value == null || value.isNull()) {
            return null;
        }
        JsonNode body = DocumentLinks.rewrite(value, urls::relativize);
        DocumentSchema.check(body, role).forEach(error -> violations.add(new Violation("body", error)));
        return body;
    }

    private static String layout(String value, List<Violation> violations) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (value.length() > 100 || !LAYOUT.matcher(value).matches()) {
            violations.add(new Violation("layout", "must be the name of a layout variant"));
        }
        return value;
    }

    private static ContentFormat format(ContentType type, ContentFormat value, List<Violation> violations) {
        if (value != null && type != ContentType.POST) {
            violations.add(new Violation("format", "only posts have a format"));
        }
        return value;
    }

    private JsonNode seo(Seo seo, List<Violation> violations) {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        if (seo.title() != null && !seo.title().isBlank()) {
            if (seo.title().length() > MAX_SEO_TITLE) {
                violations.add(new Violation("seo.title", "must have at most " + MAX_SEO_TITLE + " characters"));
            }
            node.put("title", seo.title().strip());
        }
        if (seo.description() != null && !seo.description().isBlank()) {
            if (seo.description().length() > MAX_SEO_DESCRIPTION) {
                violations.add(new Violation("seo.description",
                        "must have at most " + MAX_SEO_DESCRIPTION + " characters"));
            }
            node.put("description", seo.description().strip());
        }
        if (seo.canonical() != null && !seo.canonical().isBlank()) {
            Optional<String> canonical = UrlPolicy.check(seo.canonical()).map(urls::relativize);
            if (canonical.isEmpty() || canonical.get().startsWith("mailto:")) {
                violations.add(new Violation("seo.canonical", "must be an http, https or relative URL"));
            } else {
                node.put("canonical", canonical.get());
            }
        }
        if (Boolean.TRUE.equals(seo.noindex())) {
            node.put("noindex", true);
        }
        return node;
    }

    /** Parent, inheritance: pages only, without cycles; new sub-pages inherit by default (SPEC §6.2). */
    private void hierarchy(Viewer viewer, Content content, ContentInput input, List<Violation> violations) {
        Long parentId = input.parentId();
        if (content.type == ContentType.POST) {
            if (parentId != null) {
                violations.add(new Violation("parentId", "only pages have a parent"));
            }
            if (Boolean.TRUE.equals(input.aclInherit())) {
                violations.add(new Violation("aclInherit", "only pages inherit access"));
            }
            content.parentId = null;
            content.aclInherit = false;
            return;
        }
        if (parentId != null) {
            Content parent = entityManager.find(Content.class, parentId);
            if (parent == null || parent.type != ContentType.PAGE || !accessControl.canRead(viewer, parentId)) {
                violations.add(new Violation("parentId", "must be an existing page"));
            } else if (content.id != null && isAncestorOrSelf(content.id, parentId)) {
                violations.add(new Violation("parentId", "must not be the page itself or one of its sub-pages"));
            }
        }
        // Moving a page can end inheritance and expose it with its own visibility: say so explicitly.
        if (content.id != null && input.aclInherit() == null && !Objects.equals(parentId, content.parentId)) {
            violations.add(new Violation("aclInherit", "must be given when the parent page changes"));
        }
        boolean inherit = input.aclInherit() != null ? input.aclInherit()
                : content.id == null ? parentId != null
                : content.aclInherit;
        if (inherit && parentId == null) {
            violations.add(new Violation("aclInherit", "requires a parent page"));
        }
        content.parentId = parentId;
        content.aclInherit = inherit;
    }

    private boolean isAncestorOrSelf(long id, long pageId) {
        Long current = pageId;
        for (int depth = 0; current != null && depth < MAX_DEPTH; depth++) {
            if (current == id) {
                return true;
            }
            // A top-level page has a null parent, which findFirst() cannot carry.
            List<Long> parent = entityManager.createQuery("select c.parentId from Content c where c.id = :id",
                            Long.class)
                    .setParameter("id", current)
                    .getResultList();
            current = parent.isEmpty() ? null : parent.getFirst();
        }
        return current != null;
    }

    /**
     * Status and time: a future publication time schedules, a past one publishes. Without a time,
     * published or scheduled content keeps its own (the permalink contains the date), and content
     * published now gets the current time.
     */
    private void schedule(Content content, ContentInput input, List<Violation> violations) {
        ContentStatus status = input.status() != null ? input.status()
                : content.id == null ? ContentStatus.DRAFT : content.status;
        boolean wasPublished = content.status == ContentStatus.PUBLISHED || content.status == ContentStatus.SCHEDULED;
        OffsetDateTime publishedAt = input.publishedAt() != null ? input.publishedAt()
                : content.id != null && wasPublished ? content.publishedAt
                : null;
        OffsetDateTime now = now();
        if (status == ContentStatus.TRASH && content.status != ContentStatus.TRASH) {
            violations.add(new Violation("status", "use DELETE to move content to the trash"));
        } else if (status == ContentStatus.PUBLISHED || status == ContentStatus.SCHEDULED) {
            if (publishedAt == null && status == ContentStatus.SCHEDULED) {
                violations.add(new Violation("publishedAt", "is required for scheduled content"));
            } else if (publishedAt == null) {
                publishedAt = now;
            }
            if (publishedAt != null) {
                status = publishedAt.isAfter(now) ? ContentStatus.SCHEDULED : ContentStatus.PUBLISHED;
            }
        }
        content.status = status;
        content.publishedAt = publishedAt;
    }

    /**
     * A given slug must be valid and free; an empty one keeps the current slug, or for new content
     * is derived from the title and made unique. Top-level pages cannot take reserved system paths
     * (SPEC §8.1).
     */
    private void slug(Content content, String value, List<Violation> violations) {
        String given = value == null ? "" : value.strip();
        if (given.isEmpty() && content.slug != null) {
            given = content.slug;
        }
        if (!given.isEmpty()) {
            if (!Slugs.isValid(given)) {
                violations.add(new Violation("slug",
                        "must consist of lower-case letters, digits and single hyphens (at most "
                                + Slugs.MAX_LENGTH + " characters)"));
            } else if (ContentSlugs.isReserved(content, given)) {
                violations.add(new Violation("slug", "is reserved for a system path"));
            } else if (slugs.isTaken(content, given)) {
                violations.add(new Violation("slug", "is already used"));
            }
            content.slug = given;
            return;
        }
        content.slug = slugs.unique(content, Slugs.fromTitle(content.title == null ? "" : content.title));
    }

    private List<Long> termIds(List<Long> value, List<Violation> violations) {
        if (value == null || value.isEmpty()) {
            return List.of();
        }
        if (value.contains(null)) {
            violations.add(new Violation("termIds", "must not contain empty entries"));
            return List.of();
        }
        List<Long> ids = List.copyOf(new LinkedHashSet<>(value));
        long known = entityManager.createQuery("select count(t) from Term t where t.id in :ids", Long.class)
                .setParameter("ids", ids)
                .getSingleResult();
        if (known != ids.size()) {
            violations.add(new Violation("termIds", "must refer to existing categories and tags"));
        }
        return ids;
    }

    private void replaceTerms(long contentId, List<Long> termIds) {
        entityManager.createQuery("delete from ContentTerm ct where ct.contentId = :id")
                .setParameter("id", contentId)
                .executeUpdate();
        termIds.forEach(termId -> entityManager.persist(ContentTerm.of(contentId, termId)));
    }

    /**
     * Resolves the media of the body and the featured image and sets the latter. A medium the
     * content does not refer to yet must be visible to the viewer in the library, so that nobody
     * unlocks someone else's protected medium through their own content (SPEC §11). Unknown,
     * deleted and invisible media are reported alike.
     *
     * <p>Media that are only linked count as well, but a link is never an error: it refers to the
     * medium if it did before, if the medium is public, or if this save adds the link and the viewer
     * sees the medium. A link that someone else left in the stored text unlocks nothing when an
     * editor, who sees everything, saves it.
     *
     * @param stored the content before this save, null for new content
     */
    private List<Long> media(Viewer viewer, Content content, Content stored, UUID featured, Set<Long> existing,
            List<Violation> violations) {
        content.featuredMediaId = null;
        Set<UUID> bodyIds = content.body == null ? Set.of() : DocumentSchema.mediaIds(content.body);
        Set<UUID> strict = new LinkedHashSet<>(bodyIds);
        if (featured != null) {
            strict.add(featured);
        }
        Set<UUID> storedLinks = stored == null ? Set.of() : linkedMedia(stored.body, stored.bodyLegacyHtml);
        Set<UUID> all = new LinkedHashSet<>(strict);
        all.addAll(linkedMedia(content.body, stored == null ? null : stored.bodyLegacyHtml));
        if (all.isEmpty()) {
            return List.of();
        }
        Map<UUID, Media> found = entityManager.createQuery("from Media m where m.deletedAt is null"
                        + " and m.publicId in :ids", Media.class)
                .setParameter("ids", all)
                .getResultStream()
                .collect(Collectors.toMap(m -> m.publicId, m -> m));
        Condition visible = mediaRules.libraryVisible(viewer);
        Set<Long> visibleIds = new HashSet<>(visible.bind(entityManager.createQuery(
                        "select m.id from Media m where m.publicId in :ids and " + visible.hql(), Long.class))
                .setParameter("ids", all)
                .getResultList());
        List<Long> usable = new ArrayList<>();
        boolean unknownInBody = false;
        for (UUID id : all) {
            Media media = found.get(id);
            boolean mayAdd = media != null && visibleIds.contains(media.id) && (strict.contains(id)
                    || media.visibility == MediaVisibility.PUBLIC || !storedLinks.contains(id));
            if (media != null && (existing.contains(media.id) || mayAdd)) {
                usable.add(media.id);
            } else if (bodyIds.contains(id)) {
                unknownInBody = true;
            }
        }
        if (unknownInBody) {
            violations.add(new Violation("body", "refers to an unknown medium"));
        }
        if (featured != null) {
            Media media = found.get(featured);
            if (media == null || !usable.contains(media.id)) {
                violations.add(new Violation("featuredMediaId", "refers to an unknown medium"));
            } else if (!media.format.isImage()) {
                violations.add(new Violation("featuredMediaId", "must be an image"));
            } else {
                content.featuredMediaId = media.id;
            }
        }
        return usable;
    }

    /** The media linked from the body, or from imported HTML without a body. */
    private static Set<UUID> linkedMedia(JsonNode body, String legacyHtml) {
        return body != null ? DocumentLinks.mediaIds(body) : DocumentLinks.mediaIds(legacyHtml);
    }

    /** The media the stored content refers to. */
    private Set<Long> mediaReferences(Content content) {
        Set<Long> ids = new HashSet<>(entityManager.createQuery(
                        "select cm.mediaId from ContentMedia cm where cm.contentId = :id", Long.class)
                .setParameter("id", content.id)
                .getResultList());
        if (content.featuredMediaId != null) {
            ids.add(content.featuredMediaId);
        }
        return ids;
    }

    private void replaceMedia(long contentId, List<Long> mediaIds) {
        entityManager.createQuery("delete from ContentMedia cm where cm.contentId = :id")
                .setParameter("id", contentId)
                .executeUpdate();
        mediaIds.forEach(mediaId -> entityManager.persist(ContentMedia.of(contentId, mediaId)));
    }

    private void discardAutosave(long contentId, long userId) {
        entityManager.createQuery("delete from ContentAutosave a where a.contentId = :content and a.userId = :user")
                .setParameter("content", contentId)
                .setParameter("user", userId)
                .executeUpdate();
    }

    /** Principals must exist; members can only get read access (SPEC §6.2). */
    private void validateAcl(List<AclEntry> entries) {
        if (entries == null) {
            throw new InvalidInputException("entries", "are required");
        }
        if (entries.size() > MAX_ACL_ENTRIES) {
            throw new InvalidInputException("entries", "must be at most " + MAX_ACL_ENTRIES);
        }
        List<Violation> violations = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            AclEntry entry = entries.get(i);
            String field = "entries[" + i + "]";
            if (entry == null || entry.principalType() == null || entry.principalId() == null
                    || entry.permission() == null) {
                violations.add(new Violation(field, "needs principal type, principal and permission"));
            } else if (!seen.add(entry.principalType() + ":" + entry.principalId())) {
                violations.add(new Violation(field, "duplicates another entry for the same principal"));
            }
        }
        throwIfAny(violations);

        Map<Long, AppUser> principalUsers = users.findByIds(principalIds(entries, PrincipalType.USER));
        Set<Long> groups = groupNames(principalIds(entries, PrincipalType.GROUP)).keySet();
        for (int i = 0; i < entries.size(); i++) {
            AclEntry entry = entries.get(i);
            String field = "entries[" + i + "]";
            if (entry.principalType() == PrincipalType.USER) {
                AppUser user = principalUsers.get(entry.principalId());
                if (user == null) {
                    violations.add(new Violation(field, "refers to an unknown user"));
                } else if (!user.role.isStaff() && entry.permission() != AclPermission.READ) {
                    violations.add(new Violation(field, "members can only get read access"));
                }
            } else if (!groups.contains(entry.principalId())) {
                violations.add(new Violation(field, "refers to an unknown group"));
            }
        }
        throwIfAny(violations);
    }

    private ContentAcls acls(Content content) {
        List<ContentAcl> entries = entityManager.createQuery(
                        "from ContentAcl acl where acl.contentId = :id order by acl.principalType, acl.principalId",
                        ContentAcl.class)
                .setParameter("id", content.id)
                .getResultList();
        Map<Long, AppUser> principalUsers = users.findByIds(entries.stream()
                .filter(e -> e.principalType == PrincipalType.USER).map(e -> e.principalId).collect(Collectors.toSet()));
        Map<Long, String> groups = groupNames(entries.stream()
                .filter(e -> e.principalType == PrincipalType.GROUP).map(e -> e.principalId).collect(Collectors.toSet()));
        return new ContentAcls(content.version, entries.stream().map(e -> new AclGrant(e.principalType, e.principalId,
                        e.principalType == PrincipalType.USER
                                ? Optional.ofNullable(displayName(principalUsers.get(e.principalId))).orElse("#" + e.principalId)
                                : groups.getOrDefault(e.principalId, "#" + e.principalId),
                        e.permission))
                .toList());
    }

    private static Set<Long> principalIds(List<AclEntry> entries, PrincipalType type) {
        return entries.stream().filter(e -> e.principalType() == type).map(AclEntry::principalId)
                .collect(Collectors.toSet());
    }

    private Map<Long, String> groupNames(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return entityManager.createQuery("from UserGroup g where g.id in :ids", UserGroup.class)
                .setParameter("ids", ids)
                .getResultStream()
                .collect(Collectors.toMap(g -> g.id, g -> g.name));
    }

    /** Rights for a page of items, with one query per right instead of one per item. */
    private Map<Long, Permissions> permissions(Viewer viewer, List<Content> items) {
        if (items.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = items.stream().map(c -> c.id).toList();
        Set<Long> writable = idsWhere(ids, accessControl.writable(viewer, "c"));
        Set<Long> deletable = idsWhere(ids, accessControl.deletable(viewer, "c"));
        return items.stream().collect(Collectors.toMap(c -> c.id, c -> {
            boolean write = writable.contains(c.id);
            return new Permissions(write, deletable.contains(c.id), write && AccessControl.mayPublish(viewer),
                    write && accessControl.canManageAccess(viewer, c.authorId));
        }));
    }

    private Set<Long> idsWhere(List<Long> ids, Condition condition) {
        return new HashSet<>(condition.bind(entityManager.createQuery(
                        "select c.id from Content c where c.id in :ids and " + condition.hql(), Long.class))
                .setParameter("ids", ids)
                .getResultList());
    }

    private ContentDetail detail(Viewer viewer, Content content) {
        List<Long> termIds = entityManager.createQuery(
                        "select ct.termId from ContentTerm ct where ct.contentId = :id order by ct.termId", Long.class)
                .setParameter("id", content.id)
                .getResultList();
        String authorName = users.findById(content.authorId).map(ContentEditor::displayName).orElse(null);
        UUID featured = content.featuredMediaId == null ? null : entityManager.createQuery(
                        "select m.publicId from Media m where m.id = :id", UUID.class)
                .setParameter("id", content.featuredMediaId)
                .getSingleResult();
        return new ContentDetail(content.id, content.type, content.status, content.visibility, content.aclInherit,
                content.title, content.slug, content.excerpt, content.body, content.bodyLegacyHtml != null,
                content.authorId, authorName, content.parentId, content.menuOrder, content.layout,
                content.format, content.commentsEnabled, seo(content.seo), featured, content.publishedAt,
                content.createdAt, content.updatedAt, termIds, content.version, permissions(viewer, List.of(content)).get(content.id));
    }

    private static Seo seo(JsonNode seo) {
        if (seo == null || !seo.isObject()) {
            return Seo.EMPTY;
        }
        return new Seo(seo.path("title").asText(null), seo.path("description").asText(null),
                seo.path("canonical").asText(null), seo.has("noindex") ? seo.get("noindex").asBoolean() : null);
    }

    private static String displayName(AppUser user) {
        return user == null ? null : user.displayName;
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static void throwIfAny(List<Violation> violations) {
        if (!violations.isEmpty()) {
            throw new InvalidInputException(violations);
        }
    }

    /** Writes pending changes; a save that raced another one is an outdated version, too. */
    private void flush() {
        try {
            entityManager.flush();
        } catch (OptimisticLockException e) {
            throw new StaleVersionException();
        }
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }
}
