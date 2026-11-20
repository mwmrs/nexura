package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.core.importing.ImportMappings;
import de.mwmrs.nexura.core.importing.ImportedContents;
import de.mwmrs.nexura.core.importing.ImportedRedirects;
import de.mwmrs.nexura.core.importing.ImportedTerms;
import de.mwmrs.nexura.core.importing.Mapping;
import de.mwmrs.nexura.core.importing.Outcome;
import de.mwmrs.nexura.core.redirect.RedirectPaths;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.wp.WpContent;
import de.mwmrs.nexura.importer.wp.WpTerm;
import jakarta.enterprise.context.ApplicationScoped;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Step 8: redirects from the old addresses (SPEC §16.2). For every imported post and page that
 * guests may see, and for every imported category and tag, the address WordPress gave it
 * ({@link WpPermalinks}) is redirected with 301 to its Nexura address if the two differ. Runs
 * after the settings step, which may have taken over the permalink pattern. Plain permalinks
 * ({@code ?p=123}) cannot be redirected, because redirects match paths only.
 */
@ApplicationScoped
public class RedirectsStep implements ImportStep {

    static final String KEPT = "Vorhandene Weiterleitungen (beibehalten)";
    static final String NOT_PUBLIC = "keine Weiterleitung (nicht öffentlich)";

    private final ImportedRedirects redirects;
    private final ImportMappings mappings;

    RedirectsStep(ImportedRedirects redirects, ImportMappings mappings) {
        this.redirects = redirects;
        this.mappings = mappings;
    }

    @Override
    public Step step() {
        return Step.REDIRECTS;
    }

    @Override
    public void run(StepContext context) throws Exception {
        ImportReport.Section report = context.report();
        Map<String, String> options = context.source().options(List.of("permalink_structure", "category_base",
                "tag_base", "home", "default_category"));
        String structure = options.getOrDefault("permalink_structure", "").strip();
        if (structure.isEmpty()) {
            report.skip("WordPress verwendet einfache Permalinks (?p=<ID>); Adressen mit Abfrageparametern"
                    + " lassen sich nicht weiterleiten.");
            return;
        }
        String home = homePath(options.get("home"));

        List<WpTerm> terms = context.source().terms();
        Map<Long, WpTerm> termsById = new HashMap<>();
        Map<Long, WpTerm> termsByTaxonomyId = new HashMap<>();
        terms.forEach(t -> {
            termsById.put(t.termId(), t);
            termsByTaxonomyId.put(t.taxonomyId(), t);
        });
        List<WpContent> contents = context.source().contents();
        Map<Long, WpContent> contentsById = new HashMap<>();
        contents.forEach(c -> contentsById.put(c.id(), c));
        Map<Long, List<Long>> relationships = context.source().termRelationships();
        Map<Long, String> authors = structure.contains("%author%") ? context.source().userNicenames() : Map.of();
        WpTerm defaultCategory = defaultCategory(options.get("default_category"), terms);

        // old path -> (label, new path); collected first, so that no old path hides a live page
        Map<String, String[]> planned = new java.util.LinkedHashMap<>();
        Set<String> newPaths = new HashSet<>();
        for (WpContent content : contents) {
            boolean page = content.type().equals("page");
            Optional<Long> target = target(page ? ImportedContents.PAGE : ImportedContents.POST, content.id());
            if (target.isEmpty()) {
                continue;
            }
            Optional<String> newPath = redirects.publicPath(target.get());
            if (newPath.isEmpty()) {
                report.count(NOT_PUBLIC);
                continue;
            }
            Optional<String> oldPath;
            if (page) {
                oldPath = pageSlugs(content, contentsById).map(slugs -> WpPermalinks.page(structure, slugs));
            } else {
                List<String> category = category(relationships.getOrDefault(content.id(), List.of()),
                        termsByTaxonomyId, termsById, defaultCategory);
                oldPath = WpPermalinks.post(structure, new WpPermalinks.Post(content.id(), content.name(),
                        content.date(), category, authors.get(content.author())));
            }
            String label = (page ? "Seite " : "Beitrag ") + content.id();
            plan(report, planned, newPaths, label, oldPath.map(p -> home + p), newPath.get());
        }

        for (WpTerm term : terms) {
            Optional<Long> target = target(ImportedTerms.TYPE, term.taxonomyId());
            Optional<String> newPath = target.flatMap(redirects::termPath);
            if (newPath.isEmpty()) {
                continue;
            }
            boolean category = term.taxonomy().equals("category");
            List<String> slugs = category ? chain(term, termsById) : List.of(term.slug());
            String oldPath = WpPermalinks.term(structure, options.get(category ? "category_base" : "tag_base"),
                    category ? "category" : "tag", slugs);
            plan(report, planned, newPaths, (category ? "Kategorie " : "Schlagwort ") + term.taxonomyId(),
                    Optional.of(home + oldPath), newPath.get());
        }

        planned.forEach((oldPath, plan) -> {
            String label = plan[0];
            String newPath = plan[1];
            if (newPaths.contains(oldPath)) {
                report.count(Outcome.SKIPPED);
                report.remark("Hinweise", label + ": alte Adresse `" + oldPath + "` ist eine Adresse in Nexura,"
                        + " keine Weiterleitung");
                return;
            }
            Outcome outcome = redirects.put(SYSTEM, oldPath, newPath);
            report.count(outcome);
            if (outcome == Outcome.KEPT) {
                report.remark(KEPT, "`" + oldPath + "` (" + label + ", neu `" + newPath + "`)");
            } else if (outcome == Outcome.SKIPPED) {
                report.remark("Hinweise", label + ": `" + oldPath + "` ist keine mögliche Quelle (Systempfad,"
                        + " ungültig oder Ziel einer anderen Weiterleitung)");
            }
        });
    }

