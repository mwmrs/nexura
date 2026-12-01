package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.importing.ImportMappings;
import de.mwmrs.nexura.core.importing.ImportedContents;
import de.mwmrs.nexura.core.importing.ImportedMedia;
import de.mwmrs.nexura.core.importing.ImportedMenus;
import de.mwmrs.nexura.core.importing.ImportedTerms;
import de.mwmrs.nexura.core.importing.Mapping;
import de.mwmrs.nexura.core.importing.Result;
import de.mwmrs.nexura.core.menu.MenuItem.TargetType;
import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.wp.PhpFormatException;
import de.mwmrs.nexura.importer.wp.PhpUnserializer;
import de.mwmrs.nexura.importer.wp.WpContent;
import de.mwmrs.nexura.importer.wp.WpMenu;
import de.mwmrs.nexura.importer.wp.WpMenuItem;
import de.mwmrs.nexura.importer.wp.WpTerm;
import de.mwmrs.nexura.importer.wp.WpText;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Step 6: classic menus (SPEC §16.2). Pages and posts become content items, categories and tags
 * term items, custom links URL items (own addresses as paths). Items whose target was not
 * imported are dropped with their children. A menu gets the location it had in the active
 * WordPress theme ({@code nav_menu_locations}) if the active Nexura theme has one of that name
 * and it is free. Block navigation menus ({@code wp_navigation}) are only reported.
 */
@ApplicationScoped
public class MenusStep implements ImportStep {

    static final String DROPPED = "Weggelassene Einträge";

    private final ImportedMenus menus;
    private final ImportMappings mappings;
    private final ImportedMedia media;
    private final Optional<String> baseUrl;

    MenusStep(ImportedMenus menus, ImportMappings mappings, ImportedMedia media, NexuraConfig config) {
        this.menus = menus;
        this.mappings = mappings;
        this.media = media;
        this.baseUrl = config.site().baseUrl();
    }

    @Override
    public Step step() {
        return Step.MENUS;
    }

    @Override
    public void run(StepContext context) throws Exception {
        ImportReport.Section report = context.report();
        Map<String, String> options = context.source().options(List.of("home", "siteurl", "stylesheet"));
        WpLinks links = new WpLinks(mappings, media, WpLinks.origins(context.options().siteUrl(), options, baseUrl),
                List.of(), List.of());
        Map<Long, List<String>> locations = locations(context, options.get("stylesheet"), report);
        Map<Long, WpTerm> terms = new HashMap<>();
        context.source().terms().forEach(t -> terms.put(t.termId(), t));
        Map<Long, WpContent> contents = new HashMap<>();
        context.source().contents().forEach(c -> contents.put(c.id(), c));
        Targets targets = new Targets(terms, contents, links);

        for (WpMenu menu : context.source().menus()) {
            String label = "Menü „" + WpText.decodeEntities(menu.name()) + "“";
            List<String> dropped = new ArrayList<>();
            List<ImportedMenus.Item> items = items(menu.items(), targets, dropped);
            Result result = menus.upsert(SYSTEM, new ImportedMenus.ImportedMenu(Long.toString(menu.termId()),
                    WpText.decodeEntities(menu.name()), locations.getOrDefault(menu.termId(), List.of()), items));
            report.count(result.outcome());
            result.notes().forEach(note -> report.remark("Hinweise", label + ": " + note));
            dropped.forEach(text -> report.remark(DROPPED, label + ": " + text));
        }
        int navigations = context.source().navigationCount();
        if (navigations > 0) {
            report.remark("Nicht übernommen", navigations + " Navigationsmenüs des Block-Editors (wp_navigation);"
                    + " bitte bei Bedarf in Nexura als Menü anlegen");
        }
    }

    /** The items as a tree; items without an importable target are dropped with their children. */
    private List<ImportedMenus.Item> items(List<WpMenuItem> source, Targets targets, List<String> dropped) {
        Set<Long> ids = new HashSet<>();
        source.forEach(i -> ids.add(i.id()));
        Map<Long, List<WpMenuItem>> children = new LinkedHashMap<>();
        for (WpMenuItem item : source) {
            // an item whose parent is not in this menu goes to the top level
            long parent = item.parent() > 0 && ids.contains(item.parent()) && item.parent() != item.id() ? item.parent() : 0;
            children.computeIfAbsent(parent, k -> new ArrayList<>()).add(item);
        }
        return tree(children, 0, targets, dropped, new HashSet<>());
    }

