package de.mwmrs.nexura.core.media;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class ByteRangeTest {

    private static ByteRange parse(String header) {
        return ByteRange.parse(header, 1000, 400);
    }

    @Test
    void singleRanges() {
        assertEquals(new ByteRange.Part(0, 1), parse("bytes=0-1"));
        assertEquals(new ByteRange.Part(10, 10), parse(" BYTES=10-10 "));
        assertEquals(new ByteRange.Part(900, 999), parse("bytes=900-5000"));
        assertEquals(new ByteRange.Part(900, 999), parse("bytes=-100"));
        assertEquals(new ByteRange.Part(999, 999), parse("bytes=999-"));
        assertEquals("bytes 900-999/1000", new ByteRange.Part(900, 999).contentRange(1000));
    }

    @Test
    void longPartsAreCut() {
        assertEquals(new ByteRange.Part(0, 399), parse("bytes=0-"));
        assertEquals(new ByteRange.Part(100, 499), parse("bytes=100-999"));
        assertEquals(new ByteRange.Part(0, 399), parse("bytes=-5000"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bytes=1000-", "bytes=1000-1001", "bytes=-0", "bytes=999999999999999999-"})
    void unsatisfiable(String header) {
        assertEquals(new ByteRange.Unsatisfiable(), parse(header));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "bytes=", "bytes=-", "bytes=5-1", "bytes=0-1,5-6", "items=0-1", "bytes=a-b",
        "bytes=99999999999999999999-", "bytes=+1-2"})
    void anythingElseIsNoRange(String header) {
        assertEquals(new ByteRange.Whole(), parse(header));
    }
}
