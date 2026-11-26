package de.mwmrs.nexura.core.term;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Picks and sizes the terms of a tag cloud (SPEC §10.6). Every readable post counts with
 * {@code 0.5^(age / half-life)}: frequent terms get a high weight, terms whose posts are old sink
 * and, outside the time window, drop out. Without a half-life every post counts 1.
 */
public final class TermRanking {

    /** Size levels of a cloud, as CSS classes {@code …-level-1} to {@code …-level-5}. */
    public static final int LEVELS = 5;

    /** A term with the number of its posts in the window and their summed weight. */
    public record Scored(Term term, long count, double weight) {
    }

    /** A selected term with its size level (1 = smallest, {@link #LEVELS} = largest). */
    public record Ranked(Term term, long count, int level) {
    }

    private TermRanking() {
    }

    /** Sums the weights per term; {@code posts} holds one (term, published at) pair per post and term. */
    public static List<Scored> score(Collection<Map.Entry<Term, OffsetDateTime>> posts, OffsetDateTime now,
            int halfLifeDays) {
        Map<Long, Term> terms = new LinkedHashMap<>();
        Map<Long, long[]> counts = new LinkedHashMap<>();
        Map<Long, double[]> weights = new LinkedHashMap<>();
        for (Map.Entry<Term, OffsetDateTime> post : posts) {
            Long id = post.getKey().id;
            terms.putIfAbsent(id, post.getKey());
            counts.computeIfAbsent(id, k -> new long[1])[0]++;
            weights.computeIfAbsent(id, k -> new double[1])[0] += weight(post.getValue(), now, halfLifeDays);
        }
        return terms.keySet().stream()
                .map(id -> new Scored(terms.get(id), counts.get(id)[0], weights.get(id)[0]))
                .toList();
    }

    static double weight(OffsetDateTime publishedAt, OffsetDateTime now, int halfLifeDays) {
        if (halfLifeDays <= 0) {
            return 1;
        }
        double ageDays = Math.max(0, Duration.between(publishedAt, now).toSeconds()) / 86_400.0;
        return Math.pow(0.5, ageDays / halfLifeDays);
    }

    /**
     * The heaviest {@code limit} terms (0 = all), in order of weight or of name, each with a size
     * level on a logarithmic scale between the lightest and the heaviest selected term.
     */
    public static List<Ranked> select(List<Scored> scored, int limit, boolean byWeight) {
        Comparator<Scored> byName = Comparator.comparing(s -> s.term().name.toLowerCase(Locale.ROOT));
        List<Scored> chosen = new ArrayList<>(scored);
        chosen.sort(Comparator.comparingDouble(Scored::weight).reversed().thenComparing(byName));
        if (limit > 0 && chosen.size() > limit) {
            chosen = new ArrayList<>(chosen.subList(0, limit));
        }
        if (!byWeight) {
            chosen.sort(byName);
        }
        double min = chosen.stream().mapToDouble(Scored::weight).min().orElse(1);
        double max = chosen.stream().mapToDouble(Scored::weight).max().orElse(1);
        return chosen.stream().map(s -> new Ranked(s.term(), s.count(), level(s.weight(), min, max))).toList();
    }

    static int level(double weight, double min, double max) {
        if (max <= min || weight <= 0 || min <= 0) {
            return (LEVELS + 1) / 2;
        }
        double share = (Math.log(weight) - Math.log(min)) / (Math.log(max) - Math.log(min));
        return 1 + (int) Math.round(share * (LEVELS - 1));
    }
}
