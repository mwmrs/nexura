package de.mwmrs.nexura.app.web;

import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.web.Router;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

/**
 * Serves the admin's index.html for client-side routes such as {@code /admin/posts/42}.
 *
 * <p>Quinoa's own SPA routing only kicks in when no other route answers, but the public site's
 * JAX-RS resources live at the root path and answer every request. Paths that look like files
 * (with an extension) are left alone so that missing assets still return 404, and so are paths
 * starting with {@code @}, which the Vite dev server uses for its own modules ({@code @vite/client}).
 *
 * <p>{@code /admin} without the trailing slash would otherwise reach the public site and get its
 * 404 page; it is redirected to {@code /admin/}. The public site's {@code RedirectFilter} skips
 * {@code /admin}, so this is the only place that handles it.
 */
@Singleton
public class AdminSpaRouting {

    static final String CLIENT_ROUTE = "^/admin/(?!@)(?!.*\\.[^/]+$).+";

    void register(@Observes Router router) {
        // A plain route("/admin") would also match "/admin/" and redirect in a loop.
        router.routeWithRegex("^/admin$")
                .method(HttpMethod.GET)
                .method(HttpMethod.HEAD)
                .order(-100)
                .handler(rc -> rc.response()
                        .setStatusCode(301)
                        .putHeader(HttpHeaders.LOCATION, "/admin/")
                        .putHeader(HttpHeaders.CACHE_CONTROL, "no-store")
                        .end());
        router.routeWithRegex(CLIENT_ROUTE)
                .method(HttpMethod.GET)
                .method(HttpMethod.HEAD)
                .order(-100)
                .handler(rc -> rc.reroute("/admin/"));
    }
}
