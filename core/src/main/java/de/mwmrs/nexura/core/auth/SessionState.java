package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.user.AppUser;

/**
 * Where a signed-in user stands. Only {@link #COMPLETE} sessions authenticate requests; all others
 * may only reach the page of their step (SPEC §13.2: "before they can do anything else").
 */
public enum SessionState {
    /** Password confirmed, TOTP code or recovery code still missing. */
    PENDING_MFA("/login/2fa"),
    /** Imported or reset account that has to choose a new password (SPEC §13.5). */
    PENDING_PASSWORD_CHANGE("/login/password"),
    /** Role above member without 2FA: setup is mandatory (SPEC §13.2). */
    PENDING_MFA_SETUP("/login/2fa-setup"),
    COMPLETE(null);

    private final String stepPath;

    SessionState(String stepPath) {
        this.stepPath = stepPath;
    }

    /** The page of this step; null for {@link #COMPLETE}. */
    public String stepPath() {
        return stepPath;
    }

    public static SessionState of(UserSession session, AppUser user) {
        if (user.totpEnabled && !session.mfaVerified) {
            return PENDING_MFA;
        }
        if (user.mustChangePassword) {
            return PENDING_PASSWORD_CHANGE;
        }
        if (user.role.isStaff() && !user.totpEnabled) {
            return PENDING_MFA_SETUP;
        }
        return COMPLETE;
    }
}
