package de.mwmrs.nexura.core.term;

/** A term with the number of live posts the viewer may read. */
public record TermCount(Term term, long count) {
}
