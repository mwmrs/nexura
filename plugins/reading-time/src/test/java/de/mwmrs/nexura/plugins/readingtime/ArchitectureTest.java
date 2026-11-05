package de.mwmrs.nexura.plugins.readingtime;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import de.mwmrs.nexura.core.testing.NexuraArchRules;
import de.mwmrs.nexura.core.testing.plugin.PluginConformance;
import org.junit.jupiter.api.Test;

class ArchitectureTest {

    @Test
    void followsTheArchitectureRules() {
        JavaClasses classes = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("de.mwmrs.nexura.plugins.readingtime", "de.mwmrs.nexura.plugin");
        NexuraArchRules.ALL.forEach(rule -> rule.check(classes));
    }

    @Test
    void conformsToThePluginRules() {
        PluginConformance.check();
    }
}
