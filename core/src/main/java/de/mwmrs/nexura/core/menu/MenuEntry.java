package de.mwmrs.nexura.core.menu;

import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.term.Term;
import java.util.List;

/** A menu item whose target the viewer may see, with its visible children. */
public record MenuEntry(String label, Target target, boolean openInNewTab, List<MenuEntry> children) {

    public MenuEntry {
        children = List.copyOf(children);
    }

    public sealed interface Target {
    }

    public record ContentTarget(Content content) implements Target {
    }

    public record TermTarget(Term term) implements Target {
    }

    /** An allowed URL (see {@code UrlPolicy}). */
    public record UrlTarget(String url) implements Target {
    }
}
