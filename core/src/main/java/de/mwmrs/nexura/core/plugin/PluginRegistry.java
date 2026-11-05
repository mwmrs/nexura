package de.mwmrs.nexura.core.plugin;

import jakarta.enterprise.context.ApplicationScoped;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The plugins built into the application (SPEC §12), read from every
 * {@value PluginDescriptor#RESOURCE} on the classpath. An invalid descriptor, a duplicate ID or
 * two IDs that map to the same package stop the application.
 */
@ApplicationScoped
public class PluginRegistry {

    private final Map<String, PluginDescriptor> plugins;

    PluginRegistry() {
        this(load(Thread.currentThread().getContextClassLoader()));
    }

    PluginRegistry(List<PluginDescriptor> descriptors) {
        Map<String, PluginDescriptor> byId = new LinkedHashMap<>();
        Map<String, String> byPackage = new HashMap<>();
        List<PluginDescriptor> sorted = new ArrayList<>(descriptors);
        sorted.sort(Comparator.comparing(PluginDescriptor::id));
        for (PluginDescriptor plugin : sorted) {
            if (byId.putIfAbsent(plugin.id(), plugin) != null) {
                throw new PluginException("Plugin " + plugin.id() + " is installed twice");
            }
            String other = byPackage.putIfAbsent(plugin.packageName(), plugin.id());
            if (other != null) {
                throw new PluginException("Plugins " + other + " and " + plugin.id() + " map to the same package "
                        + plugin.packageName());
            }
        }
        this.plugins = Collections.unmodifiableMap(byId);
    }

    static List<PluginDescriptor> load(ClassLoader classLoader) {
        List<PluginDescriptor> descriptors = new ArrayList<>();
        try {
            for (URL url : Collections.list(classLoader.getResources(PluginDescriptor.RESOURCE))) {
                try (InputStream in = url.openStream()) {
                    descriptors.add(PluginDescriptor.read(in, url.toString()));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return descriptors;
    }

    /** All plugins, ordered by ID. */
    public List<PluginDescriptor> all() {
        return List.copyOf(plugins.values());
    }

    public Optional<PluginDescriptor> find(String id) {
        return Optional.ofNullable(plugins.get(id));
    }

    /** The plugin a class belongs to, by its package. */
    public Optional<PluginDescriptor> owner(Class<?> type) {
        return plugins.values().stream().filter(plugin -> plugin.owns(type)).findFirst();
    }
}
