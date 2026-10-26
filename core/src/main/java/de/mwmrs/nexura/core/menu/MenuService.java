package de.mwmrs.nexura.core.menu;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.html.UrlPolicy;
import de.mwmrs.nexura.core.menu.MenuEntry.Target;
import de.mwmrs.nexura.core.term.Term;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Menus per location. Items pointing to content the viewer may not read are left out, together
 * with their children (SPEC §5.2).
 */
@ApplicationScoped
public class MenuService {

    private final EntityManager entityManager;
    private final ContentService contentService;

    MenuService(EntityManager entityManager, ContentService contentService) {
        this.entityManager = entityManager;
        this.contentService = contentService;
    }

    public List<MenuEntry> forLocation(String location, Viewer viewer) {
        Optional<Menu> menu = entityManager.createQuery("from Menu m where m.location = :location", Menu.class)
                .setParameter("location", location)
                .getResultStream()
                .findFirst();
        if (menu.isEmpty()) {
            return List.of();
        }
        List<MenuItem> items = entityManager.createQuery(
                        "from MenuItem i where i.menuId = :menu order by i.position, i.id", MenuItem.class)
                .setParameter("menu", menu.get().id)
                .getResultList();

        Map<Long, Content> contents = contentService.readableLive(viewer, idsOf(items, MenuItem.TargetType.CONTENT))
                .stream().collect(Collectors.toMap(c -> c.id, Function.identity()));
        List<Long> termIds = idsOf(items, MenuItem.TargetType.TERM);
        Map<Long, Term> terms = termIds.isEmpty() ? Map.of() : entityManager
                .createQuery("from Term t where t.id in :ids", Term.class)
                .setParameter("ids", termIds)
                .getResultStream()
                .collect(Collectors.toMap(t -> t.id, Function.identity()));

        Map<Long, List<MenuItem>> byParent = items.stream()
                .filter(i -> i.parentId != null)
                .collect(Collectors.groupingBy(i -> i.parentId));
        List<MenuItem> roots = items.stream().filter(i -> i.parentId == null).toList();
        return build(roots, byParent, contents, terms, 0);
    }

    private static List<MenuEntry> build(List<MenuItem> items, Map<Long, List<MenuItem>> byParent,
            Map<Long, Content> contents, Map<Long, Term> terms, int depth) {
        List<MenuEntry> entries = new ArrayList<>();
        for (MenuItem item : items) {
            Target target = switch (item.targetType) {
                case CONTENT -> contents.containsKey(item.targetId)
                        ? new MenuEntry.ContentTarget(contents.get(item.targetId)) : null;
                case TERM -> terms.containsKey(item.targetId) ? new MenuEntry.TermTarget(terms.get(item.targetId)) : null;
                case URL -> UrlPolicy.check(item.url).map(MenuEntry.UrlTarget::new).orElse(null);
            };
            if (target == null) {
                continue;
            }
            List<MenuEntry> children = depth < 3
                    ? build(byParent.getOrDefault(item.id, List.of()), byParent, contents, terms, depth + 1)
                    : List.of();
            entries.add(new MenuEntry(item.label, target, item.openInNewTab, children));
        }
        return entries;
    }

    private static List<Long> idsOf(List<MenuItem> items, MenuItem.TargetType type) {
        return items.stream().filter(i -> i.targetType == type).map(i -> i.targetId).distinct().toList();
    }
}
