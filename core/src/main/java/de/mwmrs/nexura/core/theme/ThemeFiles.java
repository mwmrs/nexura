package de.mwmrs.nexura.core.theme;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Read access to the files of one theme. Paths are relative to the theme root and may not
 * contain {@code ..}, empty or hidden segments. Built-in themes live on the classpath under
 * {@code nexura/themes/<name>/}; themes from {@code /data/themes} follow in M6.
 */
public final class ThemeFiles {

    private static final Pattern SAFE_PATH = Pattern.compile("^(?:[A-Za-z0-9_][A-Za-z0-9_.-]*/)*[A-Za-z0-9_][A-Za-z0-9_.-]*$");

    private final String root;

    private ThemeFiles(String root) {
        this.root = root;
    }

    public static ThemeFiles classpath(String themeName) {
        return new ThemeFiles("nexura/themes/" + themeName + "/");
    }

    public static boolean isSafe(String path) {
        return path != null && SAFE_PATH.matcher(path).matches() && !path.contains("..");
    }

    public Optional<URL> resource(String path) {
        if (!isSafe(path)) {
            return Optional.empty();
        }
        return Optional.ofNullable(Thread.currentThread().getContextClassLoader().getResource(root + path));
    }

    public boolean exists(String path) {
        return resource(path).isPresent();
    }

    public Optional<String> read(String path) {
        Optional<URL> url = resource(path);
        if (url.isEmpty()) {
            return Optional.empty();
        }
        try (InputStream in = url.get().openStream()) {
            return Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
