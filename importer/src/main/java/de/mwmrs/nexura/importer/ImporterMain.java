package de.mwmrs.nexura.importer;

import de.mwmrs.nexura.importer.report.ImportReport;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Entry point of the WordPress importer (SPEC §16). Exit codes: 0 success, 1 import failed, 2 usage. */
@QuarkusMain
public class ImporterMain implements QuarkusApplication {

    static final String USAGE = """
            Usage: java -jar nexura-importer.jar \\
              --wp-jdbc-url=jdbc:mariadb://host:3306/wordpress \\
              --wp-user=<user> --wp-password-file=<file> \\
              [--wp-table-prefix=wp_] \\
              [--wp-uploads-dir=<path to wp-content/uploads>] \\
              [--wp-extra-dir=<path prefix>=<directory>]... [--wp-replacements-dir=<directory>] \\
              [--wp-site-url=<https://old-domain>] \\
              [--dry-run] [--media-originals] \\
              [--only=users,terms,media,content,comments,menus,settings,redirects] \\
              [--report-dir=<directory for import-report-<time>.md>]

            The password can also come from the environment variable NEXURA_WP_PASSWORD.
            """;

    @Inject
    Importer importer;

    @Override
    public int run(String... args) {
        List<String> arguments = List.of(args);
        if (arguments.isEmpty() || arguments.contains("--help")) {
            System.out.print(USAGE);
            return arguments.isEmpty() ? 2 : 0;
        }
        ImportOptions options;
        try {
            options = ImportOptions.parse(arguments, System::getenv);
        } catch (UsageException e) {
            System.err.println(e.getMessage());
            System.err.print(USAGE);
            return 2;
        }
        ImportReport report = importer.run(options);
        System.out.println(report.markdown());
        try {
            Path file = report.write(options.reportDir());
            System.out.println("Bericht: " + file.toAbsolutePath());
        } catch (IOException e) {
            System.err.println("Cannot write the report: " + e.getMessage());
            return 1;
        }
        return report.failed() ? 1 : 0;
    }
}
