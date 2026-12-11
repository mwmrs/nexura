package de.mwmrs.nexura.core.plugin;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentLookup;
import de.mwmrs.nexura.core.content.ContentService;
import de.mwmrs.nexura.core.link.Permalinks;
import de.mwmrs.nexura.core.setting.SettingsService;
import de.mwmrs.nexura.plugin.content.ContentInfo;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;

/**
 * Content for plugins (SPEC §12): only live content the viewer may read, through
 * {@link ContentService#findById}, so {@code AccessControl} applies inside the query.
 */
@ApplicationScoped
public class PluginContentAccess {

    private final ContentService contents;
    private final Permalinks permalinks;
    private final SettingsService settings;

    PluginContentAccess(ContentService contents, Permalinks permalinks, SettingsService settings) {
        this.contents = contents;
        this.permalinks = permalinks;
        this.settings = settings;
    }

    public Optional<ContentInfo> readable(Viewer viewer, long id) {
        if (!(contents.findById(viewer, id) instanceof ContentLookup.Found(Content content))) {
            return Optional.empty();
        }
        return Optional.of(new ContentInfo(content.id, content.type.code(), content.title,
                permalinks.of(content, settings.site()), content.commentsEnabled,
                content.format == null ? null : content.format.code()));
    }
}
