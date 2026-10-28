package de.mwmrs.nexura.importer;

import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;
import java.util.List;

/** Entry point of the WordPress importer (SPEC §16). The import itself follows in M7. */
@QuarkusMain
public class ImporterMain implements QuarkusApplication {

    static final String USAGE = """
            Usage: java -jar nexura-importer.jar \\
              --wp-jdbc-url=jdbc:mariadb://host:3306/wordpress \\
              --wp-user=<user> --wp-password-file=<file> \\
              --wp-table-prefix=wp_ \\
              --wp-uploads-dir=<path to wp-content/uploads> \\
              --wp-site-url=<https://old-domain> \\
              [--dry-run] [--only=users,terms,media,content,comments,menus,settings]
            """;

    @Override
    public int run(String... args) {
        List<String> arguments = List.of(args);
        if (arguments.isEmpty() || arguments.contains("--help")) {
            System.out.print(USAGE);
            return arguments.isEmpty() ? 2 : 0;
        }
        System.err.println("The WordPress import is not implemented yet (milestone M7).");
        return 1;
    }
}
