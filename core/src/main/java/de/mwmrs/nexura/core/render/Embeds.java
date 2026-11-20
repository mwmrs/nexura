package de.mwmrs.nexura.core.render;

import io.quarkus.qute.TemplateData;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Allowlist of embed providers (SPEC §7.1). Only the video ID is taken from the URL; player and
 * link URLs are rebuilt from fixed prefixes, so nothing from the input reaches them unchecked.
 * The server never contacts the provider (no oEmbed, SPEC §2.1).
 */
public final class Embeds {

    /**
     * A recognized video or chart. {@code playerUrl} is loaded only after the visitor clicks.
     *
     * @param videoId the provider's ID of the video or chart (name kept for existing themes)
     * @param kind    {@code video} or {@code chart}
     */
    @TemplateData
    public record Embed(String provider, String providerName, String videoId, String playerUrl, String watchUrl,
            String kind) {

        public boolean chart() {
            return "chart".equals(kind);
        }

        /** The player for loading in the page itself, without autoplay (several may load at once). */
        public String frameUrl() {
            return playerUrl.replace("?autoplay=1", "").replace("&autoplay=1", "");
        }

        /** An anchor for the embed, so that the page opens where the visitor clicked. */
        public String anchor() {
            return "nx-embed-" + provider + "-" + videoId;
        }
    }

    private static final Set<String> SCHEMES = Set.of("http", "https");
    private static final Pattern YOUTUBE_ID = Pattern.compile("^[A-Za-z0-9_-]{11}$");
    private static final Pattern YOUTUBE_PATH = Pattern.compile("^/(?:embed|shorts|live)/([A-Za-z0-9_-]{11})/?$");
    private static final Pattern YOUTUBE_WATCH_QUERY = Pattern.compile("(?:^|&)v=([A-Za-z0-9_-]{11})(?:&|$)");
    private static final Pattern VIMEO_PATH = Pattern.compile("^/(?:video/)?([0-9]{1,12})/?$");
    private static final Pattern DATAWRAPPER_PATH = Pattern.compile("^/([A-Za-z0-9]{5})(?:/([0-9]{1,4}))?/?$");
    private static final Pattern DATAWRAPPER_SHARE = Pattern.compile("^/_/([A-Za-z0-9]{5})/?$");

    private Embeds() {
    }

    public static Optional<Embed> parse(String url) {
        if (url == null) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = new URI(url.strip());
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        if (uri.getHost() == null || uri.getScheme() == null
                || !SCHEMES.contains(uri.getScheme().toLowerCase(Locale.ROOT))) {
            return Optional.empty();
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        return switch (host) {
            case "youtube.com", "www.youtube.com", "m.youtube.com", "youtube-nocookie.com", "www.youtube-nocookie.com" -> {
                Matcher matcher = YOUTUBE_PATH.matcher(path);
                if (matcher.matches()) {
                    yield youtube(matcher.group(1));
                }
                if (path.equals("/watch") && uri.getRawQuery() != null) {
                    Matcher query = YOUTUBE_WATCH_QUERY.matcher(uri.getRawQuery());
                    yield query.find() ? youtube(query.group(1)) : Optional.empty();
                }
                yield Optional.empty();
            }
            case "youtu.be" -> path.length() > 1 && YOUTUBE_ID.matcher(path.substring(1)).matches()
                    ? youtube(path.substring(1)) : Optional.empty();
            case "vimeo.com", "www.vimeo.com", "player.vimeo.com" -> {
                Matcher matcher = VIMEO_PATH.matcher(path);
                yield matcher.matches() ? vimeo(matcher.group(1)) : Optional.empty();
            }
            case "datawrapper.dwcdn.net" -> {
                Matcher matcher = DATAWRAPPER_PATH.matcher(path);
                yield matcher.matches() ? datawrapper(matcher.group(1), matcher.group(2)) : Optional.empty();
            }
            case "www.datawrapper.de", "datawrapper.de" -> {
                Matcher matcher = DATAWRAPPER_SHARE.matcher(path);
                yield matcher.matches() ? datawrapper(matcher.group(1), null) : Optional.empty();
            }
            default -> Optional.empty();
        };
    }

    private static Optional<Embed> youtube(String id) {
        return Optional.of(new Embed("youtube", "YouTube", id,
                "https://www.youtube-nocookie.com/embed/" + id + "?autoplay=1",
                "https://www.youtube.com/watch?v=" + id, "video"));
    }

    private static Optional<Embed> vimeo(String id) {
        return Optional.of(new Embed("vimeo", "Vimeo", id,
                "https://player.vimeo.com/video/" + id + "?dnt=1&autoplay=1",
                "https://vimeo.com/" + id, "video"));
    }

    /** A Datawrapper chart; without a version the latest published one is shown. */
    private static Optional<Embed> datawrapper(String id, String version) {
        String url = "https://datawrapper.dwcdn.net/" + id + "/" + (version == null ? "" : version + "/");
        return Optional.of(new Embed("datawrapper", "Datawrapper", id, url, url, "chart"));
    }
}
