package de.mwmrs.nexura.plugins.readingtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import de.mwmrs.nexura.plugin.ContentRef;
import de.mwmrs.nexura.plugin.ContentSnapshot;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ReadingTimeTest {

    @Test
    void countsWords() {
        assertEquals(0, ReadingTime.words(null));
        assertEquals(0, ReadingTime.words(" \n "));
        assertEquals(5, ReadingTime.words("Hallo Welt – das ist's.\nE-Mail"));
        assertEquals(3, ReadingTime.words("Größe 42 Ähren"));
    }

    @Test
    void roundsMinutesUp() {
        assertNull(ReadingTime.minutes(0, 200));
        assertEquals(1, ReadingTime.minutes(1, 200));
        assertEquals(1, ReadingTime.minutes(200, 200));
        assertEquals(2, ReadingTime.minutes(201, 200));
        assertEquals(5, ReadingTime.minutes(1000, 200));
    }

    @Test
    void contributesMinutesFromStoredWordsAndSetting() {
        var contributor = new ReadingTimeContributor(id -> Map.of(ReadingTime.WORDS_PER_MINUTE, 100));
        var analyzer = new ReadingTimeAnalyzer();
        Map<String, Object> data = analyzer.analyze(new ContentSnapshot(1L, "post", "T", null, "eins zwei ".repeat(150)));
        assertEquals(Map.of("words", 300), data);
        assertEquals(Map.of("readingTime", 3), contributor.contribute(new ContentRef(1L, "post", data)));
        assertEquals(Map.of(), contributor.contribute(new ContentRef(1L, "post", Map.of())));
    }
}
