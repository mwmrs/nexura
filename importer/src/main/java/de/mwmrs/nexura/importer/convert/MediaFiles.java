package de.mwmrs.nexura.importer.convert;

import java.util.Locale;
import java.util.Set;

/** File names that look like audio or video; what a file really is decides its signature. */
public final class MediaFiles {

    private static final Set<String> AUDIO = Set.of("mp3", "m4a", "ogg", "oga", "wav", "flac", "aac", "wma");
    private static final Set<String> VIDEO = Set.of("mp4", "m4v", "mov", "webm", "ogv", "avi", "wmv", "mkv", "3gp");

    private MediaFiles() {
    }

    public static boolean isAudioOrVideo(String url) {
        return AUDIO.contains(extension(url)) || VIDEO.contains(extension(url));
    }

    /** German word for what the file seems to be. */
    static String label(String url) {
        return AUDIO.contains(extension(url)) ? "Audio" : VIDEO.contains(extension(url)) ? "Video" : "Datei";
    }

    /** Lower-case extension of a path or URL; empty if there is none. */
    static String extension(String url) {
        String path = url == null ? "" : url.replaceAll("[?#].*$", "");
        String name = path.substring(path.lastIndexOf('/') + 1);
        return name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
    }
}
