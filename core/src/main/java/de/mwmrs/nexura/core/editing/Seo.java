package de.mwmrs.nexura.core.editing;

/** SEO fields of a content item (SPEC §5.2, §8.3); all optional. */
public record Seo(String title, String description, String canonical, Boolean noindex) {

    public static final Seo EMPTY = new Seo(null, null, null, null);
}
