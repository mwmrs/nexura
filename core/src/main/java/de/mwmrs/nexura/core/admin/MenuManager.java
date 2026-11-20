package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.cache.SiteChanged;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.ContentStatus;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.editing.ContentEditor;
import de.mwmrs.nexura.core.editing.InvalidInputException;
import de.mwmrs.nexura.core.editing.StaleVersionException;
import de.mwmrs.nexura.core.editing.Violation;
import de.mwmrs.nexura.core.html.UrlPolicy;
import de.mwmrs.nexura.core.link.SiteUrls;
import de.mwmrs.nexura.core.menu.Menu;
import de.mwmrs.nexura.core.menu.MenuItem;
import de.mwmrs.nexura.core.menu.MenuItem.TargetType;
import de.mwmrs.nexura.core.term.Term;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Menus for the admin (SPEC §5.2, §14). Only editors and admins read and manage them. A menu is
 * saved as a whole: the items of an update replace the stored ones, and the menu's version covers
 * them.
 *
 * <p>Content targets follow the rule for media references (SPEC §5.2): a new reference must be
 * content the saving user sees in the admin; references the menu already has stay allowed. Content
 * the viewer does not see is shown as missing, without its title.
 */
@ApplicationScoped
public class MenuManager {

    static final int MAX_NAME = 100;
    static final int MAX_LABEL = 200;
    static final int MAX_URL = 2048;
    static final int MAX_ITEMS = 200;
    /** Levels {@code MenuService} renders. */
    static final int MAX_DEPTH = 4;

    private final EntityManager entityManager;
    private final ContentEditor contentEditor;
    private final ThemeRegistry themes;
    private final Event<SiteChanged> siteChanged;
    private final SiteUrls urls;

    MenuManager(EntityManager entityManager, ContentEditor contentEditor, ThemeRegistry themes,
            Event<SiteChanged> siteChanged, SiteUrls urls) {
        this.siteChanged = siteChanged;
        this.urls = urls;
        this.entityManager = entityManager;
        this.contentEditor = contentEditor;
        this.themes = themes;
    }

    /** Menus ordered by name with their number of items. */
    public MenuList list(Viewer viewer, int page, int size) {
        requireManage(viewer);
        Lists.checkPage(page, size);
        long total = entityManager.createQuery("select count(m) from Menu m", Long.class).getSingleResult();
        List<MenuSummary> items = entityManager.createQuery("select m, (select count(i) from MenuItem i"
                        + " where i.menuId = m.id) from Menu m order by lower(m.name), m.id", Object[].class)
                .setFirstResult((page - 1) * size)
                .setMaxResults(size)
                .getResultStream()
                .map(row -> {
                    Menu menu = (Menu) row[0];
                    return new MenuSummary(menu.id, menu.name, menu.location, (Long) row[1], menu.version);
                })
                .toList();
        return new MenuList(items, total, page, size);
    }

    public MenuDetail get(Viewer viewer, long id) {
        requireManage(viewer);
        return detail(viewer, load(id, false));
    }

    @Transactional
    public MenuDetail create(Viewer viewer, MenuInput input) {
        requireManage(viewer);
        Menu menu = new Menu();
        List<Node> items = validate(viewer, menu, input);
        entityManager.persist(menu);
        insert(menu.id, null, items);
        entityManager.flush();
        siteChanged.fire(new SiteChanged("menu created"));
        return detail(viewer, menu);
    }

    /** Replaces name, location and all items. */
    @Transactional
    public MenuDetail update(Viewer viewer, long id, long expectedVersion, MenuInput input) {
        requireManage(viewer);
        Menu menu = load(id, true);
        requireVersion(menu.version, expectedVersion);
        List<Node> items = validate(viewer, menu, input);
        entityManager.createQuery("delete from MenuItem i where i.menuId = :id")
                .setParameter("id", id)
                .executeUpdate();
        insert(menu.id, null, items);
        menu.version++;
        entityManager.flush();
        siteChanged.fire(new SiteChanged("menu updated"));
        return detail(viewer, menu);
    }

    /** Deletes the menu with its items; its location stays empty until another menu takes it. */
    @Transactional
    public void delete(Viewer viewer, long id, long expectedVersion) {
        requireManage(viewer);
        Menu menu = load(id, true);
        requireVersion(menu.version, expectedVersion);
        entityManager.remove(menu);
        entityManager.flush();
        siteChanged.fire(new SiteChanged("menu deleted"));
    }

    // Internals

    /** A validated item, ready to be stored. */
    private record Node(String label, TargetType targetType, Long targetId, String url, boolean openInNewTab,
            List<Node> children) {
    }

    /** Where a new content reference was given, to report it at the right field. */
    private record Reference(long contentId, String field) {
    }

