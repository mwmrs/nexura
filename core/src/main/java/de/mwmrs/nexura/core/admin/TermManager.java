package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.content.AccessControl;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.Slugs;
import de.mwmrs.nexura.core.editing.StaleVersionException;
import de.mwmrs.nexura.core.editing.Violation;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.transaction.Transactional;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Categories and tags for the admin (SPEC §5.2, §14). Everyone from contributor up reads them to
 * assign them to content; creating, changing and deleting is for editors and admins (SPEC §6.1).
 * Post counters only include live content the viewer may read (SPEC §6.3).
 */
@ApplicationScoped
public class TermManager {

    static final int MAX_NAME = 200;
    static final int MAX_DESCRIPTION = 2000;
    private static final int MAX_DEPTH = 64;

    private final EntityManager entityManager;
    private final AccessControl accessControl;
    private final Clock clock;
    private final Event<SiteChanged> siteChanged;

    TermManager(EntityManager entityManager, AccessControl accessControl, Clock clock,
            Event<SiteChanged> siteChanged) {
        this.siteChanged = siteChanged;
        this.entityManager = entityManager;
        this.accessControl = accessControl;
        this.clock = clock;
    }

    /** Terms ordered by name, optionally of one taxonomy and matching a search in the name. */
    public TermList list(Viewer viewer, Taxonomy taxonomy, String search, int page, int size) {
        requireStaff(viewer);
        Lists.checkPage(page, size);
        Map<String, Object> parameters = new HashMap<>();
        StringBuilder where = new StringBuilder("1 = 1");
        if (taxonomy != null) {
            where.append(" and t.taxonomy = :taxonomy");
            parameters.put("taxonomy", taxonomy);
        }
        String like = Lists.likePattern(search);
        if (like != null) {
            where.append(" and lower(t.name) like :search escape '\\'");
            parameters.put("search", like);
        }
        Condition filter = new Condition(where.toString(), parameters);
        long total = filter.bind(entityManager.createQuery("select count(t) from Term t where " + filter.hql(),
                Long.class)).getSingleResult();
        Condition count = postCount(viewer);
        List<Object[]> rows = count.bind(filter.bind(entityManager.createQuery("select t, " + count.hql()
                        + " from Term t where " + filter.hql() + " order by lower(t.name), t.id", Object[].class)))
                .setFirstResult((page - 1) * size)
                .setMaxResults(size)
                .getResultList();
        List<TermDetail> items = rows.stream().map(row -> detail((Term) row[0], (Long) row[1])).toList();
        return new TermList(items, total, page, size);
    }

    public TermDetail get(Viewer viewer, long id) {
        requireStaff(viewer);
        return detail(viewer, load(id));
    }

    @Transactional
    public TermDetail create(Viewer viewer, TermInput input) {
        requireManage(viewer);
        if (input.taxonomy() == null) {
            throw new InvalidInputException("taxonomy", "is required");
        }
        Term term = new Term();
        term.taxonomy = input.taxonomy();
        apply(term, input);
        entityManager.persist(term);
        flush();
        siteChanged.fire(new SiteChanged("term created"));
        return detail(viewer, term);
    }

    /** Replaces name, slug, description and parent. */
    @Transactional
    public TermDetail update(Viewer viewer, long id, long expectedVersion, TermInput input) {
        requireManage(viewer);
        Term term = load(id);
        requireVersion(term.version, expectedVersion);
        if (input.taxonomy() != null && input.taxonomy() != term.taxonomy) {
            throw new InvalidInputException("taxonomy", "cannot be changed");
        }
        apply(term, input);
        flush();
        siteChanged.fire(new SiteChanged("term updated"));
        return detail(viewer, term);
    }

    /** Deletes the term and its assignments; sub-categories move up to the deleted term's parent. */
    @Transactional
    public void delete(Viewer viewer, long id, long expectedVersion) {
        requireManage(viewer);
        Term term = load(id);
        requireVersion(term.version, expectedVersion);
        entityManager.createQuery("update Term t set t.parentId = :parent, t.version = t.version + 1"
                        + " where t.parentId = :id")
                .setParameter("parent", term.parentId)
                .setParameter("id", id)
                .executeUpdate();
        entityManager.createQuery("delete from ContentTerm ct where ct.termId = :id")
                .setParameter("id", id)
                .executeUpdate();
        entityManager.remove(term);
        flush();
        siteChanged.fire(new SiteChanged("term deleted"));
    }

    // Internals

    private Term load(long id) {
        Term term = entityManager.find(Term.class, id);
        if (term == null) {
            throw new UnknownRecordException("term");
        }
        return term;
    }

