package de.mwmrs.nexura.core.importing;

import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.html.UrlPolicy;
import de.mwmrs.nexura.core.link.SiteUrls;
import de.mwmrs.nexura.core.menu.Menu;
import de.mwmrs.nexura.core.menu.MenuItem;
import de.mwmrs.nexura.core.menu.MenuItem.TargetType;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.theme.Theme;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Creates, links and updates imported menus (SPEC §16.2, step 6). A Nexura menu with the same
 * name (ignoring case) is linked and never changed. A second run replaces the items of an
 * imported menu only while it is unchanged in Nexura ({@code menu.version} equals the version
 * after the last import). The limits are those of the admin ({@code MenuManager}): deeper items
 * are lifted to the last level, items beyond the maximum are dropped. Must run in a transaction.
 */
@ApplicationScoped
public class ImportedMenus {

    public static final String TYPE = "menu";
    static final int MAX_NAME = 100;
    static final int MAX_LABEL = 200;
    static final int MAX_URL = 2048;
    static final int MAX_ITEMS = 200;
    static final int MAX_DEPTH = 4;

    /**
     * A menu as read from the source, with resolved targets.
     *
     * @param locations the theme locations it had in the source; the first one the active theme offers and no
     *                  other menu has is set
     */
    public record ImportedMenu(String sourceId, String name, List<String> locations, List<Item> items) {
    }

    /** An item; {@code targetId} for content and terms, {@code url} for links. */
    public record Item(String label, TargetType targetType, Long targetId, String url, boolean openInNewTab,
            List<Item> children) {
    }

    /** An item as stored, for comparing. */
    private record Flat(int depth, String label, TargetType targetType, Long targetId, String url,
            boolean openInNewTab) {
    }

    private final EntityManager entityManager;
    private final ImportMappings mappings;
    private final ThemeRegistry themes;
    private final SettingsService settings;
    private final SiteUrls urls;
    private final Event<SiteChanged> siteChanged;

    ImportedMenus(EntityManager entityManager, ImportMappings mappings, ThemeRegistry themes,
            SettingsService settings, SiteUrls urls, Event<SiteChanged> siteChanged) {
        this.entityManager = entityManager;
        this.mappings = mappings;
        this.themes = themes;
        this.settings = settings;
        this.urls = urls;
        this.siteChanged = siteChanged;
    }

    public Result upsert(String system, ImportedMenu source) {
        List<String> notes = new ArrayList<>();
        String name = source.name() == null ? "" : source.name().strip();
        if (name.isEmpty()) {
            notes.add("ohne Namen");
            return Result.of(Outcome.SKIPPED, null, notes);
        }
        if (name.length() > MAX_NAME) {
            name = name.substring(0, MAX_NAME).strip();
            notes.add("Name auf " + MAX_NAME + " Zeichen gekürzt");
        }

        Optional<Mapping> mapping = mappings.find(system, TYPE, source.sourceId());
        Menu menu = mapping.map(m -> entityManager.find(Menu.class, m.targetId())).orElse(null);
        if (menu != null && mapping.get().linked()) {
            return Result.of(Outcome.LINKED, menu.id, notes);
        }
        if (menu != null && !Objects.equals(mapping.get().targetVersion(), menu.version)) {
            return Result.of(Outcome.KEPT, menu.id, notes);
        }
        if (menu == null) {
            Optional<Menu> sameName = entityManager.createQuery("from Menu m where lower(m.name) = lower(:name)",
                    Menu.class).setParameter("name", name).getResultStream().findFirst();
            if (sameName.isPresent()) {
                mappings.put(system, TYPE, source.sourceId(), sameName.get().id, true);
                return Result.of(Outcome.LINKED, sameName.get().id, notes);
            }
        }

        List<Flat> items = new ArrayList<>();
        flatten(source.items(), 1, items, notes);
        if (items.size() > MAX_ITEMS) {
            notes.add((items.size() - MAX_ITEMS) + " Einträge über der Grenze von " + MAX_ITEMS + " weggelassen");
            items = new ArrayList<>(items.subList(0, MAX_ITEMS));
        }

        Outcome outcome;
        if (menu == null) {
            menu = new Menu();
            menu.name = uniqueName(name);
            menu.location = location(source.locations(), null, notes);
            entityManager.persist(menu);
            insert(menu.id, items);
            outcome = Outcome.CREATED;
        } else {
            String location = menu.location == null ? location(source.locations(), menu.id, notes) : menu.location;
            boolean same = menu.name.equals(name) && Objects.equals(menu.location, location)
                    && stored(menu.id).equals(items);
            if (same) {
                return Result.of(Outcome.UNCHANGED, menu.id, notes);
            }
            if (!menu.name.equals(name)) {
                menu.name = uniqueName(name);
            }
            menu.location = location;
            entityManager.createQuery("delete from MenuItem i where i.menuId = :id")
                    .setParameter("id", menu.id)
                    .executeUpdate();
            insert(menu.id, items);
            menu.version++;
            outcome = Outcome.UPDATED;
        }
        entityManager.flush();
        mappings.put(system, TYPE, source.sourceId(), menu.id, false, menu.version);
        siteChanged.fire(new SiteChanged("menu imported"));
        return Result.of(outcome, menu.id, notes);
    }