    private List<ImportedMenus.Item> tree(Map<Long, List<WpMenuItem>> children, long parent, Targets targets,
            List<String> dropped, Set<Long> seen) {
        List<ImportedMenus.Item> items = new ArrayList<>();
        for (WpMenuItem item : children.getOrDefault(parent, List.of())) {
            if (!seen.add(item.id())) {
                continue;
            }
            Optional<ImportedMenus.Item> resolved = targets.resolve(item);
            if (resolved.isEmpty()) {
                int below = count(children, item.id(), new HashSet<>());
                String title = item.title() == null || item.title().isBlank() ? "#" + item.id()
                        : "„" + WpText.decodeEntities(item.title()).strip() + "“";
                dropped.add("Eintrag " + title + ": Ziel nicht importiert (" + item.object() + " " + item.objectId()
                        + ")" + (below == 1 ? ", mit einem Untereintrag" : below > 1 ? ", mit " + below + " Untereinträgen" : ""));
                continue;
            }
            ImportedMenus.Item i = resolved.get();
            items.add(new ImportedMenus.Item(i.label(), i.targetType(), i.targetId(), i.url(), i.openInNewTab(),
                    tree(children, item.id(), targets, dropped, seen)));
        }
        return items;
    }

    private static int count(Map<Long, List<WpMenuItem>> children, long parent, Set<Long> seen) {
        int n = 0;
        for (WpMenuItem item : children.getOrDefault(parent, List.of())) {
            if (seen.add(item.id())) {
                n += 1 + count(children, item.id(), seen);
            }
        }
        return n;
    }

    /** Menu term ID → location names, from the theme mods of the active WordPress theme. */
    private static Map<Long, List<String>> locations(StepContext context, String stylesheet,
            ImportReport.Section report) throws Exception {
        Map<Long, List<String>> locations = new HashMap<>();
        if (stylesheet == null || stylesheet.isBlank()) {
            return locations;
        }
        String mods = context.source().options(List.of("theme_mods_" + stylesheet.strip()))
                .get("theme_mods_" + stylesheet.strip());
        if (mods == null || !PhpUnserializer.looksSerialized(mods)) {
            return locations;
        }
        try {
            if (PhpUnserializer.unserialize(mods) instanceof Map<?, ?> map
                    && map.get("nav_menu_locations") instanceof Map<?, ?> assigned) {
                assigned.forEach((location, menu) -> {
                    if (location instanceof String name && menu instanceof Long id && id > 0) {
                        locations.computeIfAbsent(id, k -> new ArrayList<>()).add(name);
                    }
                });
            }
        } catch (PhpFormatException e) {
            report.remark("Hinweise", "Menüorte des Themes „" + stylesheet + "“ nicht lesbar");
        }
        return locations;
    }

    /** Resolves the target of one item. */
    private final class Targets {

        private final Map<Long, WpTerm> terms;
        private final Map<Long, WpContent> contents;
        private final WpLinks links;

        Targets(Map<Long, WpTerm> terms, Map<Long, WpContent> contents, WpLinks links) {
            this.terms = terms;
            this.contents = contents;
            this.links = links;
        }

        Optional<ImportedMenus.Item> resolve(WpMenuItem item) {
            String title = item.title() == null ? "" : WpText.decodeEntities(item.title()).strip();
            boolean newTab = "_blank".equals(item.target());
            String type = item.type() == null ? "" : item.type();
            String object = item.object() == null ? "" : item.object();
            if (type.equals("post_type") && (object.equals("page") || object.equals("post"))) {
                String mappingType = object.equals("page") ? ImportedContents.PAGE : ImportedContents.POST;
                Optional<Long> id = mappings.find(SYSTEM, mappingType, Long.toString(item.objectId()))
                        .map(Mapping::targetId);
                WpContent content = contents.get(item.objectId());
                String label = !title.isEmpty() || content == null ? title : WpText.decodeEntities(content.title()).strip();
                return id.map(target -> new ImportedMenus.Item(label, TargetType.CONTENT, target, null, newTab, List.of()));
            }
            if (type.equals("taxonomy") && (object.equals("category") || object.equals("post_tag"))) {
                WpTerm term = terms.get(item.objectId());
                if (term == null) {
                    return Optional.empty();
                }
                String label = title.isEmpty() ? WpText.decodeEntities(term.name()).strip() : title;
                return mappings.find(SYSTEM, ImportedTerms.TYPE, Long.toString(term.taxonomyId()))
                        .map(m -> new ImportedMenus.Item(label, TargetType.TERM, m.targetId(), null, newTab, List.of()));
            }
            if (type.equals("custom") && item.url() != null && !item.url().isBlank()) {
                return Optional.of(new ImportedMenus.Item(title, TargetType.URL, null, path(links.relativize(item.url().strip())),
                        newTab, List.of()));
            }
            return Optional.empty();
        }
    }

    /** Local paths without trailing slash (Nexura redirects it away); other URLs unchanged. */
    static String path(String url) {
        if (!url.startsWith("/") || url.startsWith("//")) {
            return url;
        }
        int end = url.length();
        for (char c : new char[] {'?', '#'}) {
            int i = url.indexOf(c);
            if (i >= 0 && i < end) {
                end = i;
            }
        }
        String path = url.substring(0, end);
        String rest = url.substring(end);
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path + rest;
    }
}
