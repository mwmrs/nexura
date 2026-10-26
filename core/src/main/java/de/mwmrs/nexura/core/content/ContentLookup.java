package de.mwmrs.nexura.core.content;

/** Result of looking up a single item for a viewer (SPEC §6.3). */
public sealed interface ContentLookup {

    record Found(Content content) implements ContentLookup {
    }

    /** The item is {@code members} content and the viewer is not signed in. */
    record LoginRequired() implements ContentLookup {
    }

    /** Does not exist, is not live, or the viewer may not read it. Indistinguishable on purpose. */
    record NotFound() implements ContentLookup {
    }
}
