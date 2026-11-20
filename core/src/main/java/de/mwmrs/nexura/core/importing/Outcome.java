package de.mwmrs.nexura.core.importing;

/** What an import did with one record. */
public enum Outcome {
    /** Newly created in Nexura. */
    CREATED,
    /** Imported before and updated from the source. */
    UPDATED,
    /** Imported before; nothing changed in the source. */
    UNCHANGED,
    /** Existed in Nexura before the import; mapped, but not changed. */
    LINKED,
    /** Imported before, but changed in Nexura since (e.g. the user logged in); left as it is. */
    KEPT,
    /** Not imported; the notes say why. */
    SKIPPED
}
