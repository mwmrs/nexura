package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.editing.StaleVersionException;
import de.mwmrs.nexura.core.editing.Violation;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.link.SiteUrls;
import de.mwmrs.nexura.core.redirect.Redirect;
import de.mwmrs.nexura.core.redirect.RedirectPaths;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.site.ReservedPaths;
import de.mwmrs.nexura.core.site.SafeRedirect;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.transaction.Transactional;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Redirects for the admin (SPEC §5.3, §14). Only editors and admins read and manage them. A source
 * is a path as {@code RedirectFilter} sees it; paths the filter skips and sign-in, account and
 * invitation paths cannot be claimed ({@link ReservedPaths#NOT_REDIRECTABLE}). Redirects to content
 * come from the importer; who does not see the content in the admin does not see the redirect
 * either, because an old path usually contains the slug.
 */
@ApplicationScoped
public class RedirectManager {

    static final int MAX_PATH = RedirectPaths.MAX_PATH;
    private static final Set<Integer> STATUS_CODES = Set.of(301, 302, 410);
    private static final int MAX_HOPS = 32;

    private final EntityManager entityManager;
    private final SiteUrls urls;
    private final ContentEditor contentEditor;
    private final Permalinks permalinks;
    private final SettingsService settings;

    RedirectManager(EntityManager entityManager, SiteUrls urls, ContentEditor contentEditor, Permalinks permalinks,
            SettingsService settings) {
        this.entityManager = entityManager;
        this.urls = urls;
        this.contentEditor = contentEditor;
        this.permalinks = permalinks;
        this.settings = settings;
    }

    /** Redirects ordered by source path, optionally matching a search in source, target or content title. */
    public RedirectList list(Viewer viewer, String search, int page, int size) {
        requireManage(viewer);
        Lists.checkPage(page, size);
        Map<String, Object> parameters = new HashMap<>();
        String where = "1 = 1";
        String like = Lists.likePattern(search);
        if (like != null) {
            where = "(lower(r.sourcePath) like :search escape '\\' or lower(r.targetPath) like :search escape '\\'"
                    + " or exists (select 1 from Content t where t.id = r.contentId"
                    + " and lower(t.title) like :search escape '\\'))";
            parameters.put("search", like);
        }
        Condition filter = visible(viewer).and(new Condition(where, parameters));
        long total = filter.bind(entityManager.createQuery("select count(r) from Redirect r where " + filter.hql(),
                Long.class)).getSingleResult();
        List<RedirectDetail> items = filter.bind(entityManager.createQuery("from Redirect r where " + filter.hql()
                        + " order by r.sourcePath, r.id", Redirect.class))
                .setFirstResult((page - 1) * size)
                .setMaxResults(size)
                // Not getResultStream: detail() queries while the result set would still be open.
                .getResultList()
                .stream()
                .map(this::detail)
                .toList();
        return new RedirectList(items, total, page, size);
    }

    public RedirectDetail get(Viewer viewer, long id) {
        requireManage(viewer);
        return detail(load(viewer, id));
    }

    @Transactional
    public RedirectDetail create(Viewer viewer, RedirectInput input) {
        requireManage(viewer);
        Redirect redirect = new Redirect();
        apply(redirect, input);
        entityManager.persist(redirect);
        flush();
        // created_at comes from the database.
        entityManager.refresh(redirect);
        return detail(redirect);
    }

    /** Replaces source, target and status; the hit counter stays. */
    @Transactional
    public RedirectDetail update(Viewer viewer, long id, long expectedVersion, RedirectInput input) {
        requireManage(viewer);
        Redirect redirect = load(viewer, id);
        requireVersion(redirect.version, expectedVersion);
        apply(redirect, input);
        flush();
        return detail(redirect);
    }

    @Transactional
    public void delete(Viewer viewer, long id, long expectedVersion) {
        requireManage(viewer);
        Redirect redirect = load(viewer, id);
        requireVersion(redirect.version, expectedVersion);
        entityManager.remove(redirect);
        flush();
    }

    // Internals

    private Redirect load(Viewer viewer, long id) {
        Condition visible = visible(viewer);
        return visible.bind(entityManager.createQuery("from Redirect r where r.id = :id and " + visible.hql(),
                        Redirect.class))
                .setParameter("id", id)
                .getResultStream()
                .findFirst()
                .orElseThrow(() -> new UnknownRecordException("redirect"));
    }

    /** Fixed targets, and content the viewer sees in the admin. The alias is {@code r}. */
    private Condition visible(Viewer viewer) {
        Condition content = contentEditor.visible(viewer);
        return new Condition("(r.contentId is null or exists (select 1 from Content c where c.id = r.contentId and "
                + content.hql() + "))", content.parameters());
    }

    /** Validates the input before touching the entity (see {@code TermManager.apply}). */
    private void apply(Redirect redirect, RedirectInput input) {
        List<Violation> violations = new ArrayList<>();
        String source = source(input.sourcePath(), violations);
        if (source != null && isTaken(redirect, source)) {
            violations.add(new Violation("sourcePath", "is already used"));
        }
        Integer status = input.statusCode();
        if (status == null || !STATUS_CODES.contains(status)) {
            violations.add(new Violation("statusCode", "must be 301, 302 or 410"));
        }
        // Absolute addresses of the own site become paths (SPEC §7.2), before validation and loop check.
        String target = input.targetPath() == null || input.targetPath().isBlank() ? null
                : urls.relativize(input.targetPath().strip());
        Long contentId = input.contentId();
        if (contentId != null) {
            contentTarget(redirect, source, status, target, contentId, violations);
        } else if (status != null && status == 410) {
            if (target != null) {
                violations.add(new Violation("targetPath", "must be empty for 410"));
            }
        } else if (target == null) {
            violations.add(new Violation("targetPath", "must not be empty"));
        } else if (!isValidTarget(target)) {
            violations.add(new Violation("targetPath", "must be a path of this site or an http(s) URL"));
        } else if (source != null && createsLoop(redirect, source, target)) {
            violations.add(new Violation("targetPath", "must not lead back to the source"));
        }
        Lists.throwIfAny(violations);

        redirect.sourcePath = source;
        redirect.targetPath = target;
        redirect.contentId = contentId;
        redirect.statusCode = status;
    }

    /** Content targets can only be kept; they are visible to the viewer, who could load the redirect. */
    private void contentTarget(Redirect redirect, String source, Integer status, String target, Long contentId,
            List<Violation> violations) {
        if (!contentId.equals(redirect.contentId)) {
            violations.add(new Violation("contentId", "cannot be set"));
        } else if (status != null && status == 410) {
            violations.add(new Violation("statusCode", "must be 301 or 302 for a redirect to content"));
        } else if (target != null) {
            violations.add(new Violation("targetPath", "must be empty for a redirect to content"));
        } else if (source != null && createsLoop(redirect, source, pathOf(contentId))) {
            violations.add(new Violation("targetPath", "must not lead back to the source"));
        }
    }

    /**
     * The source as {@code RedirectFilter} compares it: an absolute path without trailing slash,
     * query or fragment, in ASCII with upper-case escapes.
     */
    private static String source(String value, List<Violation> violations) {
        String path = value == null ? "" : value.strip();
        if (path.isEmpty()) {
            violations.add(new Violation("sourcePath", "must not be empty"));
            return null;
        }
        if (!RedirectPaths.isValidSource(path)) {
            violations.add(new Violation("sourcePath", "must be a path like /old/page (no trailing slash, query"
                    + " or fragment; other characters than ASCII as %XX)"));
            return null;
        }
        if (ReservedPaths.NOT_REDIRECTABLE.contains(ReservedPaths.firstSegment(path).toLowerCase(Locale.ROOT))) {
            violations.add(new Violation("sourcePath", "is a system path"));
            return null;
        }
        return RedirectPaths.normalize(path);
    }

    private static boolean isValidTarget(String target) {
        if (target.length() > MAX_PATH) {
            return false;
        }
        if (target.startsWith("/")) {
            return SafeRedirect.of(target).equals(target);
        }
        if (target.chars().anyMatch(ch -> ch <= 0x20 || ch >= 0x7f)) {
            return false;
        }
        try {
            URI uri = new URI(target);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            return (scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /** Whether following local targets from {@code target} reaches {@code source} again. */
    private boolean createsLoop(Redirect redirect, String source, String target) {
        Set<String> seen = new HashSet<>();
        String current = target;
        for (int hop = 0; current != null && current.startsWith("/") && hop < MAX_HOPS; hop++) {
            String path = pathOf(current);
            if (path.equals(source)) {
                return true;
            }
            if (!seen.add(path)) {
                return false;
            }
            List<Redirect> next = entityManager.createQuery("from Redirect r"
                            + " where r.sourcePath = :path and r.id <> :id", Redirect.class)
                    .setParameter("path", path)
                    .setParameter("id", redirect.id == null ? -1L : redirect.id)
                    .getResultList();
            current = next.isEmpty() ? null : target(next.getFirst());
        }
        return false;
    }

    /** The path part of a local target, without query, fragment and trailing slashes. */
    private static String pathOf(String target) {
        int end = target.length();
        for (char c : new char[] {'?', '#'}) {
            int index = target.indexOf(c);
            if (index >= 0) {
                end = Math.min(end, index);
            }
        }
        String path = target.substring(0, end).replaceAll("/+$", "");
        return path.isEmpty() ? "/" : RedirectPaths.normalize(path);
    }

    private boolean isTaken(Redirect redirect, String source) {
        return entityManager.createQuery("select count(r) from Redirect r where r.sourcePath = :source"
                        + " and r.id <> :id", Long.class)
                .setParameter("source", source)
                .setParameter("id", redirect.id == null ? -1L : redirect.id)
                .getSingleResult() > 0;
    }

    private RedirectDetail detail(Redirect redirect) {
        Content content = redirect.contentId == null ? null : entityManager.find(Content.class, redirect.contentId);
        return new RedirectDetail(redirect.id, redirect.sourcePath, target(redirect), redirect.contentId,
                content == null ? null : content.title, redirect.statusCode, redirect.hits, redirect.createdAt,
                redirect.version);
    }

    private String target(Redirect redirect) {
        return redirect.contentId == null ? redirect.targetPath : pathOf(redirect.contentId);
    }

    /** The current address of the content; null for a post that was never published. */
    private String pathOf(Long contentId) {
        Content content = entityManager.find(Content.class, contentId);
        if (content == null || (content.type == ContentType.POST && content.publishedAt == null)) {
            return null;
        }
        return permalinks.of(content, settings.site());
    }

    private static void requireManage(Viewer viewer) {
        if (!viewer.isAuthenticated() || (viewer.role() != Role.ADMIN && viewer.role() != Role.EDITOR)) {
            throw new ActionForbiddenException("manage redirects");
        }
    }

    private static void requireVersion(long version, long expected) {
        if (version != expected) {
            throw new StaleVersionException();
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
}
