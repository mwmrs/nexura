package de.mwmrs.nexura.core.plugin;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.mwmrs.nexura.core.plugin.PluginExtensions.Extension;
import de.mwmrs.nexura.plugin.ContentAnalyzer;
import de.mwmrs.nexura.plugin.ContentDataContributor;
import de.mwmrs.nexura.plugin.ContentRef;
import de.mwmrs.nexura.plugin.ContentRenderFilter;
import de.mwmrs.nexura.plugin.ContentSnapshot;
import de.mwmrs.nexura.plugin.PageContext;
import de.mwmrs.nexura.plugin.TemplateDataContributor;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jboss.logging.Logger;

/**
 * Calls the content extensions of enabled plugins (SPEC §12). A failing plugin is logged and
 * skipped, so a save or a page never breaks because of it.
 *
 * <p>Analyzer results live in {@code content.meta} as {@code {"<plugin id>": {"v": <version>,
 * "data": {…}}}}; {@code meta} never leaves the server except through the plugin's own
 * contributor.
 */
@ApplicationScoped
public class PluginContent {

    private static final Logger LOG = Logger.getLogger(PluginContent.class);
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final PluginExtensions extensions;
    private final ObjectMapper json;

    PluginContent(PluginExtensions extensions, ObjectMapper json) {
        this.extensions = extensions;
        this.json = json;
    }

    /**
     * Runs the analyzers of enabled plugins and returns the new {@code meta}. Entries of disabled
     * plugins stay; they are recomputed when the plugin is enabled again.
     */
    public ObjectNode analyze(JsonNode meta, ContentSnapshot content) {
        ObjectNode result = meta != null && meta.isObject() ? ((ObjectNode) meta).deepCopy() : json.createObjectNode();
        for (Extension<ContentAnalyzer> analyzer : extensions.analyzers()) {
            entry(analyzer, content).ifPresent(entry -> result.set(analyzer.plugin().id(), entry));
        }
        return result;
    }

    /** The stored entry of one analyzer for the content, or empty if it failed. */
    Optional<ObjectNode> entry(Extension<ContentAnalyzer> analyzer, ContentSnapshot content) {
        try {
            Map<String, Object> data = analyzer.value().analyze(content);
            ObjectNode entry = json.createObjectNode();
            entry.put("v", analyzer.value().version());
            entry.set("data", json.valueToTree(data == null ? Map.of() : data));
            return Optional.of(entry);
        } catch (RuntimeException e) {
            LOG.errorf(e, "Plugin %s failed to analyze content %s", analyzer.plugin().id(), content.id());
            return Optional.empty();
        }
    }

    /**
     * Values for {@code content.<key>} in templates: every declared key, null unless its plugin
     * is enabled and supplies it.
     */
    public Map<String, Object> contentData(Long id, String type, JsonNode meta) {
        Map<String, Object> values = new HashMap<>();
        extensions.contentKeys().forEach(key -> values.put(key, null));
        for (Extension<ContentDataContributor> contributor : extensions.contentContributors()) {
            try {
                Map<String, Object> contributed = contributor.value().contribute(ref(id, type, meta,
                        contributor.plugin()));
                keep(contributor.plugin(), contributor.plugin().contentKeys(), contributed, values);
            } catch (RuntimeException e) {
                LOG.errorf(e, "Plugin %s failed to contribute data for content %s", contributor.plugin().id(), id);
            }
        }
        return values;
    }

    /** The document after the render filters of enabled plugins; the given node is not changed. */
    public JsonNode filter(Long id, String type, JsonNode meta, JsonNode document) {
        List<Extension<ContentRenderFilter>> filters = extensions.filters();
        if (filters.isEmpty() || document == null || !document.isObject()) {
            return document;
        }
        JsonNode current = document;
        for (Extension<ContentRenderFilter> filter : filters) {
            try {
                Map<String, Object> result = filter.value().filter(ref(id, type, meta, filter.plugin()),
                        json.convertValue(current, MAP));
                if (result != null) {
                    current = json.valueToTree(result);
                }
            } catch (RuntimeException e) {
                LOG.errorf(e, "Plugin %s failed to filter content %s", filter.plugin().id(), id);
            }
        }
        return current;
    }

    /** Top-level template values: every declared key, null unless its plugin supplies it. */
    public Map<String, Object> pageData(PageContext page, JsonNode meta) {
        Map<String, Object> values = new HashMap<>();
        extensions.templateKeys().forEach(key -> values.put(key, null));
        for (Extension<TemplateDataContributor> contributor : extensions.templateContributors()) {
            try {
                PageContext context = page.content() == null ? page : new PageContext(page.path(), page.template(),
                        page.viewer(), ref(page.content().id(), page.content().type(), meta, contributor.plugin()));
                keep(contributor.plugin(), contributor.plugin().templateKeys(), contributor.value().contribute(context),
                        values);
            } catch (RuntimeException e) {
                LOG.errorf(e, "Plugin %s failed to contribute template data for %s", contributor.plugin().id(),
                        page.path());
            }
        }
        return values;
    }

    private ContentRef ref(Long id, String type, JsonNode meta, PluginDescriptor plugin) {
        JsonNode data = meta == null ? null : meta.path(plugin.id()).path("data");
        Map<String, Object> values = data != null && data.isObject() ? json.convertValue(data, MAP) : Map.of();
        return new ContentRef(id, type, values);
    }

    private static void keep(PluginDescriptor plugin, Set<String> declared, Map<String, Object> contributed,
            Map<String, Object> values) {
        if (contributed == null) {
            return;
        }
        contributed.forEach((key, value) -> {
            if (declared.contains(key)) {
                values.put(key, value);
            } else {
                LOG.warnf("Plugin %s supplied the undeclared key %s; ignored", plugin.id(), key);
            }
        });
    }
}
