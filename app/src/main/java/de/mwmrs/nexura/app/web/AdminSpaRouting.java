package de.mwmrs.nexura.app.web;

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
 */
@Singleton
public class AdminSpaRouting {

    static final String CLIENT_ROUTE = "^/admin/(?!@)(?!.*\\.[^/]+$).+";

    void register(@Observes Router router) {
        router.routeWithRegex(CLIENT_ROUTE)
                .method(HttpMethod.GET)
                .method(HttpMethod.HEAD)
                .order(-100)
                .handler(rc -> rc.reroute("/admin/"));
    }
}
