package de.mwmrs.nexura.core.theme;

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
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Locates theme templates and partials at runtime (SPEC §10.4). IDs look like
 * {@code templates/single}, {@code partials/header}, {@code blocks/paragraph} or
 * {@code widgets/menu}. The active theme comes first; the built-in defaults in
 * {@code nexura/defaults/} (block and widget partials) are the fallback.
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

    // Instance: the registry needs the engine, which is built with this locator.
    ThemeTemplateLocator(Instance<ThemeRegistry> registry) {
        this.registry = registry;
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
        Optional<String> source = registry.get().active().files().read(name + ".html");
        if (source.isEmpty()) {
            source = read(DEFAULTS + name + ".html");
        }
        return source.map(s -> new StringTemplateLocation(s, HTML));
    }

    private static Optional<String> read(String resource) {
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            return in == null ? Optional.empty() : Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
