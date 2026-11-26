package de.mwmrs.nexura.core.view;

import com.fasterxml.jackson.databind.JsonNode;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.AccessControl;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentPage;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.SearchHit;
import de.mwmrs.nexura.core.content.SearchPage;
import de.mwmrs.nexura.core.content.Visibility;
import de.mwmrs.nexura.core.html.UrlPolicy;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.link.SiteUrls;
import de.mwmrs.nexura.core.media.ImageView;
import de.mwmrs.nexura.core.media.MediaImages;
import de.mwmrs.nexura.core.media.ShareImage;
import de.mwmrs.nexura.core.menu.MenuEntry;
import de.mwmrs.nexura.core.plugin.PluginContent;
import de.mwmrs.nexura.core.render.BlockRenderer;
import de.mwmrs.nexura.core.setting.SiteSettings;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import de.mwmrs.nexura.core.term.TermService;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserService;
import de.mwmrs.nexura.plugin.PluginViewer;
import jakarta.enterprise.context.ApplicationScoped;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Maps entities to the template data contract (SPEC §10.5). Templates never see entities. */
@ApplicationScoped
public class ViewMapper {

    static final int EXCERPT_LENGTH = 200;

    private final Permalinks permalinks;
    private final UserService userService;
    private final TermService termService;
    private final BlockRenderer blockRenderer;
    private final AccessControl accessControl;
    private final MediaImages mediaImages;
    private final SiteUrls urls;
    private final PluginContent plugins;

    ViewMapper(Permalinks permalinks, UserService userService, TermService termService, BlockRenderer blockRenderer,
            AccessControl accessControl, MediaImages mediaImages, SiteUrls urls, PluginContent plugins) {
        this.plugins = plugins;
        this.permalinks = permalinks;
        this.userService = userService;
        this.termService = termService;
        this.blockRenderer = blockRenderer;
        this.accessControl = accessControl;
        this.mediaImages = mediaImages;
        this.urls = urls;
    }

    public static SiteView site(SiteSettings site) {
        Locale locale = site.locale();
        String ogLocale = locale.getCountry().isEmpty() ? locale.getLanguage()
                : locale.getLanguage() + "_" + locale.getCountry();
        return new SiteView(site.title(), site.tagline(), locale.toLanguageTag(), "/", ogLocale, Permalinks.FEED);
    }

    public static ViewerView viewer(Viewer viewer) {
        return viewer.isAuthenticated()
                ? new ViewerView(true, viewer.displayName(), viewer.role().name().toLowerCase(Locale.ROOT))
                : ViewerView.ANONYMOUS;
    }

    /** The viewer as plugins see it: signed in or not, and the role. */
    public static PluginViewer pluginViewer(Viewer viewer) {
        return viewer.isAuthenticated()
                ? new PluginViewer(true, viewer.role().name().toLowerCase(Locale.ROOT))
                : PluginViewer.GUEST;
    }

    /**
     * Summaries of readable posts, with authors, categories and featured images loaded in batches. The images need
     * no check of their own: media delivery serves a featured image to everyone who may read its post.
     */
    public List<PostSummaryView> summaries(List<Content> posts, SiteSettings site) {
        Map<Long, AppUser> authors = userService.findByIds(posts.stream().map(c -> c.authorId).distinct().toList());
        Map<Long, ImageView> photos = mediaImages.publicById(authors.values().stream().map(u -> u.photoMediaId)
                .filter(Objects::nonNull).distinct().toList());
        Map<Long, List<Term>> terms = termService.termsOf(posts.stream().map(c -> c.id).toList());
        Map<Long, ImageView> images = mediaImages.byId(posts.stream().map(c -> c.featuredMediaId)
                .filter(Objects::nonNull).distinct().toList());
        return posts.stream().map(post -> new PostSummaryView(
                        post.title,
                        permalinks.of(post, site),
                        excerpt(post),
                        iso(post.publishedAt),
                        label(post.publishedAt, site),
                        author(authors.get(post.authorId), photos),
                        terms(terms.getOrDefault(post.id, List.of()), Taxonomy.CATEGORY),
                        post.featuredMediaId == null ? null : images.get(post.featuredMediaId),
                        FormatView.of(post.format)))
                .toList();
    }

