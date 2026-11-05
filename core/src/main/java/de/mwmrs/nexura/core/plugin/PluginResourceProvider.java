package de.mwmrs.nexura.core.plugin;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import org.flywaydb.core.api.ResourceProvider;
import org.flywaydb.core.api.resource.LoadableResource;

/**
 * Hands Flyway exactly the migrations a plugin lists in its descriptor, from
 * {@code db/plugins/<id>/}. Quarkus fixes Flyway's own file list at build time, and scanning
 * the classpath at runtime is not reliable in every launch mode, so nothing is scanned.
 */
final class PluginResourceProvider implements ResourceProvider {

    private final List<Resource> resources;

    PluginResourceProvider(PluginDescriptor plugin, ClassLoader classLoader) {
        this.resources = plugin.migrations().stream()
                .map(file -> new Resource(plugin.migrationRoot(), file, classLoader))
                .toList();
        for (Resource resource : resources) {
            if (classLoader.getResource(resource.getAbsolutePath()) == null) {
                throw new PluginException("Plugin " + plugin.id() + ": migration " + resource.getAbsolutePath()
                        + " is listed but missing");
            }
        }
    }

    @Override
    public LoadableResource getResource(String name) {
        return resources.stream().filter(r -> r.getRelativePath().equals(name)).findFirst().orElse(null);
    }

    @Override
    public Collection<LoadableResource> getResources(String prefix, String[] suffixes) {
        return resources.stream()
                .filter(r -> r.getFilename().startsWith(prefix))
                .filter(r -> Arrays.stream(suffixes).anyMatch(suffix -> r.getFilename().endsWith(suffix)))
                .map(LoadableResource.class::cast)
                .toList();
    }

    private static final class Resource extends LoadableResource {

        private final String root;
        private final String file;
        private final ClassLoader classLoader;

        Resource(String root, String file, ClassLoader classLoader) {
            this.root = root;
            this.file = file;
            this.classLoader = classLoader;
        }

        @Override
        public Reader read() {
            InputStream in = classLoader.getResourceAsStream(getAbsolutePath());
            if (in == null) {
                throw new PluginException("Migration " + getAbsolutePath() + " disappeared");
            }
            return new InputStreamReader(in, StandardCharsets.UTF_8);
        }

        @Override
        public String getAbsolutePath() {
            return root + file;
        }

        @Override
        public String getAbsolutePathOnDisk() {
            return getAbsolutePath();
        }

        @Override
        public String getFilename() {
            return file;
        }

        @Override
        public String getRelativePath() {
            return file;
        }
    }
}
