package de.mwmrs.nexura.core.content;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/** Locale mapping, query normalization and snippet fragments of the search (SPEC §8.1). */
class SearchTextTest {

    @Test
    void configIsTheEnglishLanguageName() {
        assertEquals("german", SearchIndex.configFor(Locale.GERMANY));
        assertEquals("english", SearchIndex.configFor(Locale.forLanguageTag("en-GB")));
        assertEquals("french", SearchIndex.configFor(Locale.FRENCH));
        assertEquals("norwegian", SearchIndex.configFor(Locale.forLanguageTag("nb-NO")));
        assertEquals("simple", SearchIndex.configFor(Locale.ROOT));
    }

    @Test
    void queriesAreTrimmedCollapsedAndCut() {
        assertEquals("", ContentSearch.normalize(null));
        assertEquals("", ContentSearch.normalize("   "));
        assertEquals("a b", ContentSearch.normalize("  a \t\n b "));
        assertEquals(ContentSearch.MAX_QUERY_LENGTH, ContentSearch.normalize("x".repeat(500)).length());
    }

    @Test
    void headlinesSplitIntoPlainAndMatchedFragments() {
        assertEquals(List.of(new SearchHit.Fragment("Ein ", false), new SearchHit.Fragment("Haus", true),
                        new SearchHit.Fragment(" und ", false), new SearchHit.Fragment("Häuser", true)),
                ContentSearch.fragments("Ein \uE000Haus\uE001 und \uE000Häuser\uE001", false));
        // Adjacent matches merge; whitespace collapses; an unclosed marker runs to the end.
        assertEquals(List.of(new SearchHit.Fragment("a ", false), new SearchHit.Fragment("bc", true),
                        new SearchHit.Fragment(" ", false), new SearchHit.Fragment("d e", true)),
                ContentSearch.fragments("a \uE000b\uE001\uE000c\uE001\n\uE000d  e", false));
        assertEquals(List.of(), ContentSearch.fragments(null, false));
        assertEquals(List.of(), ContentSearch.fragments("  ", false));
    }

    @Test
    void legacyEntitiesAreDecodedOnlyForLegacyHtml() {
        assertEquals(List.of(new SearchHit.Fragment("Tom & Jerry <3", false)),
                ContentSearch.fragments("Tom &amp; Jerry &lt;3", true));
        assertEquals(List.of(new SearchHit.Fragment("Tom &amp; Jerry", false)),
                ContentSearch.fragments("Tom &amp; Jerry", false));
    }
}
