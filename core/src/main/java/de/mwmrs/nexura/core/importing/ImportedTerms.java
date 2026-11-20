package de.mwmrs.nexura.core.importing;

import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.editing.Slugs;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Creates, links and updates imported categories and tags (SPEC §16.2, step 2). Parents must be
 * imported before their children. A term that existed in Nexura before with the same taxonomy
 * and slug is linked and never changed; if the slug belongs to another imported term, the new one
 * gets a numbered slug. Must run in a transaction.
 */
@ApplicationScoped
public class ImportedTerms {

    public static final String TYPE = "term";
    static final int MAX_NAME = 200;
    static final int MAX_DESCRIPTION = 2000;

    private final EntityManager entityManager;
    private final ImportMappings mappings;
    private final Event<SiteChanged> siteChanged;

    ImportedTerms(EntityManager entityManager, ImportMappings mappings, Event<SiteChanged> siteChanged) {
        this.entityManager = entityManager;
        this.mappings = mappings;
        this.siteChanged = siteChanged;
    }

    public Result upsert(String system, ImportedTerm source) {
        List<String> notes = new ArrayList<>();
        if (!Slugs.isValid(source.slug())) {
            throw new IllegalArgumentException("invalid slug: " + source.slug());
        }
        String name = text(source.name(), MAX_NAME, "Name", notes);
        if (name == null) {
            notes.add("ohne Namen");
            return Result.of(Outcome.SKIPPED, null, notes);
        }
        String description = text(source.description(), MAX_DESCRIPTION, "Beschreibung", notes);

        Optional<Mapping> mapping = mappings.find(system, TYPE, source.sourceId());
        Optional<Term> mapped = mapping.map(m -> entityManager.find(Term.class, m.targetId()));
        if (mapped.isPresent()) {
            if (mapping.get().linked()) {
                return Result.of(Outcome.LINKED, mapped.get().id, notes);
            }
            return update(mapped.get(), source, name, description, notes);
        }
        if (mapping.isPresent()) {
            notes.add("in Nexura gelöscht, neu angelegt");
        }

        Optional<Term> sameSlug = find(source.taxonomy(), source.slug());
        if (sameSlug.isPresent() && !mappings.isTarget(system, TYPE, sameSlug.get().id)) {
            notes.add("mit dem vorhandenen Begriff „" + sameSlug.get().name + "“ verknüpft (gleicher Slug)");
            mappings.put(system, TYPE, source.sourceId(), sameSlug.get().id, true);
            return Result.of(Outcome.LINKED, sameSlug.get().id, notes);
        }

        Term term = new Term();
        term.taxonomy = source.taxonomy();
        term.name = name;
        term.description = description;
        term.slug = uniqueSlug(source.taxonomy(), source.slug(), null);
        if (!term.slug.equals(source.slug())) {
            notes.add("Slug „" + source.slug() + "“ schon vergeben, „" + term.slug + "“ verwendet");
        }
        term.parentId = parent(term, source.parentId(), notes);
        entityManager.persist(term);
        entityManager.flush();
        mappings.put(system, TYPE, source.sourceId(), term.id, false);
        siteChanged.fire(new SiteChanged("term imported"));
        return Result.of(Outcome.CREATED, term.id, notes);
    }

    private Result update(Term term, ImportedTerm source, String name, String description,
            List<String> notes) {
        if (term.taxonomy != source.taxonomy()) {
            notes.add("Taxonomie geändert, nicht aktualisiert");
            return Result.of(Outcome.KEPT, term.id, notes);
        }
        String slug = term.slug;
        if (!slug.equals(source.slug())) {
            Optional<Term> other = find(source.taxonomy(), source.slug());
            if (other.isEmpty()) {
                slug = source.slug();
            } else if (!other.get().id.equals(term.id)) {
                notes.add("neuer Slug „" + source.slug() + "“ schon vergeben, „" + slug + "“ behalten");
            }
        }
        Long parentId = parent(term, source.parentId(), notes);
        boolean changed = !name.equals(term.name) || !Objects.equals(description, term.description)
                || !slug.equals(term.slug) || !Objects.equals(parentId, term.parentId);
        if (!changed) {
            return Result.of(Outcome.UNCHANGED, term.id, notes);
        }
        term.name = name;
        term.description = description;
        term.slug = slug;
        term.parentId = parentId;
        entityManager.flush();
        siteChanged.fire(new SiteChanged("term import updated"));
        return Result.of(Outcome.UPDATED, term.id, notes);
    }

    /** Only categories have parents; a parent that would form a cycle is dropped. */
    private Long parent(Term term, Long parentId, List<String> notes) {
        if (parentId == null) {
            return null;
        }
        Term parent = entityManager.find(Term.class, parentId);
        if (term.taxonomy != Taxonomy.CATEGORY || parent == null || parent.taxonomy != Taxonomy.CATEGORY) {
            notes.add("Elternkategorie nicht gefunden, ohne Elternkategorie übernommen");
            return null;
        }
        if (term.id != null && isAncestorOrSelf(term.id, parentId)) {
            notes.add("Elternkategorie ergäbe einen Kreis, ohne Elternkategorie übernommen");
            return null;
        }
        return parentId;
    }

    private boolean isAncestorOrSelf(long termId, Long candidate) {
        Set<Long> seen = new HashSet<>();
        for (Long id = candidate; id != null && seen.add(id); ) {
            if (id == termId) {
                return true;
            }
            Term t = entityManager.find(Term.class, id);
            id = t == null ? null : t.parentId;
        }
        return false;
    }

    private String uniqueSlug(Taxonomy taxonomy, String slug, Long self) {
        String base = slug.length() > Slugs.MAX_LENGTH - 6 ? slug.substring(0, Slugs.MAX_LENGTH - 6).replaceAll("-+$", "") : slug;
        String candidate = slug;
        for (int i = 2; find(taxonomy, candidate).filter(t -> !t.id.equals(self)).isPresent(); i++) {
            candidate = base + "-" + i;
        }
        return candidate;
    }

    private Optional<Term> find(Taxonomy taxonomy, String slug) {
        return entityManager.createQuery("from Term t where t.taxonomy = ?1 and t.slug = ?2", Term.class)
                .setParameter(1, taxonomy).setParameter(2, slug).getResultStream().findFirst();
    }

    private static String text(String value, int max, String label, List<String> notes) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        if (text.length() > max) {
            notes.add(label + " auf " + max + " Zeichen gekürzt");
            text = text.substring(0, max).strip();
        }
        return text;
    }
}