    /** The row is locked for changes, so that two saves cannot both pass the version check. */
    private Menu load(long id, boolean forUpdate) {
        Menu menu = forUpdate ? entityManager.find(Menu.class, id, LockModeType.PESSIMISTIC_WRITE)
                : entityManager.find(Menu.class, id);
        if (menu == null) {
            throw new UnknownRecordException("menu");
        }
        return menu;
    }

    /**
     * Validates the input before touching the entity (see {@code TermManager.apply}) and applies
     * name and location; returns the items to store.
     */
    private List<Node> validate(Viewer viewer, Menu menu, MenuInput input) {
        List<Violation> violations = new ArrayList<>();
        String name = input.name() == null ? "" : input.name().strip();
        if (name.isEmpty()) {
            violations.add(new Violation("name", "must not be empty"));
        } else if (name.length() > MAX_NAME) {
            violations.add(new Violation("name", "must have at most " + MAX_NAME + " characters"));
        } else if (isTaken(menu, "lower(m.name) = lower(:value)", name)) {
            violations.add(new Violation("name", "is already used"));
        }
        String location = input.location() == null || input.location().isBlank() ? null : input.location().strip();
        if (location != null) {
            // An unchanged location stays allowed, even if the active theme no longer offers it.
            if (!location.equals(menu.location) && !themes.active().menuLocations().containsKey(location)) {
                violations.add(new Violation("location", "is not offered by the active theme"));
            } else if (isTaken(menu, "m.location = :value", location)) {
                violations.add(new Violation("location", "is already used by another menu"));
            }
        }

        Set<Long> existing = menu.id == null ? Set.of() : new HashSet<>(entityManager.createQuery(
                        "select i.targetId from MenuItem i where i.menuId = :id and i.targetType = :content", Long.class)
                .setParameter("id", menu.id)
                .setParameter("content", TargetType.CONTENT)
                .getResultList());
        List<Reference> references = new ArrayList<>();
        Map<Long, List<String>> termFields = new LinkedHashMap<>();
        int[] count = {0};
        List<Node> items = nodes(input.items(), "items", 1, count, existing, references, termFields, violations);

        if (!references.isEmpty()) {
            Set<Long> visible = visibleContent(viewer, references.stream().map(Reference::contentId).toList()).keySet();
            references.stream()
                    .filter(reference -> !visible.contains(reference.contentId()))
                    .forEach(reference -> violations.add(new Violation(reference.field(), "refers to unknown content")));
        }
        if (!termFields.isEmpty()) {
            Set<Long> found = new HashSet<>(entityManager.createQuery("select t.id from Term t where t.id in :ids",
                    Long.class).setParameter("ids", termFields.keySet()).getResultList());
            termFields.forEach((termId, fields) -> {
                if (!found.contains(termId)) {
                    fields.forEach(field -> violations.add(new Violation(field, "refers to an unknown term")));
                }
            });
        }
        Lists.throwIfAny(violations);

        menu.name = name;
        menu.location = location;
        return items;
    }

    /** Validates one level; stops as soon as the item count or depth limit is exceeded. */
    private List<Node> nodes(List<MenuItemInput> inputs, String prefix, int depth, int[] count,
            Set<Long> existing, List<Reference> references, Map<Long, List<String>> termFields,
            List<Violation> violations) {
        if (inputs == null || inputs.isEmpty()) {
            return List.of();
        }
        if (depth > MAX_DEPTH) {
            throw new InvalidInputException(prefix, "must have at most " + MAX_DEPTH + " levels");
        }
        List<Node> nodes = new ArrayList<>();
        for (int index = 0; index < inputs.size(); index++) {
            if (++count[0] > MAX_ITEMS) {
                throw new InvalidInputException("items", "must have at most " + MAX_ITEMS + " entries");
            }
            String field = prefix + "[" + index + "]";
            MenuItemInput input = inputs.get(index);
            if (input == null) {
                violations.add(new Violation(field, "must not be empty"));
                continue;
            }
            String label = input.label() == null ? "" : input.label().strip();
            if (label.isEmpty()) {
                violations.add(new Violation(field + ".label", "must not be empty"));
            } else if (label.length() > MAX_LABEL) {
                violations.add(new Violation(field + ".label", "must have at most " + MAX_LABEL + " characters"));
            }
            Long targetId = null;
            String url = null;
            if (input.targetType() == null) {
                violations.add(new Violation(field + ".targetType", "is required"));
            } else if (input.targetType() == TargetType.URL) {
                // Absolute addresses of the own site are stored as paths (SPEC §7.2).
                url = input.url() == null ? null : urls.relativize(input.url().strip());
                if (url == null || url.isEmpty()) {
                    violations.add(new Violation(field + ".url", "must not be empty"));
                } else if (url.length() > MAX_URL || UrlPolicy.check(url).isEmpty()) {
                    violations.add(new Violation(field + ".url", "must be an http(s) or mailto URL or a path"));
                }
            } else if (input.targetId() == null) {
                violations.add(new Violation(field + ".targetId", "is required"));
            } else {
                targetId = input.targetId();
                if (input.targetType() == TargetType.TERM) {
                    termFields.computeIfAbsent(targetId, id -> new ArrayList<>()).add(field + ".targetId");
                } else if (!existing.contains(targetId)) {
                    references.add(new Reference(targetId, field + ".targetId"));
                }
            }
            List<Node> children = nodes(input.children(), field + ".children", depth + 1, count, existing,
                    references, termFields, violations);
            nodes.add(new Node(label, input.targetType(), targetId, url, Boolean.TRUE.equals(input.openInNewTab()),
                    children));
        }
        return nodes;
    }

