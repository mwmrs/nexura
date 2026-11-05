package de.mwmrs.nexura.core.editing;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.auth.OneTimeTokens;
import de.mwmrs.nexura.core.content.AccessControl;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.plugin.PluginContent;
import de.mwmrs.nexura.core.site.SiteResult;
import de.mwmrs.nexura.core.site.SiteService;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.OffsetDateTime;

/**
 * {@code /preview/{token}} (SPEC §8.1): the content of a preview token as the public site would
 * show it, with the viewer's autosave applied. The token works only in the session of the user it
 * was issued to, and only while that user may still edit the content; anything else is a 404.
 * The page is rendered from a detached copy, so the autosave never reaches the stored content.
 */
@ApplicationScoped
public class ContentPreviews {

    private final OneTimeTokens tokens;
    private final AccessControl accessControl;
    private final EntityManager entityManager;
    private final SiteService site;
    private final Clock clock;
    private final PluginContent plugins;

    ContentPreviews(OneTimeTokens tokens, AccessControl accessControl, EntityManager entityManager, SiteService site,
            Clock clock, PluginContent plugins) {
        this.plugins = plugins;
        this.tokens = tokens;
        this.accessControl = accessControl;
        this.entityManager = entityManager;
        this.site = site;
        this.clock = clock;
    }

    public SiteResult render(Viewer viewer, String token, String path) {
        if (!viewer.isAuthenticated()) {
            return site.notFound(viewer, path);
        }
        Content content = tokens.target(token, OneTimeTokens.Purpose.PREVIEW, viewer.userId())
                .filter(id -> accessControl.canWrite(viewer, id))
                .map(id -> entityManager.find(Content.class, id))
                .orElse(null);
        if (content == null) {
            return site.notFound(viewer, path);
        }
        Content preview = ContentEditor.editableCopy(content);
        preview.bodyLegacyHtml = content.bodyLegacyHtml;
        ContentAutosave autosave = entityManager.find(ContentAutosave.class,
                new ContentAutosave.Key(content.id, viewer.userId()));
        if (autosave != null) {
            preview.title = autosave.title;
            preview.excerpt = autosave.excerpt;
            preview.body = autosave.body;
        }
        // Plugin data (e.g. the reading time) as it would be after saving; a copy, the stored meta stays.
        preview.meta = plugins.analyze(content.meta, ContentEditor.snapshot(preview));
        if (preview.publishedAt == null) {
            // Unpublished: the permalink and date it would get if it were published now.
            preview.publishedAt = OffsetDateTime.now(clock);
        }
        return site.preview(viewer, preview, path);
    }
}
