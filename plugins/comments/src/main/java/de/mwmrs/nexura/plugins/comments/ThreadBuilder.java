package de.mwmrs.nexura.plugins.comments;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Turns comments in display order into a tree. A comment whose parent is not among them (not
 * approved, or someone else's pending comment) is left out together with its replies.
 */
final class ThreadBuilder {

    static <R, V> List<V> build(List<R> rows, Function<R, Long> id, Function<R, Long> parent,
            BiFunction<R, List<V>, V> node) {
        Map<Long, List<R>> children = new LinkedHashMap<>();
        for (R row : rows) {
            children.computeIfAbsent(parent.apply(row), key -> new ArrayList<>()).add(row);
        }
        return level(children, null, id, node);
    }

    private static <R, V> List<V> level(Map<Long, List<R>> children, Long parent, Function<R, Long> id,
            BiFunction<R, List<V>, V> node) {
        List<V> result = new ArrayList<>();
        for (R row : children.getOrDefault(parent, List.of())) {
            result.add(node.apply(row, level(children, id.apply(row), id, node)));
        }
        return List.copyOf(result);
    }

    private ThreadBuilder() {
    }
}
