package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.cache.CachedPage;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.media.MediaDelivery;
import de.mwmrs.nexura.core.site.SiteResult;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.EntityTag;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import java.util.Optional;

/**
 * Turns site results into HTTP responses with the caching rules of SPEC §6.3 and §8.3: only
 * public pages for anonymous visitors may be cached by browsers and shared caches (with ETag);
 * everything else is {@code private, no-store}.
 */
@ApplicationScoped
public class SiteResponses {

    static final String NO_STORE = "private, no-store";
    static final String HTML_TYPE = "text/html;charset=UTF-8";
    private static final MediaType HTML = MediaType.valueOf(HTML_TYPE);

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
            case SiteResult.Html html when html.shareable() && html.status() == 200 ->
                    shared(CachedPage.of(html.body(), HTML_TYPE), request);
            case SiteResult.Html html -> Response.status(html.status())
                    .entity(html.body())
                    .type(HTML)
                    .header(HttpHeaders.CACHE_CONTROL, html.shareable() ? publicCache : NO_STORE)
                    .header(HttpHeaders.VARY, "Cookie")
                    .build();
        };
    }

    /** A page every anonymous visitor gets alike, e.g. from the render cache: public, with ETag. */
    Response shared(CachedPage page, Request request) {
        EntityTag tag = new EntityTag(page.etag());
        Response.ResponseBuilder notModified = request.evaluatePreconditions(tag);
        return (notModified != null ? notModified : Response.ok(page.body(), page.mediaType()))
                .tag(tag)
                .header(HttpHeaders.CACHE_CONTROL, publicCache)
                .header(HttpHeaders.VARY, "Cookie")
                .build();
    }

    /**
     * A generated file (feed, sitemap, robots.txt, security.txt). The body is the same for every
     * viewer, but like every page (SPEC §6.3) it is only cacheable for anonymous requests;
     * missing files are an empty 404.
     */
    Response document(Optional<CachedPage> document, boolean authenticated, Request request) {
        if (document.isEmpty()) {
            return Response.status(Response.Status.NOT_FOUND).header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
        }
        if (authenticated) {
            return Response.ok(document.get().body(), document.get().mediaType())
                    .header(HttpHeaders.CACHE_CONTROL, NO_STORE)
                    .header(HttpHeaders.VARY, "Cookie")
                    .build();
        }
        return shared(document.get(), request);
    }

    /**
     * The site icon: the same public image for everyone, cached only as long as pages, because the
     * address stays when the icon changes.
     */
    Response icon(Optional<MediaDelivery.File> icon, Request request) {
        if (icon.isEmpty()) {
            return Response.status(Response.Status.NOT_FOUND).header(HttpHeaders.CACHE_CONTROL, NO_STORE).build();
        }
        EntityTag tag = new EntityTag(icon.get().etag());
        Response.ResponseBuilder notModified = request.evaluatePreconditions(tag);
        return (notModified != null ? notModified
                : Response.ok(icon.get().data(), icon.get().format().mimeType()))
                .tag(tag)
                .header(HttpHeaders.CACHE_CONTROL, publicCache)
                .build();
    }
}
