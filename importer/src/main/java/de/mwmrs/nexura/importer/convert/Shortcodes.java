package de.mwmrs.nexura.importer.convert;

import de.mwmrs.nexura.core.render.Embeds;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.nodes.Entities;

/**
 * Classic content (SPEC §16.3): WordPress' automatic paragraphs and the shortcodes
 * {@code [caption]}, {@code [gallery ids]}, {@code [embed]}, {@code [audio]}/{@code [video]} and
 * video URLs (or those of audio and video files) on their own line. The result is HTML with the custom elements {@code nx-gallery}
 * and {@code nx-embed}, which {@link DocumentBuilder} understands. Other shortcodes stay as text
 * and are reported.
 */
final class Shortcodes {

    private static final Pattern CAPTION = Pattern.compile("\\[caption([^\\]]*)](.*?)\\[/caption]",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern GALLERY = Pattern.compile("\\[gallery([^\\]]*)]", Pattern.CASE_INSENSITIVE);
    private static final Pattern EMBED = Pattern.compile("\\[embed[^\\]]*](.*?)\\[/embed]",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern AUDIO_VIDEO = Pattern.compile("\\[(audio|video)([^\\]]*)](?:.*?\\[/\\1])?",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR = Pattern.compile("([a-z0-9_-]+)\\s*=\\s*[\"']([^\"']*)[\"']",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern URL_LINE = Pattern.compile("(?m)^\\s*(https?://[^\\s<>\"]+)\\s*$");
    private static final Pattern OTHER = Pattern.compile("\\[(/?)([a-zA-Z_][a-zA-Z0-9_-]*)(?:\\s[^\\]]*)?]");
    private static final Set<String> BLOCK_TAGS = Set.of("table", "thead", "tfoot", "caption", "col", "colgroup",
            "tbody", "tr", "td", "th", "div", "dl", "dd", "dt", "ul", "ol", "li", "pre", "form", "map", "area",
            "blockquote", "address", "math", "style", "p", "h1", "h2", "h3", "h4", "h5", "h6", "hr", "fieldset",
            "legend", "section", "article", "aside", "hgroup", "header", "footer", "nav", "figure", "figcaption",
            "details", "menu", "summary", "nx-gallery", "nx-embed", "audio", "video");

    private Shortcodes() {
    }

    static String expand(String html, Remarks remarks) {
        if (html == null || html.isBlank()) {
            return "";
        }
        String out = CAPTION.matcher(html).replaceAll(m -> {
            String inner = m.group(2);
            int end = Math.max(inner.lastIndexOf("</a>") + 3, inner.lastIndexOf('>'));
            String media = end >= 0 ? inner.substring(0, end + 1) : inner;
            String text = end >= 0 ? inner.substring(end + 1).strip() : "";
            String caption = text.isEmpty() ? attr(m.group(1), "caption") : text;
            return Matcher.quoteReplacement("<figure>" + media + (caption == null || caption.isEmpty() ? ""
                    : "<figcaption>" + caption + "</figcaption>") + "</figure>");
        });
        out = GALLERY.matcher(out).replaceAll(m -> Matcher.quoteReplacement("<nx-gallery data-ids=\""
                + escape(attr(m.group(1), "ids")) + "\" data-columns=\"" + escape(attr(m.group(1), "columns"))
                + "\"></nx-gallery>"));
        out = EMBED.matcher(out).replaceAll(m -> Matcher.quoteReplacement(
                "<nx-embed data-url=\"" + escape(m.group(1).strip()) + "\"></nx-embed>"));
        out = AUDIO_VIDEO.matcher(out).replaceAll(m -> {
            String attrs = m.group(2);
            String src = attr(attrs, "src");
            for (String key : new String[] {"mp3", "m4a", "ogg", "wav", "mp4", "m4v", "webm", "ogv", "mov"}) {
                if (src == null) {
                    src = attr(attrs, key);
                }
            }
            return Matcher.quoteReplacement("<" + m.group(1).toLowerCase() + " src=\"" + escape(src) + "\"></"
                    + m.group(1).toLowerCase() + ">");
        });
        out = URL_LINE.matcher(out).replaceAll(m -> Embeds.parse(m.group(1)).isPresent()
                || MediaFiles.isAudioOrVideo(m.group(1))
                ? Matcher.quoteReplacement("<nx-embed data-url=\"" + escape(m.group(1)) + "\"></nx-embed>")
                : Matcher.quoteReplacement(m.group()));
        Matcher other = OTHER.matcher(out);
        while (other.find()) {
            if (other.group(1).isEmpty()) {
                remarks.add(Remarks.SHORTCODES, "[" + other.group(2) + "]");
            }
        }
        return autop(out);
    }

    /**
     * WordPress' {@code wpautop}, simplified: if the HTML has no paragraphs of its own, blank lines
     * separate paragraphs and single line breaks become {@code <br>}; block elements stay as they are.
     */
    static String autop(String html) {
        if (html.toLowerCase().contains("<p") || !html.contains("\n")) {
            return html;
        }
        StringBuilder out = new StringBuilder();
        for (String chunk : html.replace("\r\n", "\n").split("\\n\\s*\\n")) {
            String text = chunk.strip();
            if (text.isEmpty()) {
                continue;
            }
            if (startsWithBlock(text)) {
                out.append(text).append('\n');
            } else {
                out.append("<p>").append(text.replace("\n", "<br>\n")).append("</p>\n");
            }
        }
        return out.toString();
    }

    private static boolean startsWithBlock(String text) {
        Matcher m = Pattern.compile("^<([a-z0-9-]+)", Pattern.CASE_INSENSITIVE).matcher(text);
        return m.find() && BLOCK_TAGS.contains(m.group(1).toLowerCase());
    }

    private static String attr(String attrs, String name) {
        Matcher m = ATTR.matcher(attrs == null ? "" : attrs);
        while (m.find()) {
            if (m.group(1).equalsIgnoreCase(name)) {
                return m.group(2);
            }
        }
        return null;
    }

    private static String escape(String value) {
        return value == null ? "" : Entities.escape(value);
    }
}
