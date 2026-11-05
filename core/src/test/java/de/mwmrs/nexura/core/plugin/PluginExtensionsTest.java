package de.mwmrs.nexura.core.plugin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.plugin.PluginExtensions.ObserverInfo;
import de.mwmrs.nexura.plugin.ForPlugin;
import de.mwmrs.nexura.plugins.sample.SampleObserver;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.enterprise.inject.Any;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The startup checks of plugin extensions (SPEC §12). */
class PluginExtensionsTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final PluginDescriptor SAMPLE = plugin("sample", "[\"sampleValue\"]", "[\"sampleBanner\"]");
    private static final PluginDescriptor OTHER = plugin("other", "[\"sampleValue\"]", "[\"seo\"]");

    @Test
    void observersMustBeQualifiedOwnedAndAfterCommit() {
        ObserverInfo good = new ObserverInfo(SampleObserver.class, Set.of(ForPlugin.Literal.of("sample")),
                TransactionPhase.AFTER_SUCCESS);
        assertEquals(List.of(), PluginExtensions.observerProblems(SAMPLE, "ContentSaved", List.of(good)));

        ObserverInfo unqualified = new ObserverInfo(SampleObserver.class, Set.of(Any.Literal.INSTANCE),
                TransactionPhase.AFTER_SUCCESS);
        ObserverInfo foreign = new ObserverInfo(String.class, Set.of(ForPlugin.Literal.of("sample")),
                TransactionPhase.AFTER_SUCCESS);
        ObserverInfo early = new ObserverInfo(SampleObserver.class, Set.of(ForPlugin.Literal.of("sample")),
                TransactionPhase.IN_PROGRESS);
        List<String> problems = PluginExtensions.observerProblems(SAMPLE, "ContentSaved",
                List.of(unqualified, foreign, early));
        assertEquals(3, problems.size(), problems.toString());
        assertTrue(problems.get(0).contains("must observe with @ForPlugin(\"sample\")"));
        assertTrue(problems.get(1).contains("is not part of plugin sample"));
        assertTrue(problems.get(2).contains("AFTER_SUCCESS"));

        assertEquals(List.of("java.lang.String observes ContentSaved without @ForPlugin"),
                PluginExtensions.unqualifiedProblems("ContentSaved", List.of(new ObserverInfo(String.class,
                        Set.of(), TransactionPhase.IN_PROGRESS))));
    }

    @Test
    void keysMustNotHideBuiltInsOrCollide() {
        assertEquals(List.of(), PluginExtensions.keyProblems(List.of(SAMPLE), Set.of("title"), Set.of("seo")));
        List<String> problems = PluginExtensions.keyProblems(List.of(SAMPLE, OTHER), Set.of("title"), Set.of("seo"));
        assertEquals(List.of("other: content key sampleValue is also declared by sample",
                "other: template key seo is a built-in key"), problems);
        assertEquals(List.of("sample: content key sampleValue is a built-in field"),
                PluginExtensions.keyProblems(List.of(SAMPLE), Set.of("sampleValue"), Set.of()));
    }

    @Test
    void widgetIdsStartWithThePluginId() {
        assertEquals(List.of(), PluginExtensions.widgetProblems(List.of(Map.entry("sample", "sample"),
                Map.entry("sample", "sample-list"))));
        assertEquals(2, PluginExtensions.widgetProblems(List.of(Map.entry("sample", "recent-posts"),
                Map.entry("sample", "samplelist"))).size());
    }

    @Test
    void aBlockPartialIsReplacedByOnePluginAtMost() {
        assertEquals(List.of(), PluginExtensions.blockProblems(List.of(SAMPLE, OTHER),
                resource -> resource.equals("nexura/plugins/sample/blocks/paragraph.html")));
        assertEquals(List.of("block partial paragraph is replaced by more than one plugin: [sample, other]"),
                PluginExtensions.blockProblems(List.of(SAMPLE, OTHER),
                        resource -> resource.endsWith("/blocks/paragraph.html")));
    }

    private static PluginDescriptor plugin(String id, String contentKeys, String templateKeys) {
        try {
            return PluginDescriptor.parse(JSON.readTree("{\"id\": \"" + id + "\", \"name\": \"n\", \"version\": \"1\","
                    + " \"contentKeys\": " + contentKeys + ", \"templateKeys\": " + templateKeys + "}"), "test");
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
