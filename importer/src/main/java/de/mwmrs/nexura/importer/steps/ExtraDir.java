package de.mwmrs.nexura.importer.steps;

import java.nio.file.Path;

/**
 * {@code --wp-extra-dir}: files outside the uploads directory that content refers to.
 *
 * @param prefix path of the old site with a slash at both ends, e.g. {@code /wp-content/pcloud/}
 * @param dir    where the files below it are
 */
public record ExtraDir(String prefix, Path dir) {
}
