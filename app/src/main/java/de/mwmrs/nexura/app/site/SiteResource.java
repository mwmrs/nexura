package de.mwmrs.nexura.app.site;

import de.mwmrs.nexura.core.editing.ContentPreviews;
import de.mwmrs.nexura.core.site.SiteDocuments;
import de.mwmrs.nexura.core.site.SiteResult;
import de.mwmrs.nexura.core.site.SiteService;
import de.mwmrs.nexura.core.term.Taxonomy;
import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Request;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.jboss.logging.Logger;

/**
 * Routes of the public website (SPEC §8.1). Readable by everyone; what a viewer may see is
 * decided by {@code AccessControl} inside {@link SiteService}. No logic here beyond routing.
 */
@Path("/")
@PermitAll
@Produces(MediaType.TEXT_HTML)
public class SiteResource {

    private static final Logger LOG = Logger.getLogger(SiteResource.class);
    private static final String PAGE = "{page: [1-9][0-9]{0,5}}";

    private final SiteService site;
    private final ContentPreviews previews;
    private final ViewerResolver viewers;
    private final SiteResponses responses;
    private final SiteDocuments documents;

    @Context
    UriInfo uri;

    @Context
    Request request;

    SiteResource(SiteService site, ContentPreviews previews, ViewerResolver viewers, SiteResponses responses,
            SiteDocuments documents) {
        this.site = site;
        this.documents = documents;
        this.previews = previews;
        this.viewers = viewers;
        this.responses = responses;
    }

    @GET
    public Response frontPage() {
        return respond(() -> site.frontPage(viewers.viewer(), 1, path()));
    }

    @GET
    @Path("page/" + PAGE)
    public Response frontPage(@PathParam("page") int page) {
        return page == 1 ? permanent("/") : respond(() -> site.frontPage(viewers.viewer(), page, path()));
    }

    @GET
    @Path("category/{slug}")
    public Response category(@PathParam("slug") String slug) {
        return respond(() -> site.termArchive(viewers.viewer(), Taxonomy.CATEGORY, slug, 1, path()));
    }

    @GET
    @Path("category/{slug}/page/" + PAGE)
    public Response category(@PathParam("slug") String slug, @PathParam("page") int page) {
        return page == 1 ? permanent("/category/" + slug)
                : respond(() -> site.termArchive(viewers.viewer(), Taxonomy.CATEGORY, slug, page, path()));
    }

    @GET
    @Path("tag/{slug}")
    public Response tag(@PathParam("slug") String slug) {
        return respond(() -> site.termArchive(viewers.viewer(), Taxonomy.TAG, slug, 1, path()));
    }

    @GET
    @Path("tag/{slug}/page/" + PAGE)
    public Response tag(@PathParam("slug") String slug, @PathParam("page") int page) {
        return page == 1 ? permanent("/tag/" + slug)
                : respond(() -> site.termArchive(viewers.viewer(), Taxonomy.TAG, slug, page, path()));
    }

    @GET
    @Path("author/{slug}")
    public Response author(@PathParam("slug") String slug) {
        return respond(() -> site.authorArchive(viewers.viewer(), slug, 1, path()));
    }

    @GET
    @Path("author/{slug}/page/" + PAGE)
    public Response author(@PathParam("slug") String slug, @PathParam("page") int page) {
        return page == 1 ? permanent("/author/" + slug)
                : respond(() -> site.authorArchive(viewers.viewer(), slug, page, path()));
    }

    /**
     * Full-text search; {@code page} counts from 1, anything else is the 404 page. Never indexed,
     * whatever the theme's template says.
     */
    @GET
    @Path("search")
    public Response search(@QueryParam("q") String query, @QueryParam("page") String page) {
        Response response;
        if (page != null && !page.matches("[1-9][0-9]{0,5}")) {
            response = respond(() -> site.notFound(viewers.viewer(), path()));
        } else {
            int number = page == null ? 1 : Integer.parseInt(page);
            response = respond(() -> site.search(viewers.viewer(), query, number, path()));
        }
        return Response.fromResponse(response).header("X-Robots-Tag", "noindex").build();
    }

    /**
     * Preview of the content behind a token, only in the session of the user it was issued to.
     * The token is in the address, so no answer (not even the 404 for guests) may be cached, and
     * the page sends no referrer and must not be indexed.
     */
    @GET
    @Path("preview/{token}")
    public Response preview(@PathParam("token") String token) {
        return Response.fromResponse(respond(() -> previews.render(viewers.viewer(), token, path())))
                .header(HttpHeaders.CACHE_CONTROL, null)
                .header(HttpHeaders.CACHE_CONTROL, SiteResponses.NO_STORE)
                .header("Referrer-Policy", "no-referrer")
                .header("X-Robots-Tag", "noindex, nofollow")
                .build();
    }

    /**
     * RSS feed of the newest public posts; the same for every viewer and never indexed. The
     * generated files answer any {@code Accept} header, their type is fixed.
     */
    @GET
    @Path("feed")
    @Produces(MediaType.WILDCARD)
    public Response feed() {
        return noindex(responses.document(Optional.of(documents.feed()), viewers.viewer().isAuthenticated(), request));
    }

    @GET
    @Path("category/{slug}/feed")
    @Produces(MediaType.WILDCARD)
    public Response categoryFeed(@PathParam("slug") String slug) {
        return noindex(responses.document(documents.categoryFeed(slug), viewers.viewer().isAuthenticated(), request));
    }

    @GET
    @Path("sitemap.xml")
    @Produces(MediaType.WILDCARD)
    public Response sitemap() {
        return responses.document(Optional.of(documents.sitemap()), viewers.viewer().isAuthenticated(), request);
    }

    @GET
    @Path("robots.txt")
    @Produces(MediaType.WILDCARD)
    public Response robots() {
        return responses.document(Optional.of(documents.robots()), viewers.viewer().isAuthenticated(), request);
    }

    @GET
    @Path(".well-known/security.txt")
    @Produces(MediaType.WILDCARD)
    public Response securityTxt() {
        return responses.document(documents.securityTxt(), viewers.viewer().isAuthenticated(), request);
    }

    /** Posts under the permalink pattern and hierarchical pages (trailing slashes: {@link RedirectFilter}). */
    @GET
    @Path("{path: .+}")
    public Response content(@PathParam("path") String path) {
        List<String> segments = Arrays.asList(path.split("/"));
        return respond(() -> site.resolve(viewers.viewer(), segments, path()));
    }

    /**
     * Unexpected errors show the theme's error page; the cause is only logged, with a correlation
     * ID. If the error page itself fails, the exception mapper answers with Problem Details.
     */
    private Response respond(Supplier<SiteResult> page) {
        SiteResult result;
        try {
            result = page.get();
        } catch (RuntimeException e) {
            String errorId = UUID.randomUUID().toString();
            LOG.errorf(e, "Unhandled error %s", errorId);
            result = site.error(viewers.viewer(), path());
        }
        return responses.of(result, request);
    }

    private static Response noindex(Response response) {
        return Response.fromResponse(response).header("X-Robots-Tag", "noindex").build();
    }

    private Response permanent(String location) {
        return responses.of(new SiteResult.Redirect(301, location), request);
    }

    private String path() {
        return uri.getPath();
    }
}
