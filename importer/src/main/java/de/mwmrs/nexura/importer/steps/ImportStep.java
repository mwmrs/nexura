package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.importer.report.Step;

/**
 * One step of the import (SPEC §16.2). Runs inside a transaction opened by the caller, unless
 * {@link #ownTransactions()} (then it opens its own; in a dry run it still runs in the dry run's
 * transaction).
 */
public interface ImportStep {

    /** Value of {@code import_mapping.source_system} for WordPress. */
    String SYSTEM = "wordpress";

    Step step();

    void run(StepContext context) throws Exception;

    /** True for steps that work outside a transaction, e.g. because they re-encode files. */
    default boolean ownTransactions() {
        return false;
    }
}
