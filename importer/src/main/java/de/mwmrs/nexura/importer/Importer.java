package de.mwmrs.nexura.importer;

import de.mwmrs.nexura.importer.report.ImportReport;
import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.steps.ImportStep;
import de.mwmrs.nexura.importer.steps.RunOptions;
import de.mwmrs.nexura.importer.steps.StepContext;
import de.mwmrs.nexura.importer.wp.WpSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.control.ActivateRequestContext;
import jakarta.enterprise.inject.Instance;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.jboss.logging.Logger;

/**
 * Runs the selected steps in the order of SPEC §16.2. Each step has its own transaction (the media
 * step one per file, {@link ImportStep#ownTransactions()}); if one fails, it is rolled back and the
 * following steps are not run, because they build on its mappings. A dry run runs all steps in one transaction that is rolled back at the end, so later
 * steps see the mappings of earlier ones exactly as in a real run.
 */
@ApplicationScoped
public class Importer {

    private static final Logger LOG = Logger.getLogger(Importer.class);
    private static final Pattern EMAIL = Pattern.compile("[^\\s@()'\"<>=,]+@[^\\s@()'\"<>=,]+");

    private final Map<Step, ImportStep> steps = new EnumMap<>(Step.class);
    private final Clock clock;

    Importer(Instance<ImportStep> steps, Clock clock) {
        steps.forEach(step -> this.steps.put(step.step(), step));
        this.clock = clock;
    }

    /** The request context is needed by {@code QuarkusTransaction.begin()} (dry run) in command mode. */
    @ActivateRequestContext
    public ImportReport run(ImportOptions options) {
        ImportReport report = new ImportReport(OffsetDateTime.now(clock), options.dryRun());
        List<ImportStep> selected = options.steps().stream()
                .sorted(Comparator.naturalOrder())
                .filter(step -> {
                    if (steps.containsKey(step)) {
                        return true;
                    }
                    report.section(step).skip("Dieser Schritt ist noch nicht verfügbar.");
                    return false;
                })
                .map(steps::get)
                .toList();
        try (WpSource source = WpSource.open(options.wpJdbcUrl(), options.wpUser(), options.wpPassword(),
                options.tablePrefix())) {
            RunOptions run = new RunOptions(options.uploadsDir(), options.replacementsDir(), options.extraDirs(),
                    options.siteUrl(), options.mediaOriginals(), options.publicIds(), options.dryRun());
            if (options.dryRun()) {
                dryRun(selected, source, report, run);
            } else {
                for (ImportStep step : selected) {
                    if (!runInOwnTransaction(step, source, report, run)) {
                        break;
                    }
                }
            }
        } catch (SQLException e) {
            LOG.debug("WordPress database", e);
            report.note("**Fehler:** Die WordPress-Datenbank ist nicht erreichbar oder nicht lesbar ("
                    + safeMessage(e) + ").");
            report.section(selected.isEmpty() ? Step.USERS : selected.getFirst().step())
                    .fail("WordPress-Datenbank nicht lesbar.");
        }
        return report;
    }

    private boolean runInOwnTransaction(ImportStep step, WpSource source, ImportReport report, RunOptions run) {
        StepContext context = new StepContext(source, report.section(step.step()), run);
        try {
            if (step.ownTransactions()) {
                step.run(context);
            } else {
                QuarkusTransaction.requiringNew().call(() -> {
                    step.run(context);
                    return null;
                });
            }
        } catch (Exception e) {
            fail(step, e, report);
            return false;
        }
        context.afterCommitWork().forEach(Runnable::run);
        return true;
    }

    private void dryRun(List<ImportStep> selected, WpSource source, ImportReport report, RunOptions run) {
        QuarkusTransaction.begin();
        try {
            for (ImportStep step : selected) {
                try {
                    step.run(new StepContext(source, report.section(step.step()), run));
                } catch (Exception e) {
                    fail(step, e, report);
                    break;
                }
            }
        } finally {
            QuarkusTransaction.rollback();
        }
    }

    private static void fail(ImportStep step, Exception e, ImportReport report) {
        LOG.errorf("Import step %s failed: %s", step.step().code(), safeMessage(e));
        LOG.debug("Import step failed", e);
        report.section(step.step()).fail(safeMessage(e));
    }

    /** The exception chain's innermost message without e-mail addresses (constraint violations quote values). */
    static String safeMessage(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage() == null ? "" : ": " + root.getMessage().strip();
        return EMAIL.matcher(root.getClass().getSimpleName() + message).replaceAll("<E-Mail-Adresse>");
    }
}
