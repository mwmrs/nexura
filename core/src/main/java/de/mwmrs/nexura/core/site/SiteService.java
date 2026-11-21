package de.mwmrs.nexura.core.site;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentFilter;
import de.mwmrs.nexura.core.content.ContentLookup;
import de.mwmrs.nexura.core.content.ContentPage;
import de.mwmrs.nexura.core.content.ContentSearch;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.content.SearchHit;
import de.mwmrs.nexura.core.content.SearchPage;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.menu.MenuService;
import de.mwmrs.nexura.core.plugin.PluginContent;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.core.setting.SiteSettings;
import de.mwmrs.nexura.core.term.Taxonomy;
import de.mwmrs.nexura.core.term.Term;
import de.mwmrs.nexura.core.term.TermService;
import de.mwmrs.nexura.core.theme.TemplateResolver;
import de.mwmrs.nexura.core.theme.Theme;
import de.mwmrs.nexura.core.theme.ThemeRegistry;
import de.mwmrs.nexura.core.user.AppUser;
import de.mwmrs.nexura.core.user.UserService;
import de.mwmrs.nexura.core.view.AuthView;
import de.mwmrs.nexura.core.view.ContentView;
import de.mwmrs.nexura.core.view.PostsView;
import de.mwmrs.nexura.core.view.PaginationView;
import de.mwmrs.nexura.core.view.RequestView;
import de.mwmrs.nexura.core.view.SearchView;
import de.mwmrs.nexura.core.view.ThemeView;
import de.mwmrs.nexura.core.view.ViewMapper;
import de.mwmrs.nexura.core.widget.WidgetContext;
import de.mwmrs.nexura.plugin.ContentRef;
import de.mwmrs.nexura.plugin.PageContext;
import io.quarkus.qute.Engine;
import io.quarkus.qute.TemplateInstance;
import jakarta.enterprise.context.ApplicationScoped;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The public website (SPEC §8): resolves a request to content, picks the template from the
 * hierarchy of the active theme and renders it with the template data contract (SPEC §10.5).
 * All content is loaded for the given viewer; nothing here bypasses {@code AccessControl}.
 */
@ApplicationScoped
public class SiteService {

    private static final Pattern SEGMENT = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");

    /** Top-level template keys of the application; plugins must not declare them (SPEC §10.5, §12). */
    public static final Set<String> PAGE_KEYS = Set.of("site", "theme", "viewer", "request", "menus", "content",
            "posts", "term", "author", "previous", "next", "front", "auth", "search", "layout", "preview", "seo",
            "regions", "template", "block", "widget", "hit");

    private final ContentService contentService;
    private final ContentSearch contentSearch;
    private final TermService termService;
    private final UserService userService;
    private final MenuService menuService;
    private final SettingsService settingsService;
    private final ThemeRegistry themes;
    private final ViewMapper viewMapper;
    private final Engine engine;
    private final PluginContent plugins;

    SiteService(ContentService contentService, ContentSearch contentSearch, TermService termService, UserService userService,
            MenuService menuService, SettingsService settingsService, ThemeRegistry themes, ViewMapper viewMapper,
            Engine engine, PluginContent plugins) {
        this.plugins = plugins;
        this.contentService = contentService;
        this.contentSearch = contentSearch;
        this.termService = termService;
        this.userService = userService;
        this.menuService = menuService;
        this.settingsService = settingsService;
        this.themes = themes;
        this.viewMapper = viewMapper;
        this.engine = engine;
    }

    /** {@code /} and {@code /page/{n}}: posts, widgets or a static page per reading settings. */
    public SiteResult frontPage(Viewer viewer, int page, String path) {
        Request request = request(viewer, path);
        boolean members = viewer.isAuthenticated() && !request.site.frontPageMembers().equals("none");
        String mode = members ? request.site.frontPageMembers() : request.site.frontPagePublic();
        Map<String, Object> data = request.data();
        data.put("front", mode);
        List<String> chain = TemplateResolver.frontPage(members);

        if (mode.matches("[0-9]{1,18}")) {
            if (page == 1 && contentService.findById(viewer, Long.parseLong(mode)) instanceof ContentLookup.Found found
                    && found.content().type == ContentType.PAGE) {
                ContentView content = viewMapper.content(found.content(), request.site);
                data.put("content", content);
                data.put("seo", content.seo());
                return render(request, chain, 200, content.isPublic());
            }
            mode = "posts";
            data.put("front", mode);
        }
        data.put("seo", viewMapper.page(request.site.title(), request.site.tagline(), Permalinks.paged("/", page),
                false));
        if (mode.equals("widgets")) {
            return page == 1 ? render(request, chain, 200, true) : notFound(request);
        }
        return postList(request, chain, ContentFilter.NONE, page, "/");
    }

