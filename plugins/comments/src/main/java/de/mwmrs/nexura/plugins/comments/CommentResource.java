package de.mwmrs.nexura.plugins.comments;

import de.mwmrs.nexura.plugin.security.FormPost;
import io.quarkus.security.Authenticated;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * The comment form of the site posts here (SPEC §9): a plain HTML form with the CSRF field
 * ({@link FormPost}), answered with a redirect back to the page. Only maps HTTP; the rules are
 * in {@link CommentService}.
 */
@Path(Comments.FORM_ACTION)
@Authenticated
public class CommentResource {

    private final CommentService comments;

    CommentResource(CommentService comments) {
        this.comments = comments;
    }

    @POST
    @FormPost
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response submit(@FormParam("content") String content, @FormParam("parent") String parent,
            @FormParam("body") String body, @FormParam("stamp") String stamp, @FormParam("website") String website,
            @FormParam(FormPost.FIELD) String csrf) {
        Long contentId = id(content);
        if (contentId == null || parent != null && !parent.isEmpty() && id(parent) == null) {
            throw new NotFoundException();
        }
        CommentService.Result result = comments.submit(new CommentService.Submission(contentId,
                parent == null || parent.isEmpty() ? null : id(parent), body, stamp, website));
        if (result instanceof CommentService.Result.Redirect(String location)) {
            return Response.status(Response.Status.SEE_OTHER)
                    .header(HttpHeaders.LOCATION, location)
                    .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                    .build();
        }
        throw new NotFoundException();
    }

    private static Long id(String value) {
        if (value == null || value.length() > 18 || !value.matches("[1-9][0-9]*")) {
            return null;
        }
        return Long.parseLong(value);
    }
}
