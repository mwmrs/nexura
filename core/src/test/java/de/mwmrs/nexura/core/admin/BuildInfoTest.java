package de.mwmrs.nexura.core.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.OffsetDateTime;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class BuildInfoTest {

    @Test
    void readsFilteredValues() {
        BuildInfo info = BuildInfo.of(properties("1.0.0", "6120851", "2026-12-04T12:03:07Z"));
        assertEquals("1.0.0", info.version());
        assertEquals("6120851", info.commit());
        assertEquals(OffsetDateTime.parse("2026-12-04T12:03:07Z"), info.builtAt());
    }

    @Test
    void unfilteredOrMissingValuesBecomeDev() {
        BuildInfo info = BuildInfo.of(properties("${project.version}", "${env.NEXURA_COMMIT}", "${nexura.build.time}"));
        assertEquals("dev", info.version());
        assertEquals("dev", info.commit());
        assertNull(info.builtAt());
        assertEquals("dev", BuildInfo.of(properties("1.0.0", "unknown", "garbage")).commit(),
                "the Dockerfile's default build argument");
        assertNull(BuildInfo.of(new Properties()).builtAt());
    }

    private static Properties properties(String version, String commit, String time) {
        Properties properties = new Properties();
        properties.setProperty("version", version);
        properties.setProperty("commit", commit);
        properties.setProperty("time", time);
        return properties;
    }
}
