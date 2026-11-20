package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.core.editing.Slugs;
import de.mwmrs.nexura.core.importing.ImportedTerm;
import de.mwmrs.nexura.core.importing.ImportedTerms;
import de.mwmrs.nexura.core.importing.Outcome;
import de.mwmrs.nexura.core.importing.Result;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.wp.WpTerm;
import de.mwmrs.nexura.importer.wp.WpText;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Step 2: categories (with hierarchy) and tags (SPEC §16.2). Parents are imported before their
 * children; a parent cycle in the source is broken and reported. Slugs are percent-decoded and,
 * if still not valid, transliterated; every changed slug is reported (the old URLs get redirects
 * in M7.4).
 */
@ApplicationScoped
public class TermsStep implements ImportStep {

    private final ImportedTerms terms;

    TermsStep(ImportedTerms terms) {
        this.terms = terms;
    }

    @Override
    public Step step() {
        return Step.TERMS;
    }

    @Override
    public void run(StepContext context) throws Exception {
        ImportReport.Section report = context.report();
        List<WpTerm> source = context.source().terms();
        Map<Long, WpTerm> categories = new HashMap<>();
        source.stream().filter(t -> t.taxonomy().equals("category")).forEach(t -> categories.put(t.termId(), t));

        Map<Long, Long> imported = new HashMap<>();
        for (WpTerm term : order(source, categories, report)) {
            String label = label(term);
            Taxonomy taxonomy = term.taxonomy().equals("category") ? Taxonomy.CATEGORY : Taxonomy.TAG;
            String slug = slug(term);
            if (!slug.equals(term.slug())) {
                report.remark("Geänderte Slugs", label + ": „" + term.slug() + "“ → „" + slug + "“");
            }
            Long parent = null;
            if (taxonomy == Taxonomy.CATEGORY && term.parent() != 0) {
                WpTerm wpParent = categories.get(term.parent());
                parent = wpParent == null ? null : imported.get(wpParent.taxonomyId());
                if (wpParent == null) {
                    report.remark("Hinweise", label + ": Elternkategorie " + term.parent() + " fehlt in WordPress");
                }
            }
            Result result = terms.upsert(SYSTEM, new ImportedTerm(
                    Long.toString(term.taxonomyId()),
                    taxonomy,
                    WpText.decodeEntities(term.name()),
                    slug,
                    WpText.plainText(term.description()),
                    parent));
            report.count(result.outcome());
            result.notes().forEach(note -> report.remark(
                    result.outcome() == Outcome.LINKED ? "Verknüpft" : "Hinweise", label + ": " + note));
            if (result.targetId() != null) {
                imported.put(term.taxonomyId(), result.targetId());
            }
        }
    }

    /** Tags as they come, categories with every parent before its children. */
    private static List<WpTerm> order(List<WpTerm> source, Map<Long, WpTerm> categories, ImportReport.Section report) {
        Set<WpTerm> ordered = new LinkedHashSet<>();
        for (WpTerm term : source) {
            if (term.taxonomy().equals("category")) {
                List<WpTerm> chain = new ArrayList<>();
                Set<Long> seen = new HashSet<>();
                for (WpTerm t = term; t != null && !ordered.contains(t); t = categories.get(t.parent())) {
                    if (!seen.add(t.termId())) {
                        // the topmost one of the chain is imported first and gets no parent
                        report.remark("Hinweise", label(chain.getLast()) + ": Kategorien verweisen im Kreis"
                                + " aufeinander, ohne Elternkategorie übernommen");
                        break;
                    }
                    chain.add(t);
                }
                for (int i = chain.size() - 1; i >= 0; i--) {
                    ordered.add(chain.get(i));
                }
            } else {
                ordered.add(term);
            }
        }
        return new ArrayList<>(ordered);
    }

    static String slug(WpTerm term) {
        String decoded = WpText.percentDecode(term.slug() == null ? "" : term.slug());
        if (Slugs.isValid(decoded)) {
            return decoded;
        }
        String slug = Slugs.fromTitle(decoded);
        if (slug.isEmpty()) {
            slug = Slugs.fromTitle(WpText.decodeEntities(term.name() == null ? "" : term.name()));
        }
        return slug.isEmpty() ? "begriff-" + term.taxonomyId() : slug;
    }

    private static String label(WpTerm term) {
        return (term.taxonomy().equals("category") ? "Kategorie " : "Schlagwort ") + term.taxonomyId()
                + " („" + WpText.decodeEntities(term.name()) + "“)";
    }
}
