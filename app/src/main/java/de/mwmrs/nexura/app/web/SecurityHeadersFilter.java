package de.mwmrs.nexura.app.web;

import de.mwmrs.nexura.core.config.NexuraConfig;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.core.MultiMap;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;

/**
 * Adds the security headers from SPEC §2.2 to every response of the public HTTP server,
 * including static files (admin, theme assets) and error responses.
 */
@Singleton
public class SecurityHeadersFilter {

    static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self'",
            "img-src 'self' data:",
            "font-src 'self'",
            "connect-src 'self'",
            // Video embeds, loaded only after a click (SPEC §7.2); no other third-party frames.
            "frame-src https://www.youtube-nocookie.com https://player.vimeo.com https://datawrapper.dwcdn.net",
            "object-src 'none'",
            "base-uri 'self'",
            "form-action 'self'",
            "frame-ancestors 'none'");

    /**
     * Only in dev mode ({@code quarkus:dev}) and only for the admin: the Vite dev server injects
     * CSS as {@code <style>} elements for hot reload. Not configurable, so it can never reach
     * production; tests and the packaged app use {@link #CONTENT_SECURITY_POLICY}.
     */
    static final String DEV_ADMIN_CONTENT_SECURITY_POLICY =
            CONTENT_SECURITY_POLICY.replace("style-src 'self'", "style-src 'self' 'unsafe-inline'");

    static final String PERMISSIONS_POLICY = String.join(", ",
            "accelerometer=()", "camera=()", "geolocation=()", "gyroscope=()", "magnetometer=()",
            "microphone=()", "payment=()", "usb=()", "interest-cohort=()", "browsing-topics=()");

    private final String strictTransportSecurity;
    private final boolean devMode = LaunchMode.current() == LaunchMode.DEVELOPMENT;

    SecurityHeadersFilter(NexuraConfig config) {
        NexuraConfig.Hsts hsts = config.security().hsts();
        this.strictTransportSecurity = hsts.enabled()
                ? "max-age=" + hsts.maxAge()
                        + (hsts.includeSubdomains() ? "; includeSubDomains" : "")
                        + (hsts.preload() ? "; preload" : "")
                : null;
    }

    void register(@Observes Filters filters) {
        filters.register(rc -> {
            rc.addHeadersEndHandler(v -> apply(rc.response().headers(), rc.normalizedPath()));
            rc.next();
        }, Integer.MAX_VALUE);
    }

    void apply(MultiMap headers, String path) {
        // A route may set a stricter policy (e.g. "sandbox" for PDFs, no referrer for previews); never overwrite it.
        if (!headers.contains("Content-Security-Policy")) {
            boolean devAdmin = devMode && (path.equals("/admin") || path.startsWith("/admin/"));
            headers.set("Content-Security-Policy", devAdmin ? DEV_ADMIN_CONTENT_SECURITY_POLICY : CONTENT_SECURITY_POLICY);
        }
        headers.set("X-Content-Type-Options", "nosniff");
        if (!headers.contains("Referrer-Policy")) {
            headers.set("Referrer-Policy", "strict-origin-when-cross-origin");
        }
        headers.set("Permissions-Policy", PERMISSIONS_POLICY);
        headers.set("Cross-Origin-Opener-Policy", "same-origin");
        // Other sites may not embed our responses; media may, so that public images also appear in
        // web feed readers. Protected media need the strict session cookie, which such requests lack.
        headers.set("Cross-Origin-Resource-Policy", path.startsWith("/media/") ? "cross-origin" : "same-origin");
        headers.set("X-Frame-Options", "DENY");
        if (strictTransportSecurity != null) {
            headers.set("Strict-Transport-Security", strictTransportSecurity);
        }
        headers.remove("Server");
        headers.remove("X-Powered-By");
    }
}
