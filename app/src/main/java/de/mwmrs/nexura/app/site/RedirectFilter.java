package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.redirect.RedirectService;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import java.util.List;

/**
 * Runs before the site routes (SPEC §8.1): removes trailing slashes, so every page has exactly
 * one URL, then checks the {@code redirect} table. System paths are skipped; they can never be
 * redirected.
 */
@Singleton
public class RedirectFilter {

    private static final List<String> SKIPPED = List.of("/admin/", "/api/", "/q/", ThemeAssets.PREFIX, "/media/");

    private final RedirectService redirects;

    RedirectFilter(RedirectService redirects) {
        this.redirects = redirects;
    }

    void register(@Observes Router router) {
        router.route()
                .method(HttpMethod.GET)
                .method(HttpMethod.HEAD)
                .order(-80)
                .handler(rc -> {
                    String path = rc.normalizedPath();
                    if (path.equals("/") || path.equals("/admin") || SKIPPED.stream().anyMatch(path::startsWith)) {
                        rc.next();
                    } else if (path.endsWith("/")) {
                        // Leading slashes go too: "//host" would be a protocol-relative open redirect.
                        String target = "/" + path.replaceAll("^/+|/+$", "");
                        String query = rc.request().query();
                        send(rc, new RedirectService.Match(301, query == null ? target : target + "?" + query));
                    } else {
                        rc.vertx().executeBlocking(() -> redirects.resolve(path), false)
                                .onSuccess(match -> match.ifPresentOrElse(m -> send(rc, m), rc::next))
                                .onFailure(rc::fail);
                    }
                });
    }

    private static void send(RoutingContext rc, RedirectService.Match match) {
        rc.response().putHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        if (match.target() == null) {
            rc.response().setStatusCode(410).end();
        } else {
            rc.response().setStatusCode(match.statusCode()).putHeader(HttpHeaders.LOCATION, match.target()).end();
        }
    }
}
