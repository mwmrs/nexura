package de.mwmrs.nexura.core.link;

import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.setting.SiteSettings;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import de.mwmrs.nexura.core.user.AppUser;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

/**
 * URLs of the public site (SPEC §8.1). Posts follow {@code permalink.post_pattern}; pages use
 * their slug path; archives live under {@code /category}, {@code /tag} and {@code /author}.
 */
@ApplicationScoped
public class Permalinks {

    /** A post address parsed from a path. Year and month are only set for the date pattern. */
    public record PostPath(String slug, Integer year, Integer month) {
    }

    private final ContentService contentService;

    Permalinks(ContentService contentService) {
        this.contentService = contentService;
    }

    public String of(Content content, SiteSettings site) {
        return content.type == ContentType.POST ? post(content, site) : "/" + String.join("/", contentService.pagePath(content));
    }

    public static String post(Content post, SiteSettings site) {
        return switch (site.postPattern()) {
            case SiteSettings.PATTERN_SLUG -> "/" + post.slug;
            case SiteSettings.PATTERN_BLOG -> "/blog/" + post.slug;
            default -> {
                ZonedDateTime at = post.publishedAt.atZoneSameInstant(site.timezone());
                yield "/%04d/%02d/%s".formatted(at.getYear(), at.getMonthValue(), post.slug);
            }
        };
    }

    public static String term(Term term) {
        return (term.taxonomy == Taxonomy.CATEGORY ? "/category/" : "/tag/") + term.slug;
    }

    /** RSS feed of all public posts. */
    public static final String FEED = "/feed";

    /** RSS feed of a category; tags have none. */
    public static String feed(Term category) {
        return term(category) + FEED;
    }

    public static String author(AppUser author) {
        return "/author/" + author.slug;
    }

    /** {@code base} for page 1, otherwise {@code base/page/n} ({@code /page/n} for the front page). */
    public static String paged(String base, int page) {
        if (page <= 1) {
            return base;
        }
        return (base.equals("/") ? "" : base) + "/page/" + page;
    }

    /** Recognizes a post address under the configured pattern; empty if the path is something else. */
    public static Optional<PostPath> parsePost(List<String> segments, SiteSettings site) {
        return switch (site.postPattern()) {
            case SiteSettings.PATTERN_SLUG -> segments.size() == 1
                    ? Optional.of(new PostPath(segments.getFirst(), null, null)) : Optional.empty();
            case SiteSettings.PATTERN_BLOG -> segments.size() == 2 && segments.getFirst().equals("blog")
                    ? Optional.of(new PostPath(segments.get(1), null, null)) : Optional.empty();
            default -> segments.size() == 3 && segments.get(0).matches("[0-9]{4}") && segments.get(1).matches("[0-9]{2}")
                    ? Optional.of(new PostPath(segments.get(2), Integer.valueOf(segments.get(0)),
                            Integer.valueOf(segments.get(1))))
                    : Optional.empty();
        };
    }
}
