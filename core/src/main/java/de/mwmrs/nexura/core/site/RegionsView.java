package de.mwmrs.nexura.core.site;

import de.mwmrs.nexura.core.theme.RegionContent;
import de.mwmrs.nexura.core.theme.Theme;
import de.mwmrs.nexura.core.theme.WidgetInstance;
import de.mwmrs.nexura.core.view.WidgetView;
import de.mwmrs.nexura.core.widget.WidgetContext;
import io.quarkus.qute.Engine;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;
import java.util.AbstractMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jboss.logging.Logger;

/**
 * The regions of the active theme for one request (SPEC §10.6). As a map, {@code regions.sidebar}
 * tells a template whether the region has visible widgets; {@code {#region 'sidebar' /}} renders
 * them. Widget data is loaded lazily, once per region, through the permission-checking services,
 * in the order the templates first touch the regions; widgets with {@code unique} therefore claim
 * posts in that order (shared through {@link WidgetContext#shown()}).
 */
final class RegionsView extends AbstractMap<String, Boolean> implements RegionContent {

    private static final Logger LOG = Logger.getLogger(RegionsView.class);

    private record Visible(WidgetInstance instance, Map<String, Object> settings, Object data) {
    }

    private final Theme theme;
    private final WidgetContext context;
    private final Engine engine;
    private final Map<String, Object> baseData;
    private final Map<String, List<Visible>> resolved = new HashMap<>();

    RegionsView(Theme theme, WidgetContext context, Engine engine, Map<String, Object> baseData) {
        this.theme = theme;
        this.context = context;
        this.engine = engine;
        this.baseData = baseData;
    }

    @Override
    public Boolean get(Object region) {
        return region instanceof String name && !visible(name).isEmpty();
    }

    @Override
    public boolean containsKey(Object region) {
        return theme.regions().containsKey(region);
    }

    @Override
    public Set<Entry<String, Boolean>> entrySet() {
        Map<String, Boolean> all = new LinkedHashMap<>();
        theme.regions().keySet().forEach(region -> all.put(region, get(region)));
        return all.entrySet();
    }

    @Override
    public String html(String region) {
        return visible(region).stream().map(this::render).collect(Collectors.joining());
    }

    private List<Visible> visible(String region) {
        return resolved.computeIfAbsent(region, r -> theme.widgets().getOrDefault(r, List.of()).stream()
                .filter(instance -> instance.display().appliesTo(context.viewer()))
                .map(this::resolve)
                .flatMap(Optional::stream)
                .toList());
    }

    /**
     * Data for the instance with the values from the theme settings. If they lead to nothing (a
     * mistyped slug, a topic without readable posts), the instance shows what its preset shows.
     */
    private Optional<Visible> resolve(WidgetInstance instance) {
        Map<String, Object> settings = instance.settings(theme.settings());
        Optional<Visible> visible = load(instance, settings);
        return visible.isPresent() || settings.equals(instance.settings()) ? visible
                : load(instance, instance.settings());
    }

    private Optional<Visible> load(WidgetInstance instance, Map<String, Object> settings) {
        return instance.type().data(context, settings).map(data -> new Visible(instance, settings, data));
    }

    private String render(Visible widget) {
        WidgetInstance instance = widget.instance();
        Template template = engine.getTemplate("widgets/" + instance.type().id());
        if (template == null) {
            LOG.warnf("No partial for widget %s", instance.type().id());
            return "";
        }
        TemplateInstance rendering = template.instance();
        baseData.forEach(rendering::data);
        rendering.data("widget", new WidgetView(instance.type().id(), "nx-widget-" + instance.id(),
                widget.settings(), instance.type().moreUrl(widget.settings()).orElse(null)));
        if (instance.type().dataName() != null) {
            rendering.data(instance.type().dataName(), widget.data());
        }
        return rendering.render();
    }
}