    /** Items depth first; levels below {@link #MAX_DEPTH} are lifted to it, invalid items dropped. */
    private void flatten(List<Item> items, int depth, List<Flat> out, List<String> notes) {
        for (Item item : items == null ? List.<Item>of() : items) {
            String label = item.label() == null ? "" : item.label().strip();
            if (label.isEmpty()) {
                notes.add("Eintrag ohne Beschriftung weggelassen");
                continue;
            }
            if (label.length() > MAX_LABEL) {
                label = label.substring(0, MAX_LABEL).strip();
                notes.add("Beschriftung „" + label + "…“ gekürzt");
            }
            String url = null;
            if (item.targetType() == TargetType.URL) {
                url = item.url() == null ? null : urls.relativize(item.url().strip());
                if (url == null || url.isEmpty() || url.length() > MAX_URL || UrlPolicy.check(url).isEmpty()) {
                    notes.add("Eintrag „" + label + "“ mit ungültiger Adresse weggelassen");
                    continue;
                }
            } else if (item.targetId() == null) {
                notes.add("Eintrag „" + label + "“ ohne Ziel weggelassen");
                continue;
            }
            int level = Math.min(depth, MAX_DEPTH);
            if (depth == MAX_DEPTH + 1) {
                notes.add("Eintrag „" + label + "“ liegt tiefer als " + MAX_DEPTH + " Ebenen und wurde angehoben");
            }
            out.add(new Flat(level, label, item.targetType(), item.targetType() == TargetType.URL ? null
                    : item.targetId(), url, item.openInNewTab()));
            flatten(item.children(), depth + 1, out, notes);
        }
    }

    private void insert(long menuId, List<Flat> items) {
        // the last stored item per level; a new item hangs on the one a level above it
        Map<Integer, MenuItem> last = new HashMap<>();
        Map<Long, Integer> positions = new HashMap<>();
        for (Flat flat : items) {
            MenuItem parent = flat.depth() == 1 ? null : last.get(flat.depth() - 1);
            MenuItem item = new MenuItem();
            item.menuId = menuId;
            item.parentId = parent == null ? null : parent.id;
            long key = item.parentId == null ? -1 : item.parentId;
            item.position = positions.merge(key, 1, Integer::sum) - 1;
            item.label = flat.label();
            item.targetType = flat.targetType();
            item.targetId = flat.targetId();
            item.url = flat.url();
            item.openInNewTab = flat.openInNewTab();
            entityManager.persist(item); // IDENTITY: the ID is set at once, children can refer to it
            last.put(flat.depth(), item);
        }
    }

    /** The stored items in the order {@link #flatten} produces. */
    private List<Flat> stored(long menuId) {
        List<MenuItem> all = entityManager.createQuery("from MenuItem i where i.menuId = :id", MenuItem.class)
                .setParameter("id", menuId)
                .getResultList();
        Map<Long, List<MenuItem>> children = new HashMap<>();
        all.forEach(i -> children.computeIfAbsent(i.parentId == null ? -1L : i.parentId, k -> new ArrayList<>()).add(i));
        children.values().forEach(list -> list.sort(Comparator.comparingInt((MenuItem i) -> i.position)
                .thenComparing(i -> i.id)));
        List<Flat> out = new ArrayList<>();
        walk(children, -1L, 1, out);
        return out;
    }

    private static void walk(Map<Long, List<MenuItem>> children, long parent, int depth, List<Flat> out) {
        for (MenuItem item : children.getOrDefault(parent, List.of())) {
            out.add(new Flat(depth, item.label, item.targetType, item.targetId, item.url, item.openInNewTab));
            walk(children, item.id, depth + 1, out);
        }
    }

    /** The first location the active theme offers and no other menu has; null if none. */
    private String location(List<String> locations, Long menuId, List<String> notes) {
        if (locations == null || locations.isEmpty()) {
            return null;
        }
        Optional<Set<String>> offered = offeredLocations();
        if (offered.isEmpty()) {
            notes.add("aktives Theme „" + settings.site().activeTheme() + "“ hier nicht verfügbar;"
                    + " Menüort bitte im Admin zuweisen");
            return null;
        }
        for (String location : locations) {
            if (!offered.get().contains(location)) {
                notes.add("Menüort „" + location + "“ gibt es im aktiven Theme nicht");
                continue;
            }
            boolean taken = !entityManager.createQuery("select m.id from Menu m where m.location = :location"
                            + " and m.id <> :id", Long.class)
                    .setParameter("location", location)
                    .setParameter("id", menuId == null ? -1L : menuId)
                    .getResultList().isEmpty();
            if (taken) {
                notes.add("Menüort „" + location + "“ ist schon belegt");
                continue;
            }
            return location;
        }
        return null;
    }

    /**
     * The menu locations of the active theme; empty if it cannot be loaded here (the importer sees
     * only the built-in theme and the themes directory, if mounted). {@code ThemeRegistry} falls back
     * to the default theme, whose locations would be the wrong ones.
     */
    private Optional<Set<String>> offeredLocations() {
        try {
            Theme theme = themes.active();
            return theme.name().equals(settings.site().activeTheme())
                    ? Optional.of(theme.menuLocations().keySet()) : Optional.empty();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** The name, numbered if another menu has it (names are unique). */
    private String uniqueName(String name) {
        String candidate = name;
        for (int n = 2; isTaken(candidate); n++) {
            String suffix = " (" + n + ")";
            candidate = (name.length() + suffix.length() > MAX_NAME
                    ? name.substring(0, MAX_NAME - suffix.length()) : name) + suffix;
        }
        return candidate;
    }

    private boolean isTaken(String name) {
        return !entityManager.createQuery("select m.id from Menu m where lower(m.name) = lower(:name)", Long.class)
                .setParameter("name", name).getResultList().isEmpty();
    }
}