    /**
     * Validates the input before touching the entity: the queries in between would otherwise flush
     * half-applied changes.
     */
    private void apply(Term term, TermInput input) {
        List<Violation> violations = new ArrayList<>();
        String name = input.name() == null ? "" : input.name().strip();
        if (name.isEmpty()) {
            violations.add(new Violation("name", "must not be empty"));
        } else if (name.length() > MAX_NAME) {
            violations.add(new Violation("name", "must have at most " + MAX_NAME + " characters"));
        }
        String description = input.description() == null || input.description().isBlank() ? null
                : input.description().strip();
        if (description != null && description.length() > MAX_DESCRIPTION) {
            violations.add(new Violation("description", "must have at most " + MAX_DESCRIPTION + " characters"));
        }
        Long parentId = input.parentId();
        if (parentId != null) {
            Term parent = entityManager.find(Term.class, parentId);
            if (term.taxonomy != Taxonomy.CATEGORY) {
                violations.add(new Violation("parentId", "only categories have a parent"));
            } else if (parent == null || parent.taxonomy != Taxonomy.CATEGORY) {
                violations.add(new Violation("parentId", "must be an existing category"));
            } else if (term.id != null && isAncestorOrSelf(term.id, parentId)) {
                violations.add(new Violation("parentId",
                        "must not be the category itself or one of its sub-categories"));
            }
        }
        String slug = slug(term, input.slug(), name, violations);
        Lists.throwIfAny(violations);

        term.name = name;
        term.slug = slug;
        term.description = description;
        term.parentId = parentId;
    }

    /** A given slug must be valid and free; an empty one keeps the current slug or is derived from the name. */
    private String slug(Term term, String value, String name, List<Violation> violations) {
        String given = value == null ? "" : value.strip();
        if (given.isEmpty() && term.slug != null) {
            given = term.slug;
        }
        if (!given.isEmpty()) {
            if (!Slugs.isValid(given)) {
                violations.add(new Violation("slug",
                        "must consist of lower-case letters, digits and single hyphens (at most "
                                + Slugs.MAX_LENGTH + " characters)"));
            } else if (isTaken(term, given)) {
                violations.add(new Violation("slug", "is already used"));
            }
            return given;
        }
        String base = Slugs.fromTitle(name);
        if (base.isEmpty()) {
            base = term.taxonomy == Taxonomy.CATEGORY ? "kategorie" : "schlagwort";
        }
        base = base.substring(0, Math.min(base.length(), Slugs.MAX_LENGTH - 6));
        String candidate = base;
        for (int n = 2; isTaken(term, candidate); n++) {
            candidate = base + "-" + n;
        }
        return candidate;
    }

    private boolean isTaken(Term term, String slug) {
        return entityManager.createQuery("select count(t) from Term t where t.taxonomy = :taxonomy"
                        + " and t.slug = :slug and t.id <> :id", Long.class)
                .setParameter("taxonomy", term.taxonomy)
                .setParameter("slug", slug)
                .setParameter("id", term.id == null ? -1L : term.id)
                .getSingleResult() > 0;
    }

    private boolean isAncestorOrSelf(long id, long termId) {
        Long current = termId;
        for (int depth = 0; current != null && depth < MAX_DEPTH; depth++) {
            if (current == id) {
                return true;
            }
            List<Long> parent = entityManager.createQuery("select t.parentId from Term t where t.id = :id", Long.class)
                    .setParameter("id", current)
                    .getResultList();
            current = parent.isEmpty() ? null : parent.getFirst();
        }
        return current != null;
    }

    /** Subquery for the number of live posts of term {@code t} that the viewer may read. */
    private Condition postCount(Viewer viewer) {
        Condition readable = accessControl.readable(viewer, "c");
        Map<String, Object> parameters = new HashMap<>(readable.parameters());
        parameters.put("tPost", ContentType.POST);
        parameters.put("tLive", ContentStatus.PUBLISHED);
        parameters.put("tNow", OffsetDateTime.now(clock));
        return new Condition("(select count(c) from ContentTerm ct, Content c where ct.termId = t.id"
                + " and c.id = ct.contentId and c.type = :tPost and c.status = :tLive and c.publishedAt <= :tNow"
                + " and " + readable.hql() + ")", parameters);
    }

    private TermDetail detail(Viewer viewer, Term term) {
        Condition count = postCount(viewer);
        long posts = count.bind(entityManager.createQuery("select " + count.hql() + " from Term t where t.id = :id",
                        Long.class))
                .setParameter("id", term.id)
                .getSingleResult();
        return detail(term, posts);
    }

    private static TermDetail detail(Term term, long posts) {
        return new TermDetail(term.id, term.taxonomy, term.name, term.slug, term.description, term.parentId, posts,
                term.version);
    }

    private static void requireStaff(Viewer viewer) {
        if (!viewer.isAuthenticated() || !viewer.role().isStaff()) {
            throw new ActionForbiddenException("read terms");
        }
    }

    private static void requireManage(Viewer viewer) {
        if (!viewer.isAuthenticated() || (viewer.role() != Role.ADMIN && viewer.role() != Role.EDITOR)) {
            throw new ActionForbiddenException("manage terms");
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
