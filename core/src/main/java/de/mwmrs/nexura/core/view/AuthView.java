package de.mwmrs.nexura.core.view;

import io.quarkus.qute.RawString;
import io.quarkus.qute.TemplateData;
import java.util.List;

/**
 * Data of the account templates {@code login}, {@code account} and {@code password-reset}
 * (SPEC §8.2, documented in docs/themes.md). Fields that a step does not use are null or empty.
 *
 * @param step          which form to show, e.g. {@code password}, {@code 2fa}, {@code 2fa-setup},
 *                      {@code recovery-codes}, {@code password-change}, {@code reauth} (login);
 *                      {@code overview}, {@code email-confirm}, {@code email-done},
 *                      {@code email-invalid} (account); {@code request}, {@code sent}, {@code new},
 *                      {@code invite}, {@code invalid} (password-reset)
 * @param csrf          value for the hidden field {@code csrf} of every form
 * @param error         error message for the user, or null
 * @param notice        success message, or null
 * @param next          where to go after the step (local path, already validated)
 * @param login         username to prefill
 * @param totpSecret    secret for manual entry during the 2FA setup
 * @param totpQr        the same as QR code (SVG markup)
 * @param recoveryCodes recovery codes, shown exactly once
 * @param account       the signed-in user's account (account page)
 * @param sessions      the user's active sessions (account page)
 * @param devices       the user's trusted devices (account page)
 * @param trustDays     days a device may be trusted, for the checkbox of the {@code 2fa} step; 0
 *                      hides the checkbox (option switched off)
 */
@TemplateData
public record AuthView(String step, String csrf, String error, String notice, String next, String login,
        String totpSecret, RawString totpQr, List<String> recoveryCodes, AccountView account,
        List<SessionView> sessions, List<TrustedDeviceView> devices, long trustDays) {

    public static AuthView of(String step, String csrf) {
        return new AuthView(step, csrf, null, null, "/", null, null, null, List.of(), null, List.of(), List.of(), 0);
    }

    public AuthView withError(String value) {
        return new AuthView(step, csrf, value, notice, next, login, totpSecret, totpQr, recoveryCodes, account,
                sessions, devices, trustDays);
    }

    public AuthView withNotice(String value) {
        return new AuthView(step, csrf, error, value, next, login, totpSecret, totpQr, recoveryCodes, account, sessions,
                devices, trustDays);
    }

    public AuthView withNext(String value) {
        return new AuthView(step, csrf, error, notice, value, login, totpSecret, totpQr, recoveryCodes, account,
                sessions, devices, trustDays);
    }

    public AuthView withLogin(String value) {
        return new AuthView(step, csrf, error, notice, next, value, totpSecret, totpQr, recoveryCodes, account,
                sessions, devices, trustDays);
    }

    public AuthView withTotp(String secret, RawString qr) {
        return new AuthView(step, csrf, error, notice, next, login, secret, qr, recoveryCodes, account, sessions,
                devices, trustDays);
    }

    public AuthView withRecoveryCodes(List<String> value) {
        return new AuthView(step, csrf, error, notice, next, login, totpSecret, totpQr, List.copyOf(value), account,
                sessions, devices, trustDays);
    }

    public AuthView withAccount(AccountView value, List<SessionView> list) {
        return new AuthView(step, csrf, error, notice, next, login, totpSecret, totpQr, recoveryCodes, value,
                List.copyOf(list), devices, trustDays);
    }

    public AuthView withDevices(List<TrustedDeviceView> list) {
        return new AuthView(step, csrf, error, notice, next, login, totpSecret, totpQr, recoveryCodes, account,
                sessions, List.copyOf(list), trustDays);
    }

    public AuthView withTrustDays(long value) {
        return new AuthView(step, csrf, error, notice, next, login, totpSecret, totpQr, recoveryCodes, account,
                sessions, devices, value);
    }
}
