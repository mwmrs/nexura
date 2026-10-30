package de.mwmrs.nexura.core.editing;

/**
 * The content does not exist or the viewer may not see it; both are answered alike (404), so
 * that restricted content does not reveal its existence (SPEC §6.3).
 */
public class ContentNotFoundException extends RuntimeException {

    public ContentNotFoundException() {
        super("Content not found", null, false, false);
    }
}
