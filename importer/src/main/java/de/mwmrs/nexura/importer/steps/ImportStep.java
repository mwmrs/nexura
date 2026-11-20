package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.importer.report.Step;

/** One step of the import (SPEC §16.2). Runs inside a transaction opened by the caller. */
public interface ImportStep {

    /** Value of {@code import_mapping.source_system} for WordPress. */
    String SYSTEM = "wordpress";

    Step step();

    void run(StepContext context) throws Exception;
}
