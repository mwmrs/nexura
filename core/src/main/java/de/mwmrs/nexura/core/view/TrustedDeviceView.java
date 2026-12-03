package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/**
 * A trusted device on the account page (SPEC §13.2): it skips the second factor at login.
 *
 * @param id         identifier for the "remove" form (hash of the token, not the token)
 * @param current    the browser of this request
 * @param device     shortened user agent
 * @param createdAt  when it was trusted, formatted in the site's time zone
 * @param expiresAt  when the trust ends
 * @param lastUsedAt last login that skipped the second factor, or null
 */
@TemplateData
public record TrustedDeviceView(String id, boolean current, String device, String createdAt, String expiresAt,
        String lastUsedAt) {
}
