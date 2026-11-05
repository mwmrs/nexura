package de.mwmrs.nexura.core.theme;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jboss.logging.Logger;

/**
 * The themes that can be activated (SPEC §10.4): the built-in ones on the classpath and every
 * folder below {@code nexura.themes.dir} whose name is a valid theme name and that holds a
 * {@code theme.json}. A built-in theme wins over an installed one with the same name.
 */
public final class ThemeCatalog {

    /** Themes that ship with the application. */
    public static final Set<String> BUILT_IN = Set.of(ThemeRegistry.DEFAULT);

    static final Pattern NAME = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

    /** Names a theme may not have: {@code active} is a path segment of the themes API. */
    static final Set<String> RESERVED = Set.of("active");

    private static final Logger LOG = Logger.getLogger(ThemeCatalog.class);

    private final Optional<Path> directory;

    public ThemeCatalog(Optional<Path> directory) {
        this.directory = directory;
    }

    /** Built-in themes first, then the installed ones by name. */
    public List<String> names() {
        List<String> names = new ArrayList<>(BUILT_IN.stream().sorted().toList());
        if (directory.isEmpty() || !Files.isDirectory(directory.get())) {
            return names;
        }
        try (Stream<Path> folders = Files.list(directory.get())) {
            folders.map(folder -> folder.getFileName().toString())
                    .filter(NAME.asMatchPredicate())
                    .filter(name -> !RESERVED.contains(name))
                    .sorted()
                    .forEach(name -> {
                        if (BUILT_IN.contains(name) || ThemeFiles.classpath(name).exists("theme.json")) {
                            LOG.warnf("Ignoring the installed theme %s: a built-in theme has the same name", name);
                        } else if (installed(name).isPresent()) {
                            names.add(name);
                        }
                    });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return names;
    }

    /** The files of the theme, or empty if there is no such theme. */
    public Optional<ThemeFiles> locate(String name) {
        if (name == null || !NAME.matcher(name).matches() || RESERVED.contains(name)) {
            return Optional.empty();
        }
        ThemeFiles builtIn = ThemeFiles.classpath(name);
        if (BUILT_IN.contains(name) || builtIn.exists("theme.json")) {
            return builtIn.exists("theme.json") ? Optional.of(builtIn) : Optional.empty();
        }
        return installed(name);
    }

    private Optional<ThemeFiles> installed(String name) {
        if (directory.isEmpty()) {
            return Optional.empty();
        }
        ThemeFiles files = ThemeFiles.directory(directory.get().resolve(name));
        return files.exists("theme.json") ? Optional.of(files) : Optional.empty();
    }
}
