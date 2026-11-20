package de.mwmrs.nexura.importer.steps;

import de.mwmrs.nexura.core.setting.SiteSettings;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * WordPress {@code permalink_structure} to Nexura's post patterns (SPEC §8.1, §16.2 step 7), and
 * the old addresses WordPress built from it (step 8), as {@code WP_Rewrite} does: posts follow the
 * structure; pages are {@code /<parents>/<slug>}, behind {@code /index.php} for "PATHINFO"
 * structures; category and tag archives are the structure's static front, the base
 * ({@code category_base}, {@code tag_base}) and the slug, categories with their parents. Slugs are
 * used as stored (percent-encoded).
 */
final class WpPermalinks {

    private static final Map<String, String> PATTERNS = Map.of(
            "/%year%/%monthnum%/%postname%", SiteSettings.PATTERN_DATE,
            "/%postname%", SiteSettings.PATTERN_SLUG,
            "/blog/%postname%", SiteSettings.PATTERN_BLOG);
    private static final Pattern TAG = Pattern.compile("%([a-z_]+)%");
    private static final Pattern WP_DATE = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2}) (\\d{2}):(\\d{2}):(\\d{2})");
    private static final String INDEX = "/index.php";

    private WpPermalinks() {
    }

    /** The matching Nexura pattern; empty for plain links ({@code ?p=123}) and all other structures. */
    static Optional<String> pattern(String structure) {
        if (structure == null) {
            return Optional.empty();
        }
        String s = structure.strip();
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return Optional.ofNullable(PATTERNS.get(s));
    }

    /**
     * What a post's old address is made of.
     *
     * @param date     {@code post_date} (site time zone) as text
     * @param category slugs of the post's category, its ancestors first; empty if it has none
     */
    record Post(long id, String name, String date, List<String> category, String author) {
    }

    /** The old path of a post; empty if the structure has a tag this post has no value for. */
    static Optional<String> post(String structure, Post post) {
        Matcher date = WP_DATE.matcher(post.date() == null ? "" : post.date());
        boolean hasDate = date.find();
        StringBuilder path = new StringBuilder();
        Matcher tag = TAG.matcher(structure.strip());
        while (tag.find()) {
            String value = switch (tag.group(1)) {
                case "year" -> hasDate ? date.group(1) : null;
                case "monthnum" -> hasDate ? date.group(2) : null;
                case "day" -> hasDate ? date.group(3) : null;
                case "hour" -> hasDate ? date.group(4) : null;
                case "minute" -> hasDate ? date.group(5) : null;
                case "second" -> hasDate ? date.group(6) : null;
                case "postname" -> blank(post.name()) ? null : post.name();
                case "post_id" -> Long.toString(post.id());
                case "category" -> post.category().isEmpty() ? null : String.join("/", post.category());
                case "author" -> blank(post.author()) ? null : post.author();
                default -> null;
            };
            if (value == null) {
                return Optional.empty();
            }
            tag.appendReplacement(path, Matcher.quoteReplacement(value));
        }
        tag.appendTail(path);
        return Optional.of(path.toString());
    }

    /** The old path of a page from its slug and those of its ancestors (ancestors first). */
    static String page(String structure, List<String> slugs) {
        return (structure.strip().startsWith(INDEX + "/") ? INDEX : "") + "/" + String.join("/", slugs);
    }

    /**
     * The old path of a category or tag archive.
     *
     * @param base  {@code category_base} or {@code tag_base}; blank for the default
     * @param slugs the term's slug, for categories after those of its ancestors
     */
    static String term(String structure, String base, String defaultBase, List<String> slugs) {
        String b = base == null ? "" : base.strip().replaceAll("^/+|/+$", "");
        return front(structure) + (b.isEmpty() ? defaultBase : b) + "/" + String.join("/", slugs);
    }

    /** The static part before the first tag, e.g. {@code /index.php/} or {@code /blog/}; at least {@code /}. */
    static String front(String structure) {
        String s = structure.strip();
        int tag = s.indexOf('%');
        String front = tag < 0 ? s : s.substring(0, tag);
        front = front.substring(0, front.lastIndexOf('/') + 1);
        return front.startsWith("/") ? front : "/" + front;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
