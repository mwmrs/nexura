package de.mwmrs.nexura.app;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import de.mwmrs.nexura.app.web.TestOnlyResource;
import de.mwmrs.nexura.core.testing.NexuraArchRules;
import org.junit.jupiter.api.Test;

/** Guards the guard: the endpoint rule must flag a resource method without access annotation. */
class ArchitectureRulesDetectViolationsTest {

    @Test
    void flagsUnannotatedEndpoint() {
        var result = NexuraArchRules.ENDPOINTS_DECLARE_PERMISSION
                .evaluate(new ClassFileImporter().importClasses(TestOnlyResource.class));
        assertTrue(result.hasViolation());
        assertTrue(result.getFailureReport().toString().contains("unannotated"));
    }
}
