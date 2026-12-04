package de.mwmrs.nexura.core.admin;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Properties;

/**
 * The server's build as Maven recorded it in {@value #RESOURCE} (app module, filtered resource):
 * project version, Git commit (build argument {@code NEXURA_COMMIT}, the image build has no
 * {@code .git}) and build time. Missing or unfiltered values become {@code dev} or {@code null}.
 */
record BuildInfo(String version, String commit, OffsetDateTime builtAt) {

    static final String RESOURCE = "META-INF/nexura-build.properties";
    static final String UNKNOWN = "dev";

    static BuildInfo load() {
        Properties properties = new Properties();
        try (InputStream in = BuildInfo.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in != null) {
                properties.load(in);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return of(properties);
    }

    static BuildInfo of(Properties properties) {
        String time = value(properties, "time");
        OffsetDateTime builtAt = null;
        if (time != null) {
            try {
                builtAt = OffsetDateTime.parse(time);
            } catch (DateTimeParseException e) {
                // left out, like a missing time
            }
        }
        String version = value(properties, "version");
        String commit = value(properties, "commit");
        return new BuildInfo(version == null ? UNKNOWN : version, commit == null ? UNKNOWN : commit, builtAt);
    }

    /** The value, or {@code null} if it is missing, empty, or a placeholder Maven did not replace. */
    private static String value(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank() || value.contains("${") || value.equals("unknown")) {
            return null;
        }
        return value.strip();
    }
}
