package de.mwmrs.nexura.core.widget;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * The posts that widgets with {@code unique} have already shown on the page being rendered
 * (SPEC §10.6). One instance per request; widgets claim posts in the order the templates
 * evaluate their regions.
 */
public final class ShownPosts {

    private final Set<Long> ids = new HashSet<>();

    public Set<Long> ids() {
        return Set.copyOf(ids);
    }

    public void add(Collection<Long> shown) {
        ids.addAll(shown);
    }
}
