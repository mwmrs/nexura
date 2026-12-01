package de.mwmrs.nexura.importer.convert;

import java.util.ArrayList;
import java.util.List;

/** Remarks of one conversion for the import report, by category. */
public final class Remarks {

    /** One remark. */
    public record Remark(String category, String text) {
    }

    public static final String DROPPED = "Entfallene Blöcke";
    public static final String NOT_IMPORTED_FILES = "Nicht übernommene Dateien";
    public static final String EXTERNAL_MEDIA = "Fremde Audio- und Videodateien als Link";
    public static final String EMBEDS = "Embeds als Link";
    public static final String SHORTCODES = "Unbekannte Shortcodes";
    public static final String HTML = "Als HTML übernommen";
    public static final String NOTES = "Hinweise";

    private final List<Remark> remarks = new ArrayList<>();

    public void add(String category, String text) {
        Remark remark = new Remark(category, text);
        if (!remarks.contains(remark)) {
            remarks.add(remark);
        }
    }

    public List<Remark> all() {
        return List.copyOf(remarks);
    }
}