    /** Any other path: a post under the permalink pattern, or a page by its slug path. */
    public SiteResult resolve(Viewer viewer, List<String> segments, String path) {
        Request request = request(viewer, path);
        if (segments.isEmpty() || ReservedPaths.isReserved(segments.getFirst())
                || !segments.stream().allMatch(s -> SEGMENT.matcher(s).matches())) {
            return notFound(request);
        }
        boolean slugPattern = request.site.postPattern().equals(SiteSettings.PATTERN_SLUG);
        if (slugPattern) {
            // Posts and pages share the top level; pages win (SPEC §22.2, documented in docs/themes.md).
            ContentLookup page = contentService.findPage(viewer, segments);
            if (!(page instanceof ContentLookup.NotFound)) {
                return single(request, page);
            }
        }
        Optional<Permalinks.PostPath> postPath = Permalinks.parsePost(segments, request.site);
        if (postPath.isPresent()) {
            ContentLookup post = contentService.findPost(viewer, postPath.get().slug());
            if (post instanceof ContentLookup.Found found && postPath.get().year() != null) {
                ZonedDateTime at = found.content().publishedAt.atZoneSameInstant(request.site.timezone());
                if (at.getYear() != postPath.get().year() || at.getMonthValue() != postPath.get().month()) {
                    return new SiteResult.Redirect(301, Permalinks.post(found.content(), request.site));
                }
            }
            if (!(post instanceof ContentLookup.NotFound) || !slugPattern) {
                return single(request, post);
            }
        }
        return slugPattern ? notFound(request) : single(request, contentService.findPage(viewer, segments));
    }

    /** {@code /category/{slug}} and {@code /tag/{slug}}, paginated. */
    public SiteResult termArchive(Viewer viewer, Taxonomy taxonomy, String slug, int page, String path) {
        Request request = request(viewer, path);
        Optional<Term> term = termService.findBySlug(taxonomy, slug);
        if (term.isEmpty()) {
            return notFound(request);
        }
        request.data().put("term", ViewMapper.term(term.get(), 0));
        String base = Permalinks.term(term.get());
        String description = term.get().description;
        request.data().put("seo", viewMapper.page(term.get().name,
                description == null || description.isBlank() ? term.get().name : description,
                Permalinks.paged(base, page), false));
        List<String> chain = taxonomy == Taxonomy.CATEGORY
                ? TemplateResolver.category(slug) : TemplateResolver.tag(slug);
        return postList(request, chain, ContentFilter.term(term.get().id), page, base);
    }

    /** {@code /author/{slug}}, paginated. */
    public SiteResult authorArchive(Viewer viewer, String slug, int page, String path) {
        Request request = request(viewer, path);
        Optional<AppUser> author = userService.findBySlug(slug).filter(u -> u.active);
        if (author.isEmpty()) {
            return notFound(request);
        }
        request.data().put("author", viewMapper.author(author.get()));
        request.data().put("seo", viewMapper.page(author.get().displayName, "Beiträge von " + author.get().displayName,
                Permalinks.paged(Permalinks.author(author.get()), page), false));
        return postList(request, TemplateResolver.author(), ContentFilter.author(author.get().id), page,
                Permalinks.author(author.get()));
    }

    /**
     * {@code /search?q=}: live posts and pages the viewer may read, by relevance. Without a query
     * the page shows only the form. Themes without a {@code search} template fall back to
     * {@code index}, which gets the hits as {@code posts} as well.
     */
    public SiteResult search(Viewer viewer, String query, int page, String path) {
        Request request = request(viewer, path);
        String normalized = ContentSearch.normalize(query);
        SearchPage hits = contentSearch.search(viewer, normalized, page, request.site.postsPerPage());
        if (page > hits.pageCount()) {
            return notFound(request);
        }
        PaginationView pagination = ViewMapper.searchPagination(hits, normalized);
        request.data().put("seo", viewMapper.page("Suche", null, null, true));
        request.data().put("search", new SearchView(normalized, viewMapper.searchHits(hits.hits(), request.site),
                pagination));
        request.data().put("posts", new PostsView(viewMapper.summaries(
                hits.hits().stream().map(SearchHit::content).toList(), request.site), pagination));
        return render(request, TemplateResolver.search(), 200, true);
    }

    /**
     * The account templates {@code login}, {@code account} and {@code password-reset} (SPEC §8.2).
     * Themes without them get the defaults; the pages are never cached.
     */
    public SiteResult authPage(Viewer viewer, String path, String template, AuthView auth, int status) {
        if (!TemplateResolver.AUTH_TEMPLATES.contains(template)) {
            throw new IllegalArgumentException("not an account template: " + template);
        }
        Request request = request(viewer, path);
        request.data().put("auth", auth);
        return render(request, List.of(template), status, false);
    }

    public SiteResult notFound(Viewer viewer, String path) {
        return notFound(request(viewer, path));
    }

    /** The theme's error page (status 500), without details. */
    public SiteResult error(Viewer viewer, String path) {
        Request request = request(viewer, path);
        return render(request, TemplateResolver.error(), 500, false);
    }

    /**
     * A preview (SPEC §8.1): the given content in its single view, never cached and never
     * indexed. The caller has checked the viewer's right to it; {@code content} must be a detached
     * copy, the page is rendered as given.
     */
    public SiteResult preview(Viewer viewer, Content content, String path) {
        Request request = request(viewer, path);
        request.data().put("preview", true);
        return single(request, content, true);
    }

