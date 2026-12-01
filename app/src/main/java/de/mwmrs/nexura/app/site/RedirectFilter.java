package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.redirect.RedirectService;
import de.mwmrs.nexura.core.site.ReservedPaths;
import de.mwmrs.nexura.core.user.UserService;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.vertx.http.runtime.security.QuarkusHttpUser;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

/**
 * Runs before the site routes (SPEC §8.1): removes trailing slashes, so every page has exactly
 * one URL, then checks the {@code redirect} table. System paths are skipped; they can never be
 * redirected. Runs after Quarkus authenticated the request, because redirects to content depend on
 * the viewer; a redirect the viewer may not follow is as if it did not exist.
 */
@Singleton
public class RedirectFilter {

    private final RedirectService redirects;
    private final UserService users;

    RedirectFilter(RedirectService redirects, UserService users) {
        this.redirects = redirects;
        this.users = users;
    }

    void register(@Observes Router router) {
        router.route()
                .method(HttpMethod.GET)
                .method(HttpMethod.HEAD)
                .order(-80)
                .handler(rc -> {
                    String path = rc.normalizedPath();
                    if (path.equals("/") || ReservedPaths.UNREDIRECTED.contains(ReservedPaths.firstSegment(path))) {
                        rc.next();
                    } else if (path.endsWith("/")) {
                        // Leading slashes go too: "//host" would be a protocol-relative open redirect.
                        String target = "/" + path.replaceAll("^/+|/+$", "");
                        String query = rc.request().query();
                        send(rc, new RedirectService.Match(301, query == null ? target : target + "?" + query));
                    } else {
                        rc.vertx().executeBlocking(() -> redirects.resolve(path, () -> viewer(rc)), false)
                                .onSuccess(match -> match.ifPresentOrElse(m -> send(rc, m), rc::next))
                                .onFailure(rc::fail);
                    }
                });
    }

    /** The viewer as in {@code ViewerResolver}, which needs a request scope that does not exist here. */
    private Viewer viewer(RoutingContext rc) {
        if (!(rc.user() instanceof QuarkusHttpUser user)) {
            return Viewer.ANONYMOUS;
        }
        SecurityIdentity identity = user.getSecurityIdentity();
        return identity.isAnonymous() ? Viewer.ANONYMOUS : users.viewerFor(identity.getPrincipal().getName());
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
