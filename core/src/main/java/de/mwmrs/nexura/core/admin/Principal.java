package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.content.ContentAcl.PrincipalType;
import jakarta.validation.constraints.NotNull;

/**
 * A user or group that can be named in an ACL or as author filter, without account details.
 *
 * @param name display name of the user or group name
 * @param readOnly the user has the role {@code member} and can only get read access (SPEC §6.2)
 */
public record Principal(@NotNull PrincipalType type, @NotNull Long id, @NotNull String name,
        @NotNull Boolean readOnly) {
}
