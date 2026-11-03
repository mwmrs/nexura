package de.mwmrs.nexura.core.testing;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;

/** The test containers use the images of {@code deploy/compose.yaml}, which Dependabot updates. */
class ImageDigestsTest {

    @Test
    void testImagesMatchCompose() throws IOException {
        String compose = Files.readString(Repository.file("deploy/compose.yaml"));
        assertTrue(compose.contains("image: " + PostgresTestResource.IMAGE.asCanonicalNameString()),
                "PostgresTestResource.IMAGE differs from deploy/compose.yaml");
        assertTrue(compose.contains("image: " + GarageTestResource.IMAGE.asCanonicalNameString()),
                "GarageTestResource.IMAGE differs from deploy/compose.yaml");
    }
}
