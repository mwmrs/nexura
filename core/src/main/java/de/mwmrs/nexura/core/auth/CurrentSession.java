package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.access.Role;
import java.time.OffsetDateTime;

/** Snapshot of the session of the current request; travels as attribute of the security identity. */
public record CurrentSession(String idHash, long userId, String username, Role role, SessionState state,
        boolean totpEnabled, OffsetDateTime reauthAt) {

    /** Identity attribute that holds this record. */
    public static final String ATTRIBUTE = "nexura.session";
}
