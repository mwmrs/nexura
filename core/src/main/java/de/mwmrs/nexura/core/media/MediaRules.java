package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.content.AccessControl.Condition;
import java.util.Map;

/** Which media a viewer finds in the library (SPEC §6.1), as a condition on the alias {@code m}. */
public final class MediaRules {

    private MediaRules() {
    }

    /**
     * Public media and the viewer's own protected ones; admins and editors see all. Never deleted
     * media. The same rule decides which media a viewer may newly refer to in content.
     */
    public static Condition libraryVisible(Viewer viewer) {
        if (isManager(viewer)) {
            return new Condition("m.deletedAt is null", Map.of());
        }
        if (!viewer.isAuthenticated()) {
            return new Condition("m.deletedAt is null and m.visibility = :mPublic",
                    Map.of("mPublic", MediaVisibility.PUBLIC));
        }
        return new Condition("m.deletedAt is null and (m.visibility = :mPublic or m.uploadedBy = :mViewer)",
                Map.of("mPublic", MediaVisibility.PUBLIC, "mViewer", viewer.userId()));
    }

    /** Admins and editors manage all media. */
    public static boolean isManager(Viewer viewer) {
        return viewer.isAuthenticated() && (viewer.role() == Role.ADMIN || viewer.role() == Role.EDITOR);
    }
}
