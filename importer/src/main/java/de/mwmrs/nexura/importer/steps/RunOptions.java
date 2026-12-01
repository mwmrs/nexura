package de.mwmrs.nexura.importer.steps;

import java.net.URI;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

/**
 * The parts of the command line the steps need.
 *
 * @param uploadsDir     {@code --wp-uploads-dir}, required for the media step
 * @param siteUrl        {@code --wp-site-url}; the options {@code home} and {@code siteurl} count as well
 * @param mediaOriginals {@code --media-originals}
 * @param publicIds      {@code --public-ids}: WordPress IDs of content that becomes public
 * @param dryRun         {@code --dry-run}: nothing goes to the bucket
 */
public record RunOptions(Optional<Path> uploadsDir, Optional<URI> siteUrl, boolean mediaOriginals,
        Set<Long> publicIds, boolean dryRun) {

    public static final RunOptions NONE = new RunOptions(Optional.empty(), Optional.empty(), false, Set.of(), false);
}
