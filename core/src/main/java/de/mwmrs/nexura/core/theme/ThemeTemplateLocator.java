package de.mwmrs.nexura.core.theme;

import de.mwmrs.nexura.core.plugin.PluginDescriptor;
import de.mwmrs.nexura.core.plugin.PluginRegistry;
import de.mwmrs.nexura.core.plugin.PluginStates;
import io.quarkus.qute.Locate;
import io.quarkus.qute.StringTemplateLocation;
import io.quarkus.qute.TemplateLocator;
import io.quarkus.qute.Variant;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Locates theme templates and partials at runtime (SPEC §10.4). IDs look like
 * {@code templates/single}, {@code partials/header}, {@code blocks/paragraph} or
 * {@code widgets/menu}. The active theme comes first, then plugins (SPEC §12), then the
 * built-in defaults in {@code nexura/defaults/} (block and widget partials).
 *
 * <p>Widget partials and partials named after a plugin ({@code widgets/<plugin id>[-…]},
 * {@code partials/<plugin id>[-…]}) come from {@code nexura/plugins/<id>/} unless the theme
 * overrides them, and are empty while the plugin is disabled, even if the theme has its own.
 * Plugins may also replace block partials of existing block types ({@code blocks/<type>}).
 *
 * <p>Every located template is {@code text/html}, so Qute escapes all expressions.
 */
@Singleton
@Locate("templates/.*")
@Locate("partials/.*")
@Locate("blocks/.*")
@Locate("widgets/.*")
public class ThemeTemplateLocator implements TemplateLocator {

    private final Instance<ThemeRegistry> registry;
    private final PluginRegistry plugins;
    private final Instance<PluginStates> states;

    // Instance: the registry and the plugin states need the engine, which is built with this locator.
    ThemeTemplateLocator(Instance<ThemeRegistry> registry, PluginRegistry plugins, Instance<PluginStates> states) {
        this.registry = registry;
        this.plugins = plugins;
        this.states = states;
    }

    static final String DEFAULTS = "nexura/defaults/";
    private static final Pattern ID = Pattern.compile("^(templates|partials|blocks|widgets)/[a-zA-Z0-9][a-zA-Z0-9_-]*$");
    private static final Optional<Variant> HTML = Optional.of(Variant.forContentType(Variant.TEXT_HTML));

    @Override
    public Optional<TemplateLocation> locate(String id) {
        String name = id.endsWith(".html") ? id.substring(0, id.length() - 5) : id;
        if (!ID.matcher(name).matches()) {
            return Optional.empty();
        }
        Optional<PluginDescriptor> owner = owner(name);
        if (owner.isPresent() && !states.get().enabled(owner.get().id())) {
            return Optional.of(new StringTemplateLocation("", HTML));
        }
        Optional<String> source = registry.get().active().files().read(name + ".html");
        if (source.isEmpty() && owner.isPresent()) {
            source = read(owner.get().templateRoot() + name + ".html");
        }
        if (source.isEmpty() && name.startsWith("blocks/")) {
            for (PluginDescriptor plugin : plugins.all()) {
                if (states.get().enabled(plugin.id())) {
                    source = source.or(() -> read(plugin.templateRoot() + name + ".html"));
                }
            }
        }
        if (source.isEmpty()) {
            source = read(DEFAULTS + name + ".html");
        }
        return source.map(s -> new StringTemplateLocation(s, HTML));
    }

    /** The plugin a widget partial or partial belongs to by its name, the longest matching ID. */
    private Optional<PluginDescriptor> owner(String name) {
        if (!name.startsWith("widgets/") && !name.startsWith("partials/")) {
            return Optional.empty();
        }
        String base = name.substring(name.indexOf('/') + 1);
        return plugins.all().stream()
                .filter(plugin -> base.equals(plugin.id()) || base.startsWith(plugin.id() + "-"))
                .max(Comparator.comparingInt(plugin -> plugin.id().length()));
    }

    static Optional<String> read(String resource) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            return in == null ? Optional.empty() : Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
