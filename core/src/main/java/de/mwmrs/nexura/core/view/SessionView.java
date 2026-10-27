package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/**
 * One active session on the account page.
 *
 * @param id         identifier for the "end session" form (hash of the token, not the token)
 * @param current    the session of this request
 * @param device     shortened user agent
 * @param createdAt  login time, formatted in the site's time zone
 * @param lastSeenAt last request, formatted in the site's time zone
 */
@TemplateData
public record SessionView(String id, boolean current, String device, String createdAt, String lastSeenAt) {
}
