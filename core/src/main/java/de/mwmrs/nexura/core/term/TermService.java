package de.mwmrs.nexura.core.term;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.AccessControl;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** Categories and tags. Counters only include content the viewer may read (SPEC §6.3). */
@ApplicationScoped
public class TermService {

    private final EntityManager entityManager;
    private final AccessControl accessControl;
    private final Clock clock;

    TermService(EntityManager entityManager, AccessControl accessControl, Clock clock) {
        this.entityManager = entityManager;
        this.accessControl = accessControl;
        this.clock = clock;
    }

    public Optional<Term> findBySlug(Taxonomy taxonomy, String slug) {
        return entityManager.createQuery("from Term t where t.taxonomy = :taxonomy and t.slug = :slug", Term.class)
                .setParameter("taxonomy", taxonomy)
                .setParameter("slug", slug)
                .getResultStream()
                .findFirst();
    }

    /** Terms of a taxonomy with at least one readable live post, ordered by name. */
    public List<TermCount> withReadableCounts(Viewer viewer, Taxonomy taxonomy) {
        Condition readable = accessControl.readable(viewer, "c");
        List<Object[]> rows = readable.bind(entityManager.createQuery("""
                        select t, count(c) from Term t, ContentTerm ct, Content c
                        where t.taxonomy = :taxonomy and ct.termId = t.id and c.id = ct.contentId
                          and c.type = :post and c.status = :live and c.publishedAt <= :now and %s
                        group by t order by lower(t.name)""".formatted(readable.hql()), Object[].class))
                .setParameter("taxonomy", taxonomy)
                .setParameter("post", ContentType.POST)
                .setParameter("live", ContentStatus.PUBLISHED)
                .setParameter("now", OffsetDateTime.now(clock))
                .getResultList();
        return rows.stream().map(row -> new TermCount((Term) row[0], (Long) row[1])).toList();
    }

    /**
     * Tag cloud scores: terms with readable live posts published in the last {@code days} days
     * (0 = any time), each post weighted by its age (see {@link TermRanking}).
     */
    public List<TermRanking.Scored> scored(Viewer viewer, Taxonomy taxonomy, int days, int halfLifeDays) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (days <= 0 && halfLifeDays <= 0) {
            return withReadableCounts(viewer, taxonomy).stream()
                    .map(count -> new TermRanking.Scored(count.term(), count.count(), count.count()))
                    .toList();
        }
        Condition readable = accessControl.readable(viewer, "c");
        List<Object[]> rows = readable.bind(entityManager.createQuery("""
                        select t, c.publishedAt from Term t, ContentTerm ct, Content c
                        where t.taxonomy = :taxonomy and ct.termId = t.id and c.id = ct.contentId
                          and c.type = :post and c.status = :live and c.publishedAt <= :now
                          and c.publishedAt >= :since and %s""".formatted(readable.hql()), Object[].class))
                .setParameter("taxonomy", taxonomy)
                .setParameter("post", ContentType.POST)
                .setParameter("live", ContentStatus.PUBLISHED)
                .setParameter("now", now)
                .setParameter("since", days > 0 ? now.minusDays(days) : OffsetDateTime.parse("1970-01-01T00:00Z"))
                .getResultList();
        return TermRanking.score(rows.stream()
                .map(row -> Map.entry((Term) row[0], (OffsetDateTime) row[1]))
                .toList(), now, halfLifeDays);
    }

    /** Terms per content ID, ordered by name. The caller has already checked read access. */
    public Map<Long, List<Term>> termsOf(Collection<Long> contentIds) {
        if (contentIds.isEmpty()) {
            return Map.of();
        }
        List<Object[]> rows = entityManager.createQuery("""
                        select ct.contentId, t from ContentTerm ct, Term t
                        where t.id = ct.termId and ct.contentId in :ids order by lower(t.name)""", Object[].class)
                .setParameter("ids", contentIds)
                .getResultList();
        return rows.stream().collect(Collectors.groupingBy(row -> (Long) row[0],
                Collectors.mapping(row -> (Term) row[1], Collectors.toList())));
    }
}
