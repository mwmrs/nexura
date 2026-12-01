package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.AccessControl;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import de.mwmrs.nexura.core.content.ContentStatus;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * Which media a viewer sees (SPEC §6.1, §11), as a condition on the alias {@code m}. The same rule
 * decides about the library, about delivery and about which media a viewer may newly refer to in
 * content: who may read content may use its media in their own.
 */
@ApplicationScoped
public class MediaRules {

    private final AccessControl accessControl;
    private final Clock clock;

    MediaRules(AccessControl accessControl, Clock clock) {
        this.accessControl = accessControl;
        this.clock = clock;
    }

    /**
     * Public media, the viewer's own, and media of content the viewer may read while it is live or
     * may edit ({@code content_media}); admins and editors see all. Never deleted media.
     */
    public Condition libraryVisible(Viewer viewer) {
        if (isManager(viewer)) {
            return new Condition("m.deletedAt is null", Map.of());
        }
        Condition live = new Condition("(c.status = :mdLive and c.publishedAt <= :mdNow)",
                Map.of("mdLive", ContentStatus.PUBLISHED, "mdNow", OffsetDateTime.now(clock)));
        Condition content = live.and(accessControl.readable(viewer, "c")).or(accessControl.writable(viewer, "c"));
        Map<String, Object> parameters = new HashMap<>(content.parameters());
        parameters.put("mPublic", MediaVisibility.PUBLIC);
        String own = "";
        if (viewer.isAuthenticated()) {
            parameters.put("mViewer", viewer.userId());
            own = " or m.uploadedBy = :mViewer";
        }
        return new Condition("(m.deletedAt is null and (m.visibility = :mPublic" + own
                + " or exists (select 1 from ContentMedia cm, Content c where cm.mediaId = m.id"
                + " and c.id = cm.contentId and " + content.hql() + ")))", parameters);
    }

    /** Admins and editors manage all media. */
    public static boolean isManager(Viewer viewer) {
        return viewer.isAuthenticated() && (viewer.role() == Role.ADMIN || viewer.role() == Role.EDITOR);
    }
}
