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
import de.mwmrs.nexura.core.media.MediaImages;
import de.mwmrs.nexura.core.menu.MenuEntry;
import de.mwmrs.nexura.core.render.BlockRenderer;
import de.mwmrs.nexura.core.setting.SiteSettings;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import de.mwmrs.nexura.core.term.TermService;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserService;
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

    ViewMapper(Permalinks permalinks, UserService userService, TermService termService, BlockRenderer blockRenderer,
            AccessControl accessControl, MediaImages mediaImages) {
        this.permalinks = permalinks;
        this.userService = userService;
        this.termService = termService;
        this.blockRenderer = blockRenderer;
        this.accessControl = accessControl;
        this.mediaImages = mediaImages;
    }

    public static SiteView site(SiteSettings site) {
        return new SiteView(site.title(), site.tagline(), site.locale().toLanguageTag(), "/");
    }

    public static ViewerView viewer(Viewer viewer) {
        return viewer.isAuthenticated()
                ? new ViewerView(true, viewer.displayName(), viewer.role().name().toLowerCase(Locale.ROOT))
                : ViewerView.ANONYMOUS;
    }

    /** Summaries of readable posts, with authors and categories loaded in batches. */
    public List<PostSummaryView> summaries(List<Content> posts, SiteSettings site) {
        Map<Long, AppUser> authors = userService.findByIds(posts.stream().map(c -> c.authorId).distinct().toList());
        Map<Long, List<Term>> terms = termService.termsOf(posts.stream().map(c -> c.id).toList());
        return posts.stream().map(post -> new PostSummaryView(
                        post.title,
                        permalinks.of(post, site),
                        excerpt(post),
                        iso(post.publishedAt),
                        label(post.publishedAt, site),
                        author(authors.get(post.authorId)),
                        terms(terms.getOrDefault(post.id, List.of()), Taxonomy.CATEGORY)))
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
        String canonical = seo == null ? null : UrlPolicy.check(seo.path("canonical").asText(null)).orElse(null);
        return new ContentView(
                content.type.name().toLowerCase(Locale.ROOT),
                content.title,
                content.slug,
                url,
                excerpt(content),
                blockRenderer.renderBody(content.body, content.bodyLegacyHtml),
                content.featuredMediaId == null ? null
                        : mediaImages.byId(List.of(content.featuredMediaId)).get(content.featuredMediaId),
                userService.findById(content.authorId).map(ViewMapper::author).orElse(null),
                iso(content.publishedAt),
                label(content.publishedAt, site),
                terms(terms, Taxonomy.CATEGORY),
                terms(terms, Taxonomy.TAG),
                content.layout,
                new SeoView(
                        text(seo, "title", content.title),
                        text(seo, "description", excerpt(content)),
                        canonical == null ? url : canonical,
                        preview || !isPublic || (seo != null && seo.path("noindex").asBoolean(false))),
                isPublic);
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
        return new TermView(term.taxonomy.name().toLowerCase(Locale.ROOT), term.name, term.slug, Permalinks.term(term), term.description, count);
    }

    public static AuthorView author(AppUser user) {
        return user == null ? null : new AuthorView(user.displayName, Permalinks.author(user));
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
