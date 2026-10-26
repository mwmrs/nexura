package de.mwmrs.nexura.core.render;

import io.quarkus.qute.RawString;
import java.util.regex.Pattern;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;

/**
 * Allowlist sanitizer for HTML from outside the editor: the admin-only {@code html} block and
 * imported legacy HTML (SPEC §2.2, §7.3). No scripts, styles, event handlers, iframes, forms or
 * {@code style}/{@code class} attributes; links only to http, https, mailto or relative targets.
 *
 * <p>Together with {@link BlockRenderer} this is the only producer of unescaped output.
 */
public final class HtmlSanitizer {

    private static final Pattern NUMBER = Pattern.compile("^[0-9]{1,4}$");

    private static final PolicyFactory POLICY = new HtmlPolicyBuilder()
            .allowElements("p", "br", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "li", "dl", "dt", "dd",
                    "blockquote", "pre", "code", "strong", "b", "em", "i", "u", "s", "del", "ins", "sub", "sup",
                    "mark", "small", "abbr", "cite", "q", "hr", "figure", "figcaption", "table", "caption",
                    "thead", "tbody", "tfoot", "tr", "th", "td", "a", "img", "span", "div")
            // The page title is the only h1.
            .allowElements((name, attributes) -> "h2", "h1")
            .allowUrlProtocols("http", "https", "mailto")
            .allowAttributes("href").onElements("a")
            .allowAttributes("target").matching(Pattern.compile("^_blank$")).onElements("a")
            .requireRelsOnLinks("noopener", "noreferrer")
            .allowAttributes("src", "alt").onElements("img")
            .allowAttributes("width", "height").matching(NUMBER).onElements("img")
            .allowAttributes("colspan", "rowspan").matching(NUMBER).onElements("td", "th")
            .allowAttributes("start").matching(NUMBER).onElements("ol")
            .allowAttributes("title").globally()
            .toFactory();

    private HtmlSanitizer() {
    }

    public static RawString sanitize(String html) {
        return new RawString(html == null ? "" : POLICY.sanitize(html));
    }
}
