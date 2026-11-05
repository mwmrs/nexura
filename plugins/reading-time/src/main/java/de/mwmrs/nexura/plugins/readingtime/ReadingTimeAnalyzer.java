package de.mwmrs.nexura.plugins.readingtime;

import de.mwmrs.nexura.plugin.ContentAnalyzer;
import de.mwmrs.nexura.plugin.ContentSnapshot;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;

/** Stores the word count of title and body; the minutes depend on a setting and are computed when rendering. */
@ApplicationScoped
public class ReadingTimeAnalyzer implements ContentAnalyzer {

    @Override
    public Map<String, Object> analyze(ContentSnapshot content) {
        return Map.of(ReadingTime.WORDS, ReadingTime.words(content.plainText()));
    }
}
