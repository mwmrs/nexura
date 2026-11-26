package de.mwmrs.nexura.core.term;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TermRankingTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-11-26T12:00:00Z");

    @Test
    void postsLoseHalfTheirWeightPerHalfLife() {
        assertEquals(1.0, TermRanking.weight(NOW, NOW, 30), 1e-9);
        assertEquals(0.5, TermRanking.weight(NOW.minusDays(30), NOW, 30), 1e-9);
        assertEquals(0.25, TermRanking.weight(NOW.minusDays(60), NOW, 30), 1e-9);
        assertEquals(1.0, TermRanking.weight(NOW.minusDays(600), NOW, 0), 1e-9);
    }

    @Test
    void frequentRecentTermsComeFirstAndOldOnesSink() {
        Term often = term(1, "Wahl");
        Term recent = term(2, "Herbst");
        Term old = term(3, "Archiv");
        List<Map.Entry<Term, OffsetDateTime>> posts = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            posts.add(Map.entry(often, NOW.minusDays(10)));
        }
        posts.add(Map.entry(recent, NOW));
        for (int i = 0; i < 6; i++) {
            posts.add(Map.entry(old, NOW.minusDays(120)));
        }

        List<TermRanking.Scored> scored = TermRanking.score(posts, NOW, 30);
        List<TermRanking.Ranked> byWeight = TermRanking.select(scored, 0, true);
        // Wahl 4 · 0.79 ≈ 3.2, Herbst 1, Archiv 6 · 0.0625 ≈ 0.4: six old posts count less than one new.
        assertEquals(List.of("Wahl", "Herbst", "Archiv"), byWeight.stream().map(r -> r.term().name).toList());
        assertEquals(List.of(4L, 1L, 6L), byWeight.stream().map(TermRanking.Ranked::count).toList());
        assertEquals(5, byWeight.getFirst().level());
        assertEquals(1, byWeight.getLast().level());

        // The heaviest two, alphabetically: Archiv drops out.
        assertEquals(List.of("Herbst", "Wahl"), TermRanking.select(scored, 2, false).stream()
                .map(r -> r.term().name).toList());
    }

    @Test
    void levelsUseALogarithmicScale() {
        assertEquals(1, TermRanking.level(1, 1, 16));
        assertEquals(2, TermRanking.level(2, 1, 16));
        assertEquals(3, TermRanking.level(4, 1, 16));
        assertEquals(5, TermRanking.level(16, 1, 16));
        assertEquals(3, TermRanking.level(7, 7, 7), "all equal: middle size");
    }

    private static Term term(long id, String name) {
        Term term = new Term();
        term.id = id;
        term.name = name;
        term.slug = name.toLowerCase();
        term.taxonomy = Taxonomy.TAG;
        return term;
    }
}
