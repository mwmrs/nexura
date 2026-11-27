package de.mwmrs.nexura.app.web;

import de.mwmrs.nexura.core.config.NexuraConfig;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.Router;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import org.jboss.logging.Logger;

/**
 * Optional restriction of the admin area to configured networks (SPEC §13.4,
 * {@code nexura.admin.allowed-networks}). Outside them, {@code /admin} answers 404 as if it did
 * not exist; the staff endpoints of the API are closed by {@code app.api.AdminNetworkFilter}.
 * The public site, login and account pages stay reachable, and so do API endpoints any signed-in
 * user may call (comments). The client IP comes from {@link ClientAddress}, so forwarded headers
 * count only from trusted proxies.
 *
 * <p>Refused requests are not written to the audit log (a scan would flood the database), only
 * logged at debug level.
 */
@Singleton
public class AdminNetworks {

    private static final Logger LOG = Logger.getLogger(AdminNetworks.class);

    private final Networks allowed;
    private final ClientAddress clients;

    AdminNetworks(NexuraConfig config, ClientAddress clients) {
        this.allowed = Networks.parse(config.admin().allowedNetworks().orElse(""), "nexura.admin.allowed-networks");
        this.clients = clients;
    }

    /** Whether the request may use the admin area; always true without a configured list. */
    public boolean allows(HttpServerRequest request) {
        if (allowed.isEmpty()) {
            return true;
        }
        if (allowed.contains(clients.of(request))) {
            return true;
        }
        LOG.debugf("admin area refused outside the allowed networks: %s", request.path());
        return false;
    }

    // Before AdminSpaRouting (-100) and Quinoa, for all methods.
    void register(@Observes Router router) {
        router.routeWithRegex("^/admin(/.*)?$")
                .order(-200)
                .handler(rc -> {
                    if (allows(rc.request())) {
                        rc.next();
                    } else {
                        rc.response()
                                .setStatusCode(404)
                                .putHeader(HttpHeaders.CACHE_CONTROL, "private, no-store")
                                .end();
                    }
                });
    }
}
