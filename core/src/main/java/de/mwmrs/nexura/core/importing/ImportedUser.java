package de.mwmrs.nexura.core.importing;

import de.mwmrs.nexura.core.access.Role;
import java.time.OffsetDateTime;

/**
 * A user account as read from the source, already mapped to Nexura's model.
 *
 * @param sourceId     ID in the source system
 * @param slugHint     preferred slug (made valid and unique on creation)
 * @param role         mapped role; null if the source has no known role (the account is then
 *                     created as an inactive {@code member})
 * @param passwordHash the hash as stored in the source; null or an unknown format means no password
 * @param registeredAt creation time in the source, may be null
 */
public record ImportedUser(
        String sourceId,
        String username,
        String email,
        String displayName,
        String slugHint,
        Role role,
        String passwordHash,
        OffsetDateTime registeredAt) {
}
