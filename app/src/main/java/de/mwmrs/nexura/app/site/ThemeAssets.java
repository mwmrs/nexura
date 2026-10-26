package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.theme.Theme;
import de.mwmrs.nexura.core.theme.ThemeFiles;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Map;
import java.util.Optional;

/**
 * Serves {@code /theme-assets/{theme}/{version}/…} from the {@code assets/} folder of the active
 * theme (SPEC §8.1, §10.4). The version is part of the URL, so responses are cached for a year.
 * Only known file types are served; paths with {@code ..} or hidden segments are rejected.
 */
@Singleton
public class ThemeAssets {

    static final String PREFIX = "/theme-assets/";
    private static final String IMMUTABLE = "public, max-age=31536000, immutable";
    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("css", "text/css; charset=utf-8"),
            Map.entry("js", "text/javascript; charset=utf-8"),
            Map.entry("map", "application/json"),
            Map.entry("woff2", "font/woff2"),
            Map.entry("woff", "font/woff"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("webp", "image/webp"),
            Map.entry("avif", "image/avif"),
            Map.entry("gif", "image/gif"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("svg", "image/svg+xml"));

    private final ThemeRegistry themes;

    ThemeAssets(ThemeRegistry themes) {
        this.themes = themes;
    }

    void register(@Observes Router router) {
        router.route(PREFIX + "*")
                .method(HttpMethod.GET)
                .method(HttpMethod.HEAD)
                .order(-90)
                .blockingHandler(this::serve, false);
    }

    void serve(RoutingContext rc) {
        Optional<Asset> asset = find(rc.normalizedPath());
        if (asset.isEmpty()) {
            rc.response().setStatusCode(404).putHeader(HttpHeaders.CACHE_CONTROL, "no-store").end();
            return;
        }
        try (InputStream in = asset.get().url().openStream()) {
            byte[] bytes = in.readAllBytes();
            rc.response()
                    .putHeader(HttpHeaders.CONTENT_TYPE, asset.get().type())
                    .putHeader(HttpHeaders.CACHE_CONTROL, IMMUTABLE)
                    .end(rc.request().method() == HttpMethod.HEAD ? Buffer.buffer()
                            : Buffer.buffer(bytes));
        } catch (IOException e) {
            rc.fail(e);
        }
    }

    private record Asset(URL url, String type) {
    }

    /** {@code /theme-assets/default/1.0.0/css/x.css} → the theme's {@code assets/css/x.css}. */
    Optional<Asset> find(String path) {
        String[] parts = path.substring(PREFIX.length()).split("/", 3);
        if (parts.length != 3) {
            return Optional.empty();
        }
        Theme theme = themes.active();
        String file = parts[2];
        String extension = file.substring(file.lastIndexOf('.') + 1);
        if (!parts[0].equals(theme.name()) || !parts[1].equals(theme.version()) || !ThemeFiles.isSafe(file)
                || !TYPES.containsKey(extension)) {
            return Optional.empty();
        }
        return theme.files().resource("assets/" + file).map(url -> new Asset(url, TYPES.get(extension)));
    }
}
