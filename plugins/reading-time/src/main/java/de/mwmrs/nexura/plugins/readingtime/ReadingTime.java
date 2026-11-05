package de.mwmrs.nexura.plugins.readingtime;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Counting words and turning them into minutes. */
final class ReadingTime {

    static final String ID = "reading-time";
    static final String WORDS = "words";
    static final String WORDS_PER_MINUTE = "wordsPerMinute";

    /** Letters or digits, joined by apostrophes or hyphens ("don't", "E-Mail"). */
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+(?:['’-][\\p{L}\\p{N}]+)*");

    private ReadingTime() {
    }

    static int words(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        Matcher matcher = WORD.matcher(text);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    /** Whole minutes, rounded up, at least one; null for no words. */
    static Integer minutes(int words, int wordsPerMinute) {
        if (words <= 0) {
            return null;
        }
        return Math.max(1, (words + wordsPerMinute - 1) / wordsPerMinute);
    }
}
