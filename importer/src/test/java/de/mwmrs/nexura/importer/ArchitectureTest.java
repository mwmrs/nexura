package de.mwmrs.nexura.importer;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.mwmrs.nexura.core.testing.NexuraArchRules;
import org.junit.jupiter.api.Test;

class ArchitectureTest {

    @Test
    void followsArchitectureRules() {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("de.mwmrs.nexura");
        NexuraArchRules.ALL.forEach(rule -> rule.check(classes));
    }
}
