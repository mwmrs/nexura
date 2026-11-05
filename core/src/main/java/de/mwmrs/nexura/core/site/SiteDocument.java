package de.mwmrs.nexura.core.site;

/** A generated file of the website (feed, sitemap, robots.txt, security.txt) with its media type. */
public record SiteDocument(String mediaType, String body) {

    public static final String RSS = "application/rss+xml;charset=UTF-8";
    public static final String XML = "application/xml;charset=UTF-8";
    public static final String TEXT = "text/plain;charset=UTF-8";
}
