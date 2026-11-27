package de.mwmrs.nexura.core.view;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Map;

/**
 * Names the network a menu address points to, so that themes can show its icon (partial
 * {@code partials/social-links}). Only the address is looked at; nothing is fetched.
 */
public final class SocialNetwork {

    /** Fallback for addresses that belong to no known network. */
    public static final String LINK = "link";

    private static final Map<String, String> HOSTS = Map.ofEntries(
            Map.entry("instagram.com", "instagram"),
            Map.entry("facebook.com", "facebook"),
            Map.entry("fb.com", "facebook"),
            Map.entry("youtube.com", "youtube"),
            Map.entry("youtu.be", "youtube"),
            Map.entry("bsky.app", "bluesky"),
            Map.entry("x.com", "x"),
            Map.entry("twitter.com", "x"),
            Map.entry("tiktok.com", "tiktok"),
            Map.entry("linkedin.com", "linkedin"),
            Map.entry("threads.net", "threads"),
            Map.entry("threads.com", "threads"),
            Map.entry("substack.com", "substack"));

    private SocialNetwork() {
    }

    /**
     * One of {@code instagram}, {@code facebook}, {@code youtube}, {@code mastodon},
     * {@code bluesky}, {@code x}, {@code tiktok}, {@code linkedin}, {@code whatsapp},
     * {@code threads}, {@code substack}, {@code rss} or {@link #LINK}.
     */
    public static String of(String url) {
        if (url == null || url.isBlank()) {
            return LINK;
        }
        URI uri;
        try {
            uri = new URI(url.strip());
        } catch (URISyntaxException e) {
            return LINK;
        }
        String path = uri.getPath() == null ? "" : uri.getPath();
        String host = uri.getHost();
        if (host == null) {
            // A path of this site: only its feeds have an icon.
            return uri.getScheme() == null && isFeed(path) ? "rss" : LINK;
        }
        host = host.toLowerCase(Locale.ROOT);
        for (String domain = host; domain.contains("."); domain = domain.substring(domain.indexOf('.') + 1)) {
            String network = HOSTS.get(domain);
            if (network != null) {
                return network;
            }
            if (domain.equals("whatsapp.com")) {
                return path.startsWith("/channel/") ? "whatsapp" : LINK;
            }
        }
        // Mastodon runs on many servers; profiles look like /@name.
        if (host.contains("mastodon") || path.matches("/@[^/]+/?")) {
            return "mastodon";
        }
        return LINK;
    }

    private static boolean isFeed(String path) {
        return path.equals("/feed") || path.endsWith("/feed") || path.endsWith("/feed/");
    }
}
