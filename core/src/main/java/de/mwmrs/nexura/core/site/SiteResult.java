package de.mwmrs.nexura.core.site;

/** Outcome of a public site request. */
public sealed interface SiteResult {

    /**
     * A rendered page.
     *
     * @param shareable true if the page shows only public content to an anonymous visitor and may
     *                  therefore be stored by shared caches (SPEC §6.3, §8.3)
     */
    record Html(int status, String body, boolean shareable) implements SiteResult {
    }

    record Redirect(int status, String location) implements SiteResult {
    }
}
