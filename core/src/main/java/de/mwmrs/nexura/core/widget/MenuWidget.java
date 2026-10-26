package de.mwmrs.nexura.core.widget;

import de.mwmrs.nexura.core.menu.MenuService;
import de.mwmrs.nexura.core.schema.SettingsSchema;
import de.mwmrs.nexura.core.view.MenuItemView;
import de.mwmrs.nexura.core.view.ViewMapper;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The menu assigned to a theme menu location; items the viewer may not see are left out. */
@ApplicationScoped
public class MenuWidget implements WidgetType {

    private static final SettingsSchema SCHEMA = Schemas.parse("""
            {'type':'object','additionalProperties':false,'required':['location'],'properties':{
              'location':{'type':'string','maxLength':60,'title':'Menü-Ort'}}}""");

    private final MenuService menuService;
    private final ViewMapper viewMapper;

    MenuWidget(MenuService menuService, ViewMapper viewMapper) {
        this.menuService = menuService;
        this.viewMapper = viewMapper;
    }

    @Override
    public String id() {
        return "menu";
    }

    @Override
    public SettingsSchema settingsSchema() {
        return SCHEMA;
    }

    @Override
    public String dataName() {
        return "items";
    }

    @Override
    public Optional<Object> data(WidgetContext context, Map<String, Object> settings) {
        List<MenuItemView> items = viewMapper.menu(
                menuService.forLocation((String) settings.get("location"), context.viewer()), context.site(),
                context.currentPath());
        return items.isEmpty() ? Optional.empty() : Optional.of(items);
    }

    @Override
    public List<String> checkAgainstTheme(Map<String, Object> settings, Set<String> menuLocations) {
        Object location = settings.get("location");
        return menuLocations.contains(location) ? List.of() : List.of("location: unknown menu location " + location);
    }
}
