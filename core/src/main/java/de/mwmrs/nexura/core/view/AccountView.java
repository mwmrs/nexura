package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/**
 * The signed-in user's own account, only on the account page.
 *
 * @param role               German label of the role
 * @param totpRequired       2FA is mandatory for the role (everything above member)
 * @param recoveryCodesLeft  unused recovery codes
 * @param reauthFresh        sensitive actions are possible without asking for the password again
 */
@TemplateData
public record AccountView(String displayName, String username, String email, String role, boolean totpEnabled,
        boolean totpRequired, long recoveryCodesLeft, boolean reauthFresh) {
}
