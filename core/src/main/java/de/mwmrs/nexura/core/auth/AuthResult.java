package de.mwmrs.nexura.core.auth;

import java.util.List;

/** Outcome of a login step. */
public sealed interface AuthResult {

    /**
     * The step succeeded; {@code session} is the new session (its token goes into the cookie) and
     * {@code state} says what comes next. {@code recoveryCodes} are set once, after the 2FA setup.
     */
    record Ok(SessionService.Issued session, SessionState state, List<String> recoveryCodes) implements AuthResult {

        public Ok(SessionService.Issued session, SessionState state) {
            this(session, state, List.of());
        }
    }

    /** The step failed; the message is the same for every cause (SPEC §2.1, §13.4). */
    record Failed(String message) implements AuthResult {
    }
}
