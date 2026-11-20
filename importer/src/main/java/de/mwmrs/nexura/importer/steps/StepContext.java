package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.wp.WpSource;
import java.util.ArrayList;
import java.util.List;

/**
 * What a step works with. Work registered with {@link #afterCommit} runs only after the step's
 * transaction has committed, and never in a dry run.
 */
public final class StepContext {

    private final WpSource source;
    private final ImportReport.Section report;
    private final RunOptions options;
    private final List<Runnable> afterCommit = new ArrayList<>();

    public StepContext(WpSource source, ImportReport.Section report) {
        this(source, report, RunOptions.NONE);
    }

    public StepContext(WpSource source, ImportReport.Section report, RunOptions options) {
        this.source = source;
        this.report = report;
        this.options = options;
    }

    public RunOptions options() {
        return options;
    }

    public WpSource source() {
        return source;
    }

    public ImportReport.Section report() {
        return report;
    }

    public void afterCommit(Runnable work) {
        afterCommit.add(work);
    }

    public List<Runnable> afterCommitWork() {
        return List.copyOf(afterCommit);
    }
}
