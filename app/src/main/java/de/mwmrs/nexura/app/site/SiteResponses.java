package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.site.SiteDocument;
import de.mwmrs.nexura.core.site.SiteResult;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Optional;

/**
 * Turns site results into HTTP responses with the caching rules of SPEC §6.3 and §8.3: only
 * public pages for anonymous visitors may be cached by browsers and shared caches (with ETag);
 * everything else is {@code private, no-store}.
 */
@ApplicationScoped
public class SiteResponses {

    static final String NO_STORE = "private, no-store";
    private static final MediaType HTML = MediaType.TEXT_HTML_TYPE.withCharset("UTF-8");

    private final String publicCache;

    SiteResponses(NexuraConfig config) {
        NexuraConfig.Cache cache = config.site().cache();
        this.publicCache = "public, max-age=" + cache.maxAge() + ", s-maxage=" + cache.sharedMaxAge();
    }

    Response of(SiteResult result, Request request) {
        return switch (result) {
            case SiteResult.Redirect redirect -> Response.status(redirect.status())
                    .header(HttpHeaders.LOCATION, redirect.location())
                    .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                    .build();
            case SiteResult.Html html when html.shareable() && html.status() == 200 -> {
                EntityTag tag = new EntityTag(hash(html.body()));
                Response.ResponseBuilder notModified = request.evaluatePreconditions(tag);
                yield (notModified != null ? notModified : Response.ok(html.body(), HTML))
                        .tag(tag)
                        .header(HttpHeaders.CACHE_CONTROL, publicCache)
                        .header(HttpHeaders.VARY, "Cookie")
                        .build();
            }
            case SiteResult.Html html -> Response.status(html.status())
                    .entity(html.body())
                    .type(HTML)
                    .header(HttpHeaders.CACHE_CONTROL, html.shareable() ? publicCache : NO_STORE)
                    .header(HttpHeaders.VARY, "Cookie")
                    .build();
        };
    }

    /**
     * A generated file (feed, sitemap, robots.txt, security.txt). The body is the same for every
     * viewer, but like every page (SPEC §6.3) it is only cacheable for anonymous requests;
     * missing files are an empty 404.
     */
    Response document(Optional<SiteDocument> document, boolean authenticated, Request request) {
        if (document.isEmpty()) {
            return Response.status(Response.Status.NOT_FOUND).header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
        }
        if (authenticated) {
            return Response.ok(document.get().body(), document.get().mediaType())
                    .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                    .header(HttpHeaders.VARY, "Cookie")
                    .build();
        }
        EntityTag tag = new EntityTag(hash(document.get().body()));
        Response.ResponseBuilder notModified = request.evaluatePreconditions(tag);
        return (notModified != null ? notModified : Response.ok(document.get().body(), document.get().mediaType()))
                .tag(tag)
                .header(HttpHeaders.CACHE_CONTROL, publicCache)
                .header(HttpHeaders.VARY, "Cookie")
                .build();
    }

    private static String hash(String body) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest).substring(0, 22);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