    public ContentView content(Content content, SiteSettings site) {
        return content(content, site, false);
    }

    /** {@code preview}: the content of a preview, which is never indexed. */
    public ContentView content(Content content, SiteSettings site, boolean preview) {
        List<Term> terms = termService.termsOf(List.of(content.id)).getOrDefault(content.id, List.of());
        boolean isPublic = accessControl.effectiveVisibility(content.id).orElse(null) == Visibility.PUBLIC;
        String url = permalinks.of(content, site);
        JsonNode seo = content.seo;
        String canonical = explicitCanonical(content);
        if (canonical == null) {
            // The page shown at / is canonical there, not under its own path (and only / is in the sitemap).
            canonical = isFrontPage(content, site) ? "/" : url;
        }
        boolean post = content.type == ContentType.POST;
        ShareImage image = content.featuredMediaId == null || !isPublic || preview ? null
                : mediaImages.shareable(content.featuredMediaId).map(i -> i.withUrl(urls.absolute(i.url())))
                        .orElse(null);
        return new ContentView(
                content.type.name().toLowerCase(Locale.ROOT),
                content.title,
                content.slug,
                url,
                excerpt(content),
                blockRenderer.renderBody(plugins.filter(content.id, content.type.code(), content.meta, content.body),
                        content.bodyLegacyHtml),
                content.featuredMediaId == null ? null
                        : mediaImages.byId(List.of(content.featuredMediaId)).get(content.featuredMediaId),
                userService.findById(content.authorId).map(this::author).orElse(null),
                iso(content.publishedAt),
                label(content.publishedAt, site),
                terms(terms, Taxonomy.CATEGORY),
                terms(terms, Taxonomy.TAG),
                content.layout,
                FormatView.of(content.format),
                new SeoView(
                        text(seo, "title", content.title),
                        description(content),
                        urls.absolute(canonical),
                        preview || !isPublic || (seo != null && seo.path("noindex").asBoolean(false)),
                        post ? "article" : "website",
                        image,
                        post ? iso(content.publishedAt) : null,
                        post ? iso(content.updatedAt) : null),
                isPublic,
                plugins.contentData(content.id, content.type.code(), content.meta));
    }

    /** SEO data of a page that is not a single post or page; {@code path} null: no canonical. */
    public SeoView page(String title, String description, String path, boolean noindex) {
        return SeoView.page(title, description, path == null ? null : urls.absolute(path), noindex);
    }

    /** The meta description: {@code seo.description}, else the excerpt (also used by feeds). */
    public static String description(Content content) {
        return text(content.seo, "description", excerpt(content));
    }

    /** {@code seo.canonical} if set and allowed by the URL policy, else null. */
    public static String explicitCanonical(Content content) {
        JsonNode seo = content.seo;
        return seo == null ? null : UrlPolicy.check(seo.path("canonical").asText(null)).orElse(null);
    }

    /** Whether the content is the static page shown to anonymous visitors at {@code /}. */
    public static boolean isFrontPage(Content content, SiteSettings site) {
        return content.type == ContentType.PAGE && content.id != null
                && site.frontPagePublic().equals(String.valueOf(content.id));
    }

    public static PaginationView pagination(ContentPage page, String base) {
        return new PaginationView(page.page(), page.pageCount(), page.total(),
                page.page() > 1 ? Permalinks.paged(base, page.page() - 1) : null,
                page.page() < page.pageCount() ? Permalinks.paged(base, page.page() + 1) : null);
    }

    /** Search hits with their URLs; dates only for posts. */
    public List<SearchHitView> searchHits(List<SearchHit> hits, SiteSettings site) {
        return hits.stream().map(hit -> {
            Content content = hit.content();
            boolean post = content.type == ContentType.POST;
            return new SearchHitView(content.title, permalinks.of(content, site),
                    content.type.name().toLowerCase(Locale.ROOT),
                    post ? iso(content.publishedAt) : null,
                    post ? label(content.publishedAt, site) : null,
                    hit.snippet().stream().map(f -> new SnippetPartView(f.text(), f.match())).toList());
        }).toList();
    }

