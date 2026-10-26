package de.mwmrs.nexura.app.web;

import de.mwmrs.nexura.core.auth.KeyRing;
import de.mwmrs.nexura.core.config.NexuraConfig;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Refuses to start the web app in production without the settings that login, e-mails and
 * sessions depend on. Complements {@code ProductionConfigGuard} in core, which the importer shares.
 */
@Singleton
public class WebConfigGuard {

    private final NexuraConfig config;

    WebConfigGuard(NexuraConfig config) {
        this.config = config;
    }

    void onStart(@Observes StartupEvent event) {
        if (LaunchMode.current() != LaunchMode.NORMAL) {
            return;
        }
        List<String> violations = check(config);
        if (!violations.isEmpty()) {
            throw new IllegalStateException("Unsafe configuration for production: " + String.join("; ", violations));
        }
    }

    static List<String> check(NexuraConfig config) {
        List<String> violations = new ArrayList<>();
        Optional<String> baseUrl = config.site().baseUrl();
        if (baseUrl.isEmpty() || !isHttpsOrigin(baseUrl.get())) {
            violations.add("nexura.site.base-url must be an https URL without path, query or fragment");
        }
        if (config.mail().host().isEmpty() || config.mail().from().isEmpty()) {
            violations.add("nexura.mail.host and nexura.mail.from must be set");
        }
        NexuraConfig.Keys keys = config.keys();
        if (!KeyRing.isValid(keys.totp()) || !KeyRing.isValid(keys.ipHash()) || !KeyRing.isValid(keys.csrf())) {
            violations.add("the secrets totp_encryption_key, ip_hash_key and csrf_key must contain at least "
                    + "32 random bytes as hex");
        }
        return violations;
    }

    private static boolean isHttpsOrigin(String value) {
        try {
            URI uri = new URI(value);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null
                    && (uri.getRawPath() == null || uri.getRawPath().isEmpty() || uri.getRawPath().equals("/"))
                    && uri.getRawQuery() == null && uri.getRawFragment() == null;
        } catch (Exception e) {
            return false;
        }
    }
}
