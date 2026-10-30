package de.mwmrs.nexura.core.editing;

import de.mwmrs.nexura.core.content.AclPermission;
import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import jakarta.validation.constraints.NotNull;

/** One ACL entry as set by the client (SPEC §6.2). */
public record AclEntry(@NotNull PrincipalType principalType, @NotNull Long principalId,
        @NotNull AclPermission permission) {
}
