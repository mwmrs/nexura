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

    /** pg_dump/pg_restore of the backup (service {@code backup-db}) must match the server. */
    @Test
    void backupUsesTheServerImage() throws IOException {
        String compose = Files.readString(Repository.file("deploy/compose.yaml"));
        String image = "image: " + PostgresTestResource.IMAGE.asCanonicalNameString();
        long postgresImages = compose.lines().filter(l -> l.strip().startsWith("image: postgres")).count();
        long sameImage = compose.lines().filter(l -> l.strip().equals(image)).count();
        assertTrue(postgresImages == 2 && sameImage == 2,
                "postgres and backup-db must use the same image in deploy/compose.yaml");
    }
}