    private SiteResult single(Request request, ContentLookup lookup) {
        return switch (lookup) {
            case ContentLookup.Found found -> single(request, found.content(), false);
            case ContentLookup.LoginRequired ignored -> new SiteResult.Redirect(302,
                    "/login?next=" + URLEncoder.encode(request.path, StandardCharsets.UTF_8));
            case ContentLookup.NotFound ignored -> notFound(request);
        };
    }

    private SiteResult single(Request request, Content content, boolean preview) {
        ContentView view = viewMapper.content(content, request.site, preview);
        request.content = content;
        request.data().put("content", view);
        request.data().put("seo", view.seo());
        request.data().put("layout", view.layout() == null ? "" : view.layout());
        List<String> chain;
        if (content.type == ContentType.POST) {
            chain = TemplateResolver.single(content.slug, content.layout, request.theme.layoutsFor("post"));
            request.data().put("previous", contentService.adjacentPost(request.viewer, content, false)
                    .map(p -> viewMapper.summaries(List.of(p), request.site).getFirst()).orElse(null));
            request.data().put("next", contentService.adjacentPost(request.viewer, content, true)
                    .map(p -> viewMapper.summaries(List.of(p), request.site).getFirst()).orElse(null));
        } else {
            chain = TemplateResolver.page(content.slug, content.layout, request.theme.layoutsFor("page"));
        }
        if (!request.theme.layoutsFor(content.type == ContentType.POST ? "post" : "page")
                .contains(String.valueOf(content.layout))) {
            request.data().put("layout", "");
        }
        return render(request, chain, 200, view.isPublic() && !preview);
    }

    private SiteResult postList(Request request, List<String> chain, ContentFilter filter, int page, String base) {
        ContentPage posts = contentService.listPosts(request.viewer, filter, page, request.site.postsPerPage());
        if (page > posts.pageCount()) {
            return notFound(request);
        }
        request.data().put("posts", new PostsView(viewMapper.summaries(posts.items(), request.site),
                ViewMapper.pagination(posts, base)));
        return render(request, chain, 200, true);
    }

    private SiteResult notFound(Request request) {
        request.data().put("seo", viewMapper.page(request.site.title(), null, null, true));
        return render(request, TemplateResolver.notFound(), 404, true);
    }

    private SiteResult render(Request request, List<String> chain, int status, boolean publicContent) {
        String name = TemplateResolver.first(chain, request.theme::hasTemplate);
        request.data().put("template", name);
        Content content = request.content;
        PageContext page = new PageContext(request.path, name, ViewMapper.pluginViewer(request.viewer),
                content == null ? null : new ContentRef(content.id, content.type.code(), null));
        request.data().putAll(plugins.pageData(page, content == null ? null : content.meta));
        TemplateInstance instance = engine.getTemplate("templates/" + name).instance();
        request.data().forEach(instance::data);
        String html = instance.render();
        return new SiteResult.Html(status, html, publicContent && !request.viewer.isAuthenticated());
    }

    private Request request(Viewer viewer, String path) {
        Theme theme = themes.forRequest();
        SiteSettings site = settingsService.site();
        String assets = "/theme-assets/" + theme.name() + "/" + theme.version();
        Map<String, Object> data = new HashMap<>();
        data.put("site", ViewMapper.site(site));
        data.put("theme", new ThemeView(theme.name(), theme.version(), assets,
                theme.stylesheet() == null ? null : assets + "/" + theme.stylesheet(), theme.settings()));
        data.put("viewer", ViewMapper.viewer(viewer));
        data.put("request", new RequestView(path));
        Map<String, Object> menus = new LinkedHashMap<>();
        theme.menuLocations().keySet().forEach(location -> menus.put(location,
                viewMapper.menu(menuService.forLocation(location, viewer), site, path)));
        data.put("menus", menus);
        // Keys every template may test, so strict rendering never fails on a missing one.
        for (String key : List.of("content", "posts", "term", "author", "previous", "next", "front", "auth",
                "search")) {
            data.put(key, null);
        }
        data.put("layout", "");
        data.put("preview", false);
        // Errors, account pages and anything else without its own metadata: never indexed.
        data.put("seo", viewMapper.page(site.title(), null, null, true));
        Map<String, Object> widgetData = Map.copyOf(Map.of("site", data.get("site"), "theme", data.get("theme"),
                "viewer", data.get("viewer")));
        data.put("regions", new RegionsView(theme, new WidgetContext(viewer, site, path), engine, widgetData));
        return new Request(viewer, path, site, theme, data);
    }

    private static final class Request {

        final Viewer viewer;
        final String path;
        final SiteSettings site;
        final Theme theme;
        private final Map<String, Object> data;
        /** The post or page of a single view, for plugins' template data. */
        Content content;

        Request(Viewer viewer, String path, SiteSettings site, Theme theme, Map<String, Object> data) {
            this.viewer = viewer;
            this.path = path;
            this.site = site;
            this.theme = theme;
            this.data = data;
        }

        Map<String, Object> data() {
            return data;
        }
    }
}
