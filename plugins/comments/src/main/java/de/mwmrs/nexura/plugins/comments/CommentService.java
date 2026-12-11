package de.mwmrs.nexura.plugins.comments;

import de.mwmrs.nexura.plugin.PluginSettings;
import de.mwmrs.nexura.plugin.PluginUser;
import de.mwmrs.nexura.plugin.SiteCache;
import de.mwmrs.nexura.plugin.Visitor;
import de.mwmrs.nexura.plugin.content.ContentAccess;
import de.mwmrs.nexura.plugin.content.ContentInfo;
import de.mwmrs.nexura.plugin.security.FormSecurity;
import de.mwmrs.nexura.plugin.security.RateLimiter;
import de.mwmrs.nexura.plugin.security.SecurityLog;
import de.mwmrs.nexura.plugin.text.PlainText;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.transaction.Transactional;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

/**
 * Accepts comments of signed-in visitors (SPEC §9). Every outcome except "not found" ends in a
 * redirect back to the page with a {@link Notice} in the {@link CommentFlash}.
 */
@ApplicationScoped
public class CommentService {

    /** How long a rendered form stays valid. */
    static final Duration FORM_MAX_AGE = Duration.ofHours(12);
    static final Duration RATE_WINDOW = Duration.ofHours(1);

    /** What the form sent; numbers are already parsed, everything else is raw. */
    public record Submission(long contentId, Long parentId, String body, String stamp, String honeypot) {
    }

    public sealed interface Result {
        /** 303 to this site-relative location. */
        record Redirect(String location) implements Result {
        }

        /** The content or the parent comment does not exist for this visitor: 404, like missing content. */
        record NotFound() implements Result {
        }
    }

    private final Visitor visitor;
    private final ContentAccess contents;
    private final FormSecurity forms;
    private final RateLimiter limiter;
    private final SecurityLog securityLog;
    private final SiteCache siteCache;
    private final PluginSettings pluginSettings;
    private final CommentRepository repository;
    private final CommentFlash flash;
    private final Event<CommentCreated> created;

    CommentService(Visitor visitor, ContentAccess contents, FormSecurity forms, RateLimiter limiter,
            SecurityLog securityLog, SiteCache siteCache, PluginSettings pluginSettings, CommentRepository repository,
            CommentFlash flash, Event<CommentCreated> created) {
        this.visitor = visitor;
        this.contents = contents;
        this.forms = forms;
        this.limiter = limiter;
        this.securityLog = securityLog;
        this.siteCache = siteCache;
        this.pluginSettings = pluginSettings;
        this.repository = repository;
        this.flash = flash;
        this.created = created;
    }

    public Result submit(Submission submission) {
        Optional<PluginUser> signedIn = visitor.user();
        if (signedIn.isEmpty()) {
            return new Result.NotFound();
        }
        PluginUser user = signedIn.get();
        Comments.Settings settings = Comments.Settings.of(pluginSettings);
        // Count first, so that probing for content IDs is limited as well.
        boolean limited = !allowed("comments:user", Long.toString(user.id()), settings.perUserPerHour())
                | !allowed("comments:ip", visitor.ipHash(), settings.perIpPerHour());
        Optional<ContentInfo> found = contents.readable(submission.contentId());
        if (found.isEmpty()) {
            return new Result.NotFound();
        }
        ContentInfo content = found.get();
        if (limited) {
            return reject(user, content, Notice.RATE_LIMITED, submission);
        }
        if (submission.honeypot() != null && !submission.honeypot().isEmpty()) {
            securityLog.record(Comments.ID, "honeypot", Map.of("content", content.id()));
            flash.put(user.id(), content.id(), Notice.PENDING, null, null);
            return new Result.Redirect(content.url() + "#comments");
        }
        Optional<Duration> age = forms.stampAge(Comments.stampPurpose(content.id()), submission.stamp(), FORM_MAX_AGE);
        if (age.isEmpty()) {
            return reject(user, content, Notice.FORM_EXPIRED, submission);
        }
        if (age.get().compareTo(Duration.ofSeconds(settings.minSeconds())) < 0) {
            return reject(user, content, Notice.TOO_FAST, submission);
        }
        if (!settings.enabled() || !content.commentsEnabled()) {
            return reject(user, content, Notice.CLOSED, submission);
        }
        String body = PlainText.normalize(submission.body());
        Notice invalid = body.isEmpty() ? Notice.EMPTY
                : PlainText.length(body) > settings.maxLength() ? Notice.TOO_LONG
                : PlainText.linkCount(body) > settings.maxLinks() ? Notice.TOO_MANY_LINKS
                : null;
        if (invalid != null) {
            return reject(user, content, invalid, submission);
        }
        int depth = 0;
        if (submission.parentId() != null) {
            Optional<Integer> parentDepth = repository.approvedDepth(submission.parentId(), content.id());
            if (parentDepth.isEmpty()) {
                return new Result.NotFound();
            }
            depth = parentDepth.get() + 1;
            if (depth >= settings.maxDepth()) {
                return reject(user, content, Notice.TOO_DEEP, submission);
            }
        }
        boolean approved = settings.autoApprove() || Comments.MODERATOR_ROLES.contains(user.role());
        long id = store(content.id(), submission.parentId(), depth, user, body, approved);
        flash.put(user.id(), content.id(), approved ? Notice.PUBLISHED : Notice.PENDING, null, null);
        return new Result.Redirect(content.url() + "#comment-" + id);
    }

    @Transactional
    long store(long contentId, Long parentId, int depth, PluginUser user, String body, boolean approved) {
        String status = approved ? "approved" : "pending";
        long id = repository.insert(contentId, parentId, depth, user.id(), user.displayName(), body, status,
                visitor.ipHash());
        if (approved) {
            siteCache.changed("comment " + id + " published");
        }
        created.fire(new CommentCreated(id, contentId, status));
        return id;
    }

    private boolean allowed(String bucket, String key, int limit) {
        RateLimiter.Result result = limiter.attempt(bucket, key, limit, RATE_WINDOW);
        if (result.firstRejection()) {
            securityLog.record(Comments.ID, "rate_limited", Map.of("scope", bucket.substring(bucket.indexOf(':') + 1)));
        }
        return result.allowed();
    }

    private Result reject(PluginUser user, ContentInfo content, Notice notice, Submission submission) {
        flash.put(user.id(), content.id(), notice, submission.body(), submission.parentId());
        String anchor = submission.parentId() == null ? "#comment-form" : "#reply-" + submission.parentId();
        return new Result.Redirect(content.url() + anchor);
    }
}
