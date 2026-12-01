package de.mwmrs.nexura.importer;

import de.mwmrs.nexura.importer.report.Step;
import de.mwmrs.nexura.importer.steps.ExtraDir;
import de.mwmrs.nexura.importer.wp.WpSource;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Command line of the importer (SPEC §16.1). The WordPress database password is never an
 * argument: it comes from {@code --wp-password-file} or the environment variable
 * {@value #PASSWORD_ENV}.
 */
public record ImportOptions(
        String wpJdbcUrl,
        String wpUser,
        String wpPassword,
        String tablePrefix,
        Optional<Path> uploadsDir,
        Optional<Path> replacementsDir,
        List<ExtraDir> extraDirs,
        Optional<URI> siteUrl,
        boolean dryRun,
        boolean mediaOriginals,
        Set<Long> publicIds,
        Set<Step> steps,
        Path reportDir) {

    public static final String PASSWORD_ENV = "NEXURA_WP_PASSWORD";
    private static final String EXTRA_DIR = "--wp-extra-dir";
    private static final String UPLOADS = "/wp-content/uploads/";
    private static final Set<String> VALUED = Set.of("--wp-jdbc-url", "--wp-user", "--wp-password-file",
            "--wp-table-prefix", "--wp-uploads-dir", "--wp-site-url", "--only", "--report-dir",
            "--public-ids", "--wp-replacements-dir");
    private static final Set<String> FLAGS = Set.of("--dry-run", "--media-originals");

    @Override
    public String toString() {
        // never print the password
        return "ImportOptions[" + wpJdbcUrl + ", prefix=" + tablePrefix + ", dryRun=" + dryRun + ", steps=" + steps + "]";
    }

    public static ImportOptions parse(List<String> args, UnaryOperator<String> env) throws UsageException {
        Map<String, String> values = new HashMap<>();
        Set<String> flags = new java.util.HashSet<>();
        List<ExtraDir> extraDirs = new ArrayList<>();
        for (String arg : args) {
            int eq = arg.indexOf('=');
            String name = eq < 0 ? arg : arg.substring(0, eq);
            if (name.equals("--wp-password")) {
                throw new UsageException("--wp-password is not supported: use --wp-password-file or " + PASSWORD_ENV);
            }
            if (name.equals(EXTRA_DIR) && eq > 0) {
                extraDirs.add(extraDir(arg.substring(eq + 1), extraDirs));
            } else if (FLAGS.contains(name) && eq < 0) {
                flags.add(name);
            } else if (VALUED.contains(name) && eq > 0) {
                if (values.put(name, arg.substring(eq + 1)) != null) {
                    throw new UsageException(name + " given twice");
                }
            } else {
                throw new UsageException("unknown argument: " + name);
            }
        }
        String url = required(values, "--wp-jdbc-url");
        if (!url.startsWith("jdbc:mariadb://")) {
            throw new UsageException("--wp-jdbc-url must start with jdbc:mariadb://");
        }
        if (url.toLowerCase(java.util.Locale.ROOT).contains("password")) {
            throw new UsageException("--wp-jdbc-url must not contain a password");
        }
        String user = required(values, "--wp-user");
        String prefix = values.getOrDefault("--wp-table-prefix", "wp_");
        if (!WpSource.PREFIX.matcher(prefix).matches()) {
            throw new UsageException("--wp-table-prefix may only contain letters, digits and _ (at most 32)");
        }
        Set<Step> steps = steps(values.get("--only"));
        if (steps.contains(Step.MEDIA) && values.get("--wp-uploads-dir") == null) {
            throw new UsageException("--wp-uploads-dir is required for the step media (or leave it out with --only)");
        }
        return new ImportOptions(url, user, password(values.get("--wp-password-file"), env), prefix,
                Optional.ofNullable(values.get("--wp-uploads-dir")).map(Path::of),
                Optional.ofNullable(values.get("--wp-replacements-dir")).map(Path::of), List.copyOf(extraDirs),
                siteUrl(values.get("--wp-site-url")),
                flags.contains("--dry-run"), flags.contains("--media-originals"), publicIds(values.get("--public-ids")),
                steps,
                Path.of(values.getOrDefault("--report-dir", ".")));
    }

    private static String required(Map<String, String> values, String name) throws UsageException {
        String value = values.get(name);
        if (value == null || value.isBlank()) {
            throw new UsageException(name + " is required");
        }
        return value.strip();
    }

    private static String password(String file, UnaryOperator<String> env) throws UsageException {
        if (file != null) {
            try {
                String password = Files.readString(Path.of(file), StandardCharsets.UTF_8);
                // Secret files usually end with a newline that is not part of the password.
                return password.endsWith("\r\n") ? password.substring(0, password.length() - 2)
                        : password.endsWith("\n") ? password.substring(0, password.length() - 1) : password;
            } catch (IOException e) {
                throw new UsageException("cannot read --wp-password-file: " + e.getClass().getSimpleName());
            }
        }
        String password = env.apply(PASSWORD_ENV);
        if (password == null) {
            throw new UsageException("the WordPress database password is missing: --wp-password-file or " + PASSWORD_ENV);
        }
        return password;
    }

    /** {@code <path prefix>=<directory>}; the prefix must not overlap with the uploads or another one. */
    private static ExtraDir extraDir(String value, List<ExtraDir> others) throws UsageException {
        int eq = value.indexOf('=');
        String prefix = eq < 0 ? "" : value.substring(0, eq).replaceAll("/+$", "") + "/";
        if (eq < 0 || eq == value.length() - 1 || !prefix.matches("(/[A-Za-z0-9._~-]+)+/")
                || prefix.contains("/../") || prefix.contains("/./")) {
            throw new UsageException("--wp-extra-dir must be <path prefix>=<directory>, e.g. /wp-content/extra=/srv/extra");
        }
        if (overlap(prefix, UPLOADS) || others.stream().anyMatch(o -> overlap(prefix, o.prefix()))) {
            throw new UsageException("--wp-extra-dir: " + prefix + " overlaps with the uploads or another directory");
        }
        return new ExtraDir(prefix, Path.of(value.substring(eq + 1)));
    }

    private static boolean overlap(String a, String b) {
        return a.startsWith(b) || b.startsWith(a);
    }

    private static Optional<URI> siteUrl(String value) throws UsageException {
        if (value == null) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(value.strip());
            if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null) {
                throw new UsageException("--wp-site-url must be an http(s) address");
            }
            return Optional.of(uri);
        } catch (URISyntaxException e) {
            throw new UsageException("--wp-site-url is not a valid address");
        }
    }

    /** WordPress IDs of posts and pages that become public. */
    private static Set<Long> publicIds(String value) throws UsageException {
        if (value == null) {
            return Set.of();
        }
        if (!value.matches("[0-9]{1,18}(,[0-9]{1,18})*")) {
            throw new UsageException("--public-ids must be WordPress IDs separated by commas");
        }
        Set<Long> ids = new java.util.TreeSet<>();
        for (String id : value.split(",")) {
            ids.add(Long.parseLong(id));
        }
        return ids;
    }

    private static Set<Step> steps(String only) throws UsageException {
        if (only == null) {
            return EnumSet.allOf(Step.class);
        }
        Set<Step> steps = EnumSet.noneOf(Step.class);
        for (String code : only.split(",")) {
            try {
                steps.add(Step.of(code.strip()));
            } catch (IllegalArgumentException e) {
                throw new UsageException("--only: unknown step " + code.strip());
            }
        }
        return steps;
    }
}
