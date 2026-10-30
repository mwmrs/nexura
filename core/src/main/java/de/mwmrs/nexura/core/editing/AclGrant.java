package de.mwmrs.nexura.core.editing;

import de.mwmrs.nexura.core.content.AclPermission;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import jakarta.validation.constraints.NotNull;

/** One stored ACL entry with the display name of the user or the group name. */
public record AclGrant(@NotNull PrincipalType principalType, @NotNull Long principalId, @NotNull String name,
        @NotNull AclPermission permission) {
}
