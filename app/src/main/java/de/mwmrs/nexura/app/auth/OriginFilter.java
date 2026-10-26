package de.mwmrs.nexura.app.auth;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

/**
 * First CSRF line for every state-changing request (SPEC §13.3), before the per-form token:
 * {@code Sec-Fetch-Site} must be {@code same-origin}, or, for browsers without fetch metadata,
 * {@code Origin} must be the site's own origin ({@code nexura.site.base-url}).
 */
@Singleton
public class OriginFilter {

    private static final Set<String> SAFE_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    // Pre-matching filters are created at static init, before the configuration exists.
    private final Provider<NexuraConfig> config;

    OriginFilter(Provider<NexuraConfig> config) {
        this.config = config;
    }

    @ServerRequestFilter(preMatching = true)
    public Optional<Response> checkOrigin(ContainerRequestContext request) {
        if (SAFE_METHODS.contains(request.getMethod())) {
            return Optional.empty();
        }
        String fetchSite = request.getHeaderString("Sec-Fetch-Site");
        if (fetchSite != null) {
            return fetchSite.equals("same-origin") ? Optional.empty() : forbidden();
        }
        String origin = request.getHeaderString("Origin");
        if (origin == null) {
            return Optional.empty();
        }
        Optional<String> ownOrigin = config.get().site().baseUrl().map(OriginFilter::origin);
        return ownOrigin.isPresent() && ownOrigin.get().equals(origin(origin)) ? Optional.empty() : forbidden();
    }

    static String origin(String url) {
        try {
            URI uri = URI.create(url.strip());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return "invalid";
            }
            String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
            int port = uri.getPort();
            boolean defaultPort = port == -1 || (scheme.equals("https") && port == 443)
                    || (scheme.equals("http") && port == 80);
            return scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT) + (defaultPort ? "" : ":" + port);
        } catch (IllegalArgumentException e) {
            return "invalid";
        }
    }

    private static Optional<Response> forbidden() {
        return Optional.of(Response.status(403).header("Cache-Control", "private, no-store").build());
    }
}
