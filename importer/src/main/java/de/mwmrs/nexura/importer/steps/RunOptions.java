package de.mwmrs.nexura.importer.steps;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The parts of the command line the steps need.
 *
 * @param uploadsDir     {@code --wp-uploads-dir}, required for the media step
 * @param replacementsDir {@code --wp-replacements-dir}: converted files that replace others
 * @param extraDirs      {@code --wp-extra-dir}
 * @param siteUrl        {@code --wp-site-url}; the options {@code home} and {@code siteurl} count as well
 * @param mediaOriginals {@code --media-originals}
 * @param publicIds      {@code --public-ids}: WordPress IDs of content that becomes public
 * @param dryRun         {@code --dry-run}: nothing goes to the bucket
 */
public record RunOptions(Optional<Path> uploadsDir, Optional<Path> replacementsDir, List<ExtraDir> extraDirs,
        Optional<URI> siteUrl, boolean mediaOriginals, Set<Long> publicIds, boolean dryRun) {

    public static final RunOptions NONE = new RunOptions(Optional.empty(), Optional.empty(), List.of(), Optional.empty(),
            false, Set.of(), false);
}
