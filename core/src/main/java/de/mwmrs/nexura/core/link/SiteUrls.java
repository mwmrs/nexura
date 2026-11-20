package de.mwmrs.nexura.core.link;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.enterprise.context.ApplicationScoped;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Absolute addresses of the website for canonicals, OpenGraph, feeds and the sitemap (SPEC §8.3).
 * They are built from {@code nexura.site.base-url}, never from the {@code Host} header. Without a
 * base URL (allowed outside production only) paths stay relative.
 *
 * <p>The reverse direction keeps the own address out of the database (SPEC §7.2):
 * {@link #relativize(String)} shortens absolute URLs of the own site to paths when they are saved.
 */
@ApplicationScoped
public class SiteUrls {

    private final String base;

    SiteUrls(NexuraConfig config) {
        this.base = config.site().baseUrl().map(url -> url.replaceAll("/+$", "")).orElse("");
    }

    /**
     * The path (with query and fragment) of an absolute {@code http(s)} URL of this site, the URL
     * unchanged otherwise. Without a base URL nothing is shortened.
     */
    public String relativize(String url) {
        return base.isEmpty() ? url : relativize(url, List.of(base));
    }

    /**
     * The path (with query and fragment, as written) of {@code url} if it is an absolute
     * {@code http(s)} URL on the host of one of {@code origins}, else {@code url} unchanged. Host
     * names compare case-insensitively; {@code http} and {@code https} count as the same site when
     * both use their default port, otherwise the ports must match. URLs with user info are never
     * shortened. Also used by the importer with the old WordPress address (SPEC §16.3).
     */
    public static String relativize(String url, Collection<String> origins) {
        if (url == null) {
            return null;
        }
        URI uri = parse(url.strip());
        if (uri == null || !isHttp(uri) || uri.getHost() == null || uri.getRawUserInfo() != null) {
            return url;
        }
        for (String origin : origins) {
            URI own = parse(origin.strip());
            if (own != null && isHttp(own) && own.getHost() != null && sameSite(uri, own)) {
                String path = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
                StringBuilder relative = new StringBuilder(path);
                if (uri.getRawQuery() != null) {
                    relative.append('?').append(uri.getRawQuery());
                }
                if (uri.getRawFragment() != null) {
                    relative.append('#').append(uri.getRawFragment());
                }
                return relative.toString();
            }
        }
        return url;
    }

    private static boolean sameSite(URI a, URI b) {
        if (!a.getHost().toLowerCase(Locale.ROOT).equals(b.getHost().toLowerCase(Locale.ROOT))) {
            return false;
        }
        boolean aDefault = a.getPort() == -1 || a.getPort() == defaultPort(a);
        boolean bDefault = b.getPort() == -1 || b.getPort() == defaultPort(b);
        if (aDefault && bDefault) {
            return true;
        }
        return a.getScheme().equalsIgnoreCase(b.getScheme()) && effectivePort(a) == effectivePort(b);
    }

    private static int effectivePort(URI uri) {
        return uri.getPort() == -1 ? defaultPort(uri) : uri.getPort();
    }

    private static int defaultPort(URI uri) {
        return uri.getScheme().equalsIgnoreCase("https") ? 443 : 80;
    }

    private static boolean isHttp(URI uri) {
        String scheme = uri.getScheme();
        return scheme != null && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"));
    }

    private static URI parse(String url) {
        try {
            return new URI(url);
        } catch (URISyntaxException e) {
            return null;
        }
    }

    /** {@code path} must start with a slash; absolute URLs are returned unchanged. */
    public String absolute(String path) {
        if (path == null || !path.startsWith("/") || path.startsWith("//")) {
            return path;
        }
        return base + path;
    }
}
