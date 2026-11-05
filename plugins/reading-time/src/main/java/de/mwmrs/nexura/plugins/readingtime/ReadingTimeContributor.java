package de.mwmrs.nexura.plugins.readingtime;

import de.mwmrs.nexura.plugin.ContentDataContributor;
import de.mwmrs.nexura.plugin.ContentRef;
import de.mwmrs.nexura.plugin.PluginSettings;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;

/** {@code content.readingTime}: minutes, or nothing for content without text or not analyzed yet. */
@ApplicationScoped
public class ReadingTimeContributor implements ContentDataContributor {

    private final PluginSettings settings;

    ReadingTimeContributor(PluginSettings settings) {
        this.settings = settings;
    }

    @Override
    public Map<String, Object> contribute(ContentRef content) {
        if (!(content.data().get(ReadingTime.WORDS) instanceof Number words)) {
            return Map.of();
        }
        int perMinute = ((Number) settings.of(ReadingTime.ID).get(ReadingTime.WORDS_PER_MINUTE)).intValue();
        Integer minutes = ReadingTime.minutes(words.intValue(), perMinute);
        return minutes == null ? Map.of() : Map.of("readingTime", minutes);
    }
}
