package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.importer.convert.Links;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/** Notes which files of {@code --wp-extra-dir} the converter asks for, so that only those are imported. */
final class RecordingLinks implements Links {

    private final WpLinks links;
    private final Set<String> paths = new TreeSet<>();

    RecordingLinks(WpLinks links) {
        this.links = links;
    }

    /** Decoded paths on the old site. */
    Set<String> paths() {
        return paths;
    }

    @Override
    public Optional<Upload.Imported> attachment(long attachmentId) {
        return links.attachment(attachmentId);
    }

    @Override
    public Upload upload(String url) {
        links.extraPath(url).ifPresent(paths::add);
        return links.upload(url);
    }

    @Override
    public String relativize(String url) {
        return links.relativize(url);
    }

    @Override
    public boolean isOwn(String url) {
        return links.isOwn(url);
    }
}