    private void insert(long menuId, Long parentId, List<Node> nodes) {
        for (int position = 0; position < nodes.size(); position++) {
            Node node = nodes.get(position);
            MenuItem item = new MenuItem();
            item.menuId = menuId;
            item.parentId = parentId;
            item.position = position;
            item.label = node.label();
            item.targetType = node.targetType();
            item.targetId = node.targetId();
            item.url = node.url();
            item.openInNewTab = node.openInNewTab();
            entityManager.persist(item);
            insert(menuId, item.id, node.children());
        }
    }

    private boolean isTaken(Menu menu, String condition, String value) {
        return entityManager.createQuery("select count(m) from Menu m where " + condition + " and m.id <> :id",
                        Long.class)
                .setParameter("value", value)
                .setParameter("id", menu.id == null ? -1L : menu.id)
                .getSingleResult() > 0;
    }

    /** Title, type and status of the content among {@code ids} the viewer sees in the admin. */
    private Map<Long, MenuTarget> visibleContent(Viewer viewer, Collection<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        Condition visible = contentEditor.visible(viewer);
        return visible.bind(entityManager.createQuery("select c.id, c.title, c.type, c.status from Content c"
                        + " where c.id in :ids and " + visible.hql(), Object[].class))
                .setParameter("ids", ids)
                .getResultStream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> new MenuTarget((String) row[1],
                        ((ContentType) row[2]).code(), ((ContentStatus) row[3]).code(), false)));
    }

    private MenuDetail detail(Viewer viewer, Menu menu) {
        List<MenuItem> items = entityManager.createQuery(
                        "from MenuItem i where i.menuId = :menu order by i.position, i.id", MenuItem.class)
                .setParameter("menu", menu.id)
                .getResultList();
        Map<Long, MenuTarget> contents = visibleContent(viewer, idsOf(items, TargetType.CONTENT));
        List<Long> termIds = idsOf(items, TargetType.TERM);
        Map<Long, MenuTarget> terms = termIds.isEmpty() ? Map.of() : entityManager
                .createQuery("from Term t where t.id in :ids", Term.class)
                .setParameter("ids", termIds)
                .getResultStream()
                .collect(Collectors.toMap(t -> t.id, t -> new MenuTarget(t.name, t.taxonomy.code(), null, false)));
        Map<Long, List<MenuItem>> byParent = new HashMap<>();
        items.stream().filter(i -> i.parentId != null)
                .forEach(i -> byParent.computeIfAbsent(i.parentId, key -> new ArrayList<>()).add(i));
        Function<MenuItem, MenuTarget> target = item -> switch (item.targetType) {
            case CONTENT -> contents.getOrDefault(item.targetId, MenuTarget.MISSING);
            case TERM -> terms.getOrDefault(item.targetId, MenuTarget.MISSING);
            case URL -> null;
        };
        List<MenuItem> roots = items.stream().filter(i -> i.parentId == null).toList();
        return new MenuDetail(menu.id, menu.name, menu.location, details(roots, byParent, target), menu.version);
    }

    private static List<MenuItemDetail> details(List<MenuItem> items, Map<Long, List<MenuItem>> byParent,
            Function<MenuItem, MenuTarget> target) {
        return items.stream()
                .map(item -> new MenuItemDetail(item.label, item.targetType, item.targetId, item.url,
                        item.openInNewTab, target.apply(item),
                        details(byParent.getOrDefault(item.id, List.of()), byParent, target)))
                .toList();
    }

    private static List<Long> idsOf(List<MenuItem> items, TargetType type) {
        return items.stream().filter(i -> i.targetType == type).map(i -> i.targetId).distinct().toList();
    }

    private static void requireManage(Viewer viewer) {
        if (!viewer.isAuthenticated() || (viewer.role() != Role.ADMIN && viewer.role() != Role.EDITOR)) {
            throw new ActionForbiddenException("manage menus");
        }
    }

    private static void requireVersion(long version, long expected) {
        if (version != expected) {
            throw new StaleVersionException();
        }
    }
}
