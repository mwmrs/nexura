package de.mwmrs.nexura.plugin.content;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * Content as the current visitor sees it in the admin (SPEC §6, §12): live content they may read,
 * plus every content they may write, in any status. For admin pages of plugins, e.g. moderation;
 * the public site uses {@link ContentAccess}. Guests and members see nothing here.
 */
public interface EditorialAccess {

    /** IDs of all content the visitor sees in the admin. */
    Set<Long> visibleIds();

    /** IDs of the content among {@link #visibleIds()} that the visitor is the author of. */
    Set<Long> ownIds();

    /** The given content that the visitor sees in the admin; the others are left out. */
    Map<Long, EditorialInfo> describe(Collection<Long> ids);
}
