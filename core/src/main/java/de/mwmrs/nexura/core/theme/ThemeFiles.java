package de.mwmrs.nexura.core.theme;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Read access to the files of one theme. Paths are relative to the theme root and may not
 * contain {@code ..}, empty or hidden segments. Built-in themes live on the classpath under
 * {@code nexura/themes/<name>/}, installed ones in a folder below {@code nexura.themes.dir}
 * (SPEC §10.4).
 *
 * <p>In a folder only regular files count whose real path lies inside the theme's real root,
 * so a symbolic link pointing out of the theme is treated as missing. Text files are read up to
 * {@link #MAX_TEXT_BYTES}.
 */
public final class ThemeFiles {

    /** Largest template, partial or JSON file that is read. */
    public static final int MAX_TEXT_BYTES = 1024 * 1024;

    private static final Pattern SAFE_PATH = Pattern.compile("^(?:[A-Za-z0-9_][A-Za-z0-9_.-]*/)*[A-Za-z0-9_][A-Za-z0-9_.-]*$");

    private final String classpathRoot;
    private final Path directory;

    private ThemeFiles(String classpathRoot, Path directory) {
        this.classpathRoot = classpathRoot;
        this.directory = directory;
    }

    public static ThemeFiles classpath(String themeName) {
        return new ThemeFiles("nexura/themes/" + themeName + "/", null);
    }

    /** The files of a theme installed in {@code directory}, e.g. {@code /data/themes/plain}. */
    public static ThemeFiles directory(Path directory) {
        return new ThemeFiles(null, directory.toAbsolutePath().normalize());
    }

    public static boolean isSafe(String path) {
        return path != null && SAFE_PATH.matcher(path).matches() && !path.contains("..");
    }

    public boolean installed() {
        return directory != null;
    }

    public Optional<URL> resource(String path) {
        if (!isSafe(path)) {
            return Optional.empty();
        }
        if (directory == null) {
            return Optional.ofNullable(Thread.currentThread().getContextClassLoader().getResource(classpathRoot + path));
        }
        return file(path).map(ThemeFiles::url);
    }

    public boolean exists(String path) {
        return resource(path).isPresent();
    }

    /** The file's content as UTF-8; empty if it is missing, fails if it is larger than {@link #MAX_TEXT_BYTES}. */
    public Optional<String> read(String path) {
        Optional<URL> url = resource(path);
        if (url.isEmpty()) {
            return Optional.empty();
        }
        try (InputStream in = url.get().openStream()) {
            byte[] bytes = in.readNBytes(MAX_TEXT_BYTES + 1);
            if (bytes.length > MAX_TEXT_BYTES) {
                throw new IllegalArgumentException(path + " is larger than " + MAX_TEXT_BYTES + " bytes");
            }
            return Optional.of(new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Optional<Path> file(String path) {
        try {
            Path root = directory.toRealPath();
            Path file = directory.resolve(path);
            if (!Files.isRegularFile(file)) {
                return Optional.empty();
            }
            Path real = file.toRealPath();
            return real.startsWith(root) ? Optional.of(real) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static URL url(Path file) {
        try {
            return file.toUri().toURL();
        } catch (MalformedURLException e) {
            throw new UncheckedIOException(e);
        }
    }
}