    /** Pagination of search results: {@code /search?q=…&page=n}. */
    public static PaginationView searchPagination(SearchPage page, String query) {
        String base = "/search?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
        return new PaginationView(page.page(), page.pageCount(), page.total(),
                page.page() > 1 ? base + (page.page() == 2 ? "" : "&page=" + (page.page() - 1)) : null,
                page.page() < page.pageCount() ? base + "&page=" + (page.page() + 1) : null);
    }

    public static TermView term(Term term, long count) {
        return term(term, count, 0);
    }

    /** With the size level of a tag cloud (1–5, 0 outside a cloud). */
    public static TermView term(Term term, long count, int level) {
        return new TermView(term.taxonomy.name().toLowerCase(Locale.ROOT), term.name, term.slug, Permalinks.term(term),
                term.description, count, term.taxonomy == Taxonomy.CATEGORY ? Permalinks.feed(term) : null, level);
    }

    /** The author with a public author photo, if there is one. */
    public AuthorView author(AppUser user) {
        return author(user, user == null || user.photoMediaId == null ? Map.of()
                : mediaImages.publicById(List.of(user.photoMediaId)));
    }

    private static AuthorView author(AppUser user, Map<Long, ImageView> photos) {
        return user == null ? null : new AuthorView(user.displayName, Permalinks.author(user),
                user.photoMediaId == null ? null : photos.get(user.photoMediaId));
    }

    public List<MenuItemView> menu(List<MenuEntry> entries, SiteSettings site, String currentPath) {
        List<MenuItemView> items = new ArrayList<>();
        for (MenuEntry entry : entries) {
            String url = switch (entry.target()) {
                case MenuEntry.ContentTarget target -> permalinks.of(target.content(), site);
                case MenuEntry.TermTarget target -> Permalinks.term(target.term());
                case MenuEntry.UrlTarget target -> target.url();
            };
            items.add(new MenuItemView(entry.label(), url, entry.openInNewTab(), UrlPolicy.isExternal(url),
                    url.equals(currentPath), menu(entry.children(), site, currentPath)));
        }
        return items;
    }

    private static List<TermView> terms(List<Term> terms, Taxonomy taxonomy) {
        return terms.stream().filter(t -> t.taxonomy == taxonomy).map(t -> term(t, 0)).collect(Collectors.toList());
    }

    private static String iso(OffsetDateTime at) {
        return at == null ? null : at.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private static String label(OffsetDateTime at, SiteSettings site) {
        return at == null ? null : at.atZoneSameInstant(site.timezone())
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(site.locale()));
    }

    private static String text(JsonNode node, String field, String fallback) {
        String value = node == null ? null : node.path(field).asText(null);
        return value == null || value.isBlank() ? fallback : value;
    }

    /** The stored excerpt, or the beginning of the body text. */
    static String excerpt(Content content) {
        if (content.excerpt != null && !content.excerpt.isBlank()) {
            return content.excerpt;
        }
        StringBuilder text = new StringBuilder();
        collectText(content.body, text);
        String plain = text.toString().strip().replaceAll("\\s+", " ");
        if (plain.length() <= EXCERPT_LENGTH) {
            return plain;
        }
        int cut = plain.lastIndexOf(' ', EXCERPT_LENGTH);
        return plain.substring(0, cut > 0 ? cut : EXCERPT_LENGTH) + " …";
    }

    private static void collectText(JsonNode node, StringBuilder out) {
        if (node == null || out.length() > EXCERPT_LENGTH * 2) {
            return;
        }
        String type = node.path("type").asText();
        if (type.equals("html") || type.equals("codeBlock")) {
            return;
        }
        if (type.equals("text")) {
            out.append(node.path("text").asText());
            return;
        }
        for (JsonNode child : node.path("content")) {
            collectText(child, out);
        }
        if (type.equals("paragraph") || type.equals("heading")) {
            out.append(' ');
        }
    }
}
