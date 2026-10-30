package de.mwmrs.nexura.core.editing;

import java.util.List;

/** The ACL of a content item and the content version it belongs to (ACL changes bump it). */
public record ContentAcls(long version, List<AclGrant> entries) {
}
