package de.mwmrs.nexura.importer.report;

import java.util.Locale;

/** The import steps in the order they run (SPEC §16.2), named as in {@code --only}. */
public enum Step {
    USERS("Benutzer"),
    TERMS("Kategorien und Schlagwörter"),
    MEDIA("Medien"),
    CONTENT("Inhalte"),
    COMMENTS("Kommentare"),
    MENUS("Menüs"),
    SETTINGS("Einstellungen"),
    REDIRECTS("Weiterleitungen");

    private final String title;

    Step(String title) {
        this.title = title;
    }

    /** German heading for the report. */
    public String title() {
        return title;
    }

    /** Name in {@code --only}. */
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Step of(String code) {
        for (Step step : values()) {
            if (step.code().equals(code)) {
                return step;
            }
        }
        throw new IllegalArgumentException("unknown step: " + code);
    }
}
