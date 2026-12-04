package de.mwmrs.nexura.core.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StockFilenamesTest {

    @Test
    void agencyNamesMatchInAnyCase() {
        assertTrue(StockFilenames.matches("john-doe-AbC123-unsplash.jpg"));
        assertTrue(StockFilenames.matches("pexels-photo-1234567.jpeg"));
        assertTrue(StockFilenames.matches("Pixabay_Baum.JPG"));
        assertTrue(StockFilenames.matches("iStock-123456.jpg"));
    }

    @Test
    void cameraNamesDoNotMatch() {
        assertFalse(StockFilenames.matches("IMG_1234.jpg"));
        assertFalse(StockFilenames.matches("6f1c2a9e-1b2c-4d5e-8f90-1234567890ab.png"));
        assertFalse(StockFilenames.matches(null));
    }

    @Test
    void hqlNamesEveryMarker() {
        String hql = StockFilenames.hql("m");
        assertEquals(StockFilenames.MARKERS.size(), hql.split(" or ").length);
        assertTrue(hql.startsWith("(lower(m.originalFilename) like '%unsplash%'"));
    }
}
