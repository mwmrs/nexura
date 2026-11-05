package de.mwmrs.nexura.core.site;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentFilter;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.link.SiteUrls;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.setting.SiteSettings;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import de.mwmrs.nexura.core.term.TermCount;
import de.mwmrs.nexura.core.term.TermService;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserService;
import de.mwmrs.nexura.core.view.ViewMapper;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;

/**
 * The generated files of the website (SPEC §8.1): RSS feeds, sitemap, robots.txt and
 * security.txt. Feeds and sitemap are always built for {@link Viewer#ANONYMOUS}, whoever asks,
 * so they contain only public live content (SPEC §6.2); the access condition is part of every
 * query. Output depends only on the data, so equal content gives an equal ETag.
 */
@ApplicationScoped
public class SiteDocuments {

    /** Most URLs a single sitemap may contain (sitemaps.org). */
    static final int SITEMAP_LIMIT = 50_000;

    /** Paths crawlers have no business with: system paths, account pages and the search. */
    static final List<String> DISALLOWED = List.of("/admin", "/api", "/search", "/preview", "/account", "/login",
            "/logout", "/password-reset", "/invite");

    private static final Logger LOG = Logger.getLogger(SiteDocuments.class);
    private static final DateTimeFormatter RFC_1123 = DateTimeFormatter.RFC_1123_DATE_TIME;
    private static final DateTimeFormatter W3C = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private final ContentService contentService;
    private final TermService termService;
    private final UserService userService;
    private final SettingsService settingsService;
    private final Permalinks permalinks;
    private final SiteUrls urls;
    private final NexuraConfig config;
    private final Clock clock;

    SiteDocuments(ContentService contentService, TermService termService, UserService userService,
            SettingsService settingsService, Permalinks permalinks, SiteUrls urls, NexuraConfig config, Clock clock) {
        this.contentService = contentService;
        this.termService = termService;
        this.userService = userService;
        this.settingsService = settingsService;
        this.permalinks = permalinks;
        this.urls = urls;
        this.config = config;
        this.clock = clock;
    }

    /** {@code /feed}: the newest public posts. */
    public SiteDocument feed() {
        SiteSettings site = settingsService.site();
        return rss(site, site.title(), "/", Permalinks.FEED, ContentFilter.NONE);
    }

    /** {@code /category/{slug}/feed}; empty for an unknown category, an empty channel for one without posts. */
    public Optional<SiteDocument> categoryFeed(String slug) {
        SiteSettings site = settingsService.site();
        return termService.findBySlug(Taxonomy.CATEGORY, slug).map(category -> rss(site,
                category.name + " – " + site.title(), Permalinks.term(category), Permalinks.feed(category),
                ContentFilter.term(category.id)));
    }

    /**
     * {@code /sitemap.xml}: the front page, public live posts and pages that may be indexed
     * (no {@code seo.noindex}, no canonical elsewhere, not the page shown at {@code /}) and the
     * archives with at least one public post.
     */
    public SiteDocument sitemap() {
        SiteSettings site = settingsService.site();
        List<Content> contents = contentService.liveContent(Viewer.ANONYMOUS, SITEMAP_LIMIT);
        XmlWriter xml = new XmlWriter().start("urlset").namespace("", "http://www.sitemaps.org/schemas/sitemap/0.9");
        OffsetDateTime newest = contents.stream().filter(c -> c.type == ContentType.POST)
                .map(c -> c.updatedAt).filter(Objects::nonNull).max(Comparator.naturalOrder()).orElse(null);
        List<Entry> entries = new ArrayList<>();
        entries.add(new Entry("/", newest));
        for (Content content : contents) {
            String path = permalinks.of(content, site);
            if (indexable(content, path, site)) {
                entries.add(new Entry(path, content.updatedAt));
            }
        }
        List<String> archives = new ArrayList<>();
        for (Taxonomy taxonomy : Taxonomy.values()) {
            termService.withReadableCounts(Viewer.ANONYMOUS, taxonomy).stream()
                    .filter(t -> t.count() > 0).map(TermCount::term).map(Permalinks::term).forEach(archives::add);
        }
        userService.findByIds(contentService.authorsWithPosts(Viewer.ANONYMOUS)).values().stream()
                .filter(u -> u.active).sorted(Comparator.comparing((AppUser u) -> u.slug))
                .map(Permalinks::author).forEach(archives::add);
        archives.forEach(archive -> entries.add(new Entry(archive, null)));
        if (entries.size() > SITEMAP_LIMIT) {
            LOG.warnf("Sitemap truncated: %d of %d URLs", SITEMAP_LIMIT, entries.size());
        }
        entries.stream().limit(SITEMAP_LIMIT).forEach(entry -> url(xml, entry.path(), entry.lastModified()));
        return new SiteDocument(SiteDocument.XML, xml.end().finish());
    }