    private static void plan(ImportReport.Section report, Map<String, String[]> planned, Set<String> newPaths,
            String label, Optional<String> oldPath, String newPath) {
        newPaths.add(RedirectPaths.normalize(newPath));
        if (oldPath.isEmpty()) {
            report.count(Outcome.SKIPPED);
            report.remark("Hinweise", label + ": alte Adresse nicht bestimmbar");
            return;
        }
        String path = RedirectPaths.normalize(oldPath.get().length() > 1 ? oldPath.get().replaceAll("/+$", "")
                : oldPath.get());
        if (path.equals(RedirectPaths.normalize(newPath))) {
            report.count("keine Weiterleitung nötig");
            return;
        }
        planned.putIfAbsent(path, new String[] {label, newPath});
    }

    private Optional<Long> target(String type, long sourceId) {
        return mappings.find(SYSTEM, type, Long.toString(sourceId)).map(Mapping::targetId);
    }

    /** Slugs of the page and its ancestors, ancestors first; empty if one has no slug. */
    private static Optional<List<String>> pageSlugs(WpContent page, Map<Long, WpContent> contents) {
        List<String> slugs = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (WpContent c = page; c != null && seen.add(c.id()); c = c.parent() > 0 ? contents.get(c.parent()) : null) {
            if (c.name() == null || c.name().isBlank()) {
                return Optional.empty();
            }
            slugs.addFirst(c.name());
        }
        return Optional.of(slugs);
    }

    /** As {@code get_permalink}: the category with the lowest term ID, with its ancestors. */
    private static List<String> category(List<Long> taxonomyIds, Map<Long, WpTerm> byTaxonomyId,
            Map<Long, WpTerm> byTermId, WpTerm defaultCategory) {
        return taxonomyIds.stream()
                .map(byTaxonomyId::get)
                .filter(t -> t != null && t.taxonomy().equals("category"))
                .min(Comparator.comparingLong(WpTerm::termId))
                .or(() -> Optional.ofNullable(defaultCategory))
                .map(t -> chain(t, byTermId))
                .orElse(List.of());
    }

    private static List<String> chain(WpTerm term, Map<Long, WpTerm> byTermId) {
        List<String> slugs = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (WpTerm t = term; t != null && seen.add(t.termId()); t = t.parent() > 0 ? byTermId.get(t.parent()) : null) {
            slugs.addFirst(t.slug());
        }
        return slugs;
    }

    private static WpTerm defaultCategory(String option, List<WpTerm> terms) {
        if (option == null) {
            return null;
        }
        try {
            long id = Long.parseLong(option.strip());
            return terms.stream().filter(t -> t.termId() == id && t.taxonomy().equals("category")).findFirst()
                    .orElse(null);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** The path of {@code home} without trailing slash, for WordPress in a subdirectory; usually empty. */
    static String homePath(String home) {
        if (home == null || home.isBlank()) {
            return "";
        }
        try {
            String path = new URI(home.strip()).getRawPath();
            return path == null ? "" : path.replaceAll("/+$", "");
        } catch (URISyntaxException e) {
            return "";
        }
    }
}
