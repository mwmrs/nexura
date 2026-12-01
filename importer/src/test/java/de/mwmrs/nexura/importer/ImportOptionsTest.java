package de.mwmrs.nexura.importer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.steps.ExtraDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImportOptionsTest {

    private static final List<String> BASE = List.of("--wp-jdbc-url=jdbc:mariadb://db:3306/wordpress", "--wp-user=reader",
            "--wp-uploads-dir=/srv/wp/uploads");

    @TempDir
    Path dir;

    @Test
    void readsThePasswordFromAFileWithoutTheTrailingNewline() throws Exception {
        Path file = dir.resolve("pw");
        Files.writeString(file, " geheim \n");
        ImportOptions options = parse(with("--wp-password-file=" + file), Map.of());
        assertEquals(" geheim ", options.wpPassword());
        assertEquals("wp_", options.tablePrefix());
        assertEquals(EnumSet.allOf(Step.class), options.steps());
        assertFalse(options.dryRun());
        assertFalse(options.toString().contains("geheim"));
    }

    @Test
    void readsThePasswordFromTheEnvironment() throws Exception {
        assertEquals("aus-env", parse(BASE, Map.of(ImportOptions.PASSWORD_ENV, "aus-env")).wpPassword());
    }

    @Test
    void neverTakesThePasswordAsArgument() {
        assertThrows(UsageException.class, () -> parse(with("--wp-password=geheim"), Map.of(ImportOptions.PASSWORD_ENV, "x")));
        assertThrows(UsageException.class, () -> parse(BASE, Map.of()));
        assertThrows(UsageException.class, () -> parse(List.of("--wp-jdbc-url=jdbc:mariadb://db/wp?password=x",
                "--wp-user=reader"), Map.of(ImportOptions.PASSWORD_ENV, "x")));
    }

    @Test
    void rejectsPrefixesThatCouldInjectSql() {
        for (String prefix : List.of("wp_;DROP TABLE x;--", "wp`", "wp ", "", "a".repeat(33), "wp-")) {
            assertThrows(UsageException.class,
                    () -> parse(with("--wp-table-prefix=" + prefix), Map.of(ImportOptions.PASSWORD_ENV, "x")), prefix);
        }
    }

    @Test
    void parsesStepsAndFlags() throws Exception {
        ImportOptions options = parse(with("--only=settings,users", "--dry-run", "--report-dir=/tmp/r",
                "--wp-site-url=https://famz.test"), Map.of(ImportOptions.PASSWORD_ENV, "x"));
        assertEquals(EnumSet.of(Step.USERS, Step.SETTINGS), options.steps());
        assertTrue(options.dryRun());
        assertEquals(Path.of("/tmp/r"), options.reportDir());
        assertEquals(Set.of(), options.publicIds());
        assertEquals(Set.of(12L, 34L), parse(with("--public-ids=34,12,12"), Map.of(ImportOptions.PASSWORD_ENV, "x"))
                .publicIds());
        assertEquals("famz.test", options.siteUrl().orElseThrow().getHost());
    }

    @Test
    void rejectsInvalidArguments() {
        Map<String, String> env = Map.of(ImportOptions.PASSWORD_ENV, "x");
        assertThrows(UsageException.class, () -> parse(with("--only=users,posts"), env));
        assertThrows(UsageException.class, () -> parse(with("--unknown"), env));
        assertThrows(UsageException.class, () -> parse(with("--dry-run=yes"), env));
        for (String ids : List.of("", "1,", "impressum", "1;2", "-1", "1, 2", "1234567890123456789")) {
            assertThrows(UsageException.class, () -> parse(with("--public-ids=" + ids), env), ids);
        }
        assertThrows(UsageException.class, () -> parse(with("--wp-site-url=ftp://famz.test"), env));
        assertThrows(UsageException.class, () -> parse(List.of("--wp-user=reader", "--only=users"), env));
        assertThrows(UsageException.class, () -> parse(List.of("--wp-jdbc-url=jdbc:mysql://db/wp", "--wp-user=r"), env));
        assertThrows(UsageException.class, () -> parse(with("--wp-user=other"), env));
        // the media step needs the uploads directory
        assertThrows(UsageException.class, () -> parse(List.of("--wp-jdbc-url=jdbc:mariadb://db/wp", "--wp-user=r"), env));
    }

    @Test
    void extraDirectories() throws Exception {
        Map<String, String> env = Map.of(ImportOptions.PASSWORD_ENV, "x");
        ImportOptions options = parse(with("--wp-extra-dir=/wp-content/pcloud=/srv/a=b", "--wp-extra-dir=/files/=/srv/f",
                "--wp-replacements-dir=/srv/neu"), env);
        assertEquals(List.of(new ExtraDir("/wp-content/pcloud/", Path.of("/srv/a=b")),
                new ExtraDir("/files/", Path.of("/srv/f"))), options.extraDirs());
        assertEquals(Path.of("/srv/neu"), options.replacementsDir().orElseThrow());
        assertEquals(List.of(), parse(BASE, env).extraDirs());
        for (String value : List.of("", "/x", "/x=", "=/srv", "/=/srv", "x=/srv", "/a/../b=/srv", "/a//b=/srv",
                "/wp-content/uploads=/srv", "/wp-content=/srv", "/wp-content/uploads/2024=/srv")) {
            assertThrows(UsageException.class, () -> parse(with("--wp-extra-dir=" + value), env), value);
        }
        assertThrows(UsageException.class, () -> parse(with("--wp-extra-dir=/a=/srv", "--wp-extra-dir=/a/b=/srv"), env));
        assertThrows(UsageException.class, () -> parse(with("--wp-replacements-dir=/a", "--wp-replacements-dir=/b"), env));
    }

    private static List<String> with(String... more) {
        List<String> args = new ArrayList<>(BASE);
        args.addAll(List.of(more));
        return args;
    }

    private static ImportOptions parse(List<String> args, Map<String, String> env) throws UsageException {
        return ImportOptions.parse(args, env::get);
    }
}