    /** {@code /robots.txt}: system and account paths are off limits; points to the sitemap. */
    public SiteDocument robots() {
        StringBuilder out = new StringBuilder("User-agent: *\n");
        DISALLOWED.forEach(path -> out.append("Disallow: ").append(path).append('\n'));
        out.append('\n').append("Sitemap: ").append(urls.absolute("/sitemap.xml")).append('\n');
        return new SiteDocument(SiteDocument.TEXT, out.toString());
    }

    /** {@code /.well-known/security.txt}; empty without a configured contact. */
    public Optional<SiteDocument> securityTxt() {
        return SecurityTxt.render(config.securityTxt(), urls.absolute(SecurityTxt.PATH), clock)
                .map(body -> new SiteDocument(SiteDocument.TEXT, body));
    }

    private SiteDocument rss(SiteSettings site, String title, String link, String self, ContentFilter filter) {
        List<Content> posts = contentService.listPosts(Viewer.ANONYMOUS, filter, 1, site.postsPerPage()).items();
        Map<Long, AppUser> authors = userService.findByIds(posts.stream().map(c -> c.authorId).distinct().toList());
        Map<Long, List<Term>> terms = termService.termsOf(posts.stream().map(c -> c.id).toList());
        XmlWriter xml = new XmlWriter().start("rss").attribute("version", "2.0")
                .namespace("atom", "http://www.w3.org/2005/Atom")
                .namespace("dc", "http://purl.org/dc/elements/1.1/")
                .start("channel")
                .element("title", title)
                .element("link", urls.absolute(link))
                .element("description", site.tagline().isBlank() ? site.title() : site.tagline())
                .element("language", site.locale().toLanguageTag())
                .empty("atom:link", "href", urls.absolute(self), "rel", "self", "type", "application/rss+xml");
        posts.stream().map(this::lastChange).max(Comparator.naturalOrder())
                .ifPresent(at -> xml.element("lastBuildDate", rfc1123(at)));
        for (Content post : posts) {
            String url = urls.absolute(permalinks.of(post, site));
            xml.start("item")
                    .element("title", post.title)
                    .element("link", url)
                    .start("guid").attribute("isPermaLink", "true").text(url).end()
                    .element("description", ViewMapper.description(post));
            AppUser author = authors.get(post.authorId);
            if (author != null) {
                xml.element("dc:creator", author.displayName);
            }
            for (Term term : terms.getOrDefault(post.id, List.of())) {
                if (term.taxonomy == Taxonomy.CATEGORY) {
                    xml.element("category", term.name);
                }
            }
            xml.element("pubDate", rfc1123(post.publishedAt)).end();
        }
        return new SiteDocument(SiteDocument.RSS, xml.end().end().finish());
    }

    private record Entry(String path, OffsetDateTime lastModified) {
    }

    private boolean indexable(Content content, String path, SiteSettings site) {
        if (content.seo != null && content.seo.path("noindex").asBoolean(false)) {
            return false;
        }
        if (ViewMapper.isFrontPage(content, site)) {
            return false;
        }
        String canonical = ViewMapper.explicitCanonical(content);
        return canonical == null || urls.absolute(canonical).equals(urls.absolute(path));
    }

    private void url(XmlWriter xml, String path, OffsetDateTime lastModified) {
        xml.start("url").element("loc", urls.absolute(path));
        if (lastModified != null) {
            xml.element("lastmod", W3C.format(lastModified.withOffsetSameInstant(ZoneOffset.UTC)
                    .truncatedTo(ChronoUnit.SECONDS)));
        }
        xml.end();
    }

    private OffsetDateTime lastChange(Content post) {
        return post.updatedAt != null && post.updatedAt.isAfter(post.publishedAt) ? post.updatedAt : post.publishedAt;
    }

    private static String rfc1123(OffsetDateTime at) {
        return RFC_1123.format(at.withOffsetSameInstant(ZoneOffset.UTC));
    }
}
