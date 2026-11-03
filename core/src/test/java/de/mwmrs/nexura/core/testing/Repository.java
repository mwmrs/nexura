package de.mwmrs.nexura.core.testing;

import java.nio.file.Files;
import java.nio.file.Path;

/** Files of the repository, found from the module directory the tests run in. */
final class Repository {

    private Repository() {
    }

    static Path file(String relative) {
        Path dir = Path.of("").toAbsolutePath();
        while (dir != null) {
            Path file = dir.resolve(relative);
            if (Files.isRegularFile(file)) {
                return file;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException(relative + " not found");
    }
}
