package de.mwmrs.nexura.core.editing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SlugsTest {

    @Test
    void transliteratesGermanAndDropsMarks() {
        assertEquals("ueber-uns-mehr", Slugs.fromTitle("Über uns & mehr"));
        assertEquals("strasse-groesse", Slugs.fromTitle("Straße – Größe"));
        assertEquals("cafe-creme", Slugs.fromTitle("Café Crème"));
    }

    @Test
    void collapsesSeparatorsAndTrimsHyphens() {
        assertEquals("a-b-c", Slugs.fromTitle("  --A__b  !!c-- "));
        assertEquals("", Slugs.fromTitle("!!! ???"));
        assertEquals("2026-rueckblick", Slugs.fromTitle("2026: Rückblick"));
    }

    @Test
    void derivedSlugsAreValidAndShortEnough() {
        String slug = Slugs.fromTitle("wort ".repeat(100));
        assertTrue(slug.length() <= Slugs.MAX_LENGTH);
        assertTrue(Slugs.isValid(slug));
    }

    @Test
    void validatesTheContentModelPattern() {
        assertTrue(Slugs.isValid("hallo-welt-2"));
        assertFalse(Slugs.isValid("Hallo"));
        assertFalse(Slugs.isValid("-hallo"));
        assertFalse(Slugs.isValid("hallo--welt"));
        assertFalse(Slugs.isValid(""));
        assertFalse(Slugs.isValid(null));
        assertFalse(Slugs.isValid("a".repeat(Slugs.MAX_LENGTH + 1)));
    }
}
