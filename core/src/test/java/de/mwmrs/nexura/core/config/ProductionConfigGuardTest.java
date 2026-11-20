package de.mwmrs.nexura.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.smallrye.config.PropertiesConfigSource;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ProductionConfigGuardTest {

    @Test
    void defaultsAreSafe() {
        assertTrue(ProductionConfigGuard.check(config(Map.of()), Optional.of("app"), Optional.of("migrator"))
                .isEmpty());
    }

    @Test
    void rejectsThemeDevMode() {
        List<String> violations = ProductionConfigGuard.check(
                config(Map.of("nexura.themes.dev-mode", "true")), Optional.empty(), Optional.empty());
        assertEquals(1, violations.size());
    }

    @Test
    void rejectsApplicationUsingMigrationRole() {
        List<String> violations = ProductionConfigGuard.check(
                config(Map.of()), Optional.of("nexura_migrator"), Optional.of("nexura_migrator"));
        assertEquals(1, violations.size());
    }

    @Test
    void rejectsWeakArgon2Parameters() {
        List<String> violations = ProductionConfigGuard.check(
                config(Map.of("nexura.auth.argon2.memory-kib", "4096")), Optional.empty(), Optional.empty());
        assertEquals(1, violations.size());
    }

    @Test
    void rejectsImportWithoutForcedPasswordChange() {
        List<String> violations = ProductionConfigGuard.check(
                config(Map.of("nexura.import.force-password-change", "false")), Optional.empty(), Optional.empty());
        assertEquals(1, violations.size());
    }

    private static NexuraConfig config(Map<String, String> properties) {
        return new SmallRyeConfigBuilder()
                .withMapping(NexuraConfig.class)
                .withSources(new PropertiesConfigSource(properties, "test", 100))
                .build()
                .getConfigMapping(NexuraConfig.class);
    }
}
