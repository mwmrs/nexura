package de.mwmrs.nexura.core.testing.plugin;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.mwmrs.nexura.core.plugin.PluginDescriptor;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Checks a plugin module against the rules of SPEC §12 that the compiler cannot: the descriptor
 * is valid, the listed migrations are exactly the SQL files in {@code db/plugins/<id>/}, every
 * table, index, sequence and view starts with the plugin's prefix, there are classes in the
 * plugin's package, and REST resources live below {@code /api/v1/plugins/<id>/<segment>}. Each
 * plugin's {@code ArchitectureTest} calls {@link #check} next to {@code NexuraArchRules.ALL}.
 */
public final class PluginConformance {

    private static final Pattern DDL = Pattern.compile("(?i)\\b(?:CREATE|ALTER|DROP)\\s+(?:UNIQUE\\s+)?"
            + "(?:TABLE|INDEX|SEQUENCE|VIEW|MATERIALIZED\\s+VIEW|TYPE|FUNCTION|TRIGGER)\\s+"
            + "(?:CONCURRENTLY\\s+)?(?:IF\\s+(?:NOT\\s+)?EXISTS\\s+)?\"?([A-Za-z0-9_.]+)\"?");
    private static final String PATH = "jakarta.ws.rs.Path";

    private PluginConformance() {
    }

    /** Checks the plugin whose descriptor is on the test classpath. */
    public static void check() {
        List<String> problems = new ArrayList<>();
        PluginDescriptor plugin = descriptor();
        checkMigrations(plugin, problems);
        checkClasses(plugin, problems);
        if (!problems.isEmpty()) {
            throw new AssertionError("Plugin " + plugin.id() + " violates SPEC §12:\n  " + String.join("\n  ", problems));
        }
    }

    private static PluginDescriptor descriptor() {
        try {
            List<URL> urls = Collections.list(loader().getResources(PluginDescriptor.RESOURCE));
            URL own = urls.stream().filter(url -> "file".equals(url.getProtocol())).findFirst()
                    .orElseThrow(() -> new AssertionError("No " + PluginDescriptor.RESOURCE + " in the module"));
            try (InputStream in = own.openStream()) {
                return PluginDescriptor.read(in, own.toString());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void checkMigrations(PluginDescriptor plugin, List<String> problems) {
        Set<String> present = new TreeSet<>();
        URL root = loader().getResource(plugin.migrationRoot());
        if (root != null) {
            try (Stream<Path> files = Files.list(Path.of(root.toURI()))) {
                files.map(file -> file.getFileName().toString()).forEach(present::add);
            } catch (IOException | URISyntaxException e) {
                throw new IllegalStateException(e);
            }
        }
        Set<String> listed = new TreeSet<>(plugin.migrations());
        if (!listed.equals(present)) {
            problems.add("descriptor lists migrations " + listed + " but " + plugin.migrationRoot() + " holds "
                    + present);
        }
        for (String file : present) {
            String sql = read(plugin.migrationRoot() + file);
            Matcher matcher = DDL.matcher(sql.replaceAll("(?m)--.*$", ""));
            while (matcher.find()) {
                String name = matcher.group(1).toLowerCase();
                if (name.startsWith("nexura.")) {
                    name = name.substring("nexura.".length());
                }
                if (!name.startsWith(plugin.tablePrefix())) {
                    problems.add(file + ": " + name + " does not start with " + plugin.tablePrefix());
                }
            }
        }
    }

    private static void checkClasses(PluginDescriptor plugin, List<String> problems) {
        JavaClasses classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(plugin.packageName());
        if (classes.isEmpty()) {
            problems.add("no classes in package " + plugin.packageName());
        }
        String root = "/api/v1/plugins/" + plugin.id() + "/";
        for (JavaClass type : classes) {
            if (!type.isAnnotatedWith(PATH)) {
                continue;
            }
            String path = String.valueOf(type.getAnnotationOfType(PATH).get("value").orElse(""));
            String normalized = path.startsWith("/") ? path : "/" + path;
            if (!normalized.startsWith(root) || normalized.length() == root.length()) {
                problems.add(type.getName() + ": @Path " + path + " must start with " + root + "<segment>");
            }
        }
    }

    private static String read(String resource) {
        try (InputStream in = loader().getResourceAsStream(resource)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ClassLoader loader() {
        return Thread.currentThread().getContextClassLoader();
    }
}
