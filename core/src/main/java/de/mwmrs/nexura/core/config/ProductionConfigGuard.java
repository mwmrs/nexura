package de.mwmrs.nexura.core.config;

import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Refuses to start in production if the configuration contains unsafe values. Settings that only
 * the web app uses (base URL, SMTP, keys) are checked by the app's {@code WebConfigGuard}.
 */
@Singleton
public class ProductionConfigGuard {

    private final NexuraConfig config;
    private final Optional<String> appUser;
    private final Optional<String> migrationUser;

    ProductionConfigGuard(
            NexuraConfig config,
            @ConfigProperty(name = "quarkus.datasource.username") Optional<String> appUser,
            @ConfigProperty(name = "quarkus.datasource.migration.username") Optional<String> migrationUser) {
        this.config = config;
        this.appUser = appUser;
        this.migrationUser = migrationUser;
    }

    void onStart(@Observes StartupEvent event) {
        if (LaunchMode.current() != LaunchMode.NORMAL) {
            return;
        }
        List<String> violations = check(config, appUser, migrationUser);
        if (!violations.isEmpty()) {
            throw new IllegalStateException(
                    "Unsafe configuration for production: " + String.join("; ", violations));
        }
    }

    static List<String> check(
            NexuraConfig config, Optional<String> appUser, Optional<String> migrationUser) {
        List<String> violations = new ArrayList<>();
        if (config.themes().devMode()) {
            violations.add("nexura.themes.dev-mode must be false");
        }
        if (appUser.isPresent() && appUser.equals(migrationUser)) {
            violations.add("the application must not connect with the migration role");
        }
        NexuraConfig.Argon2 argon2 = config.auth().argon2();
        if (argon2.memoryKib() < 19456 || argon2.iterations() < 2 || argon2.parallelism() < 1) {
            violations.add("nexura.auth.argon2 must be at least m=19456, t=2, p=1 (OWASP minimum)");
        }
        if (!config.importing().forcePasswordChange()) {
            violations.add("nexura.import.force-password-change must be true");
        }
        return violations;
    }
}
