package de.mwmrs.nexura.plugin.notify;

/**
 * Plain-text mails to the staff responsible for a content (SPEC §9, §12). The application picks
 * the recipients, so plugins never see addresses: active admins, editors who see the content in
 * the admin, and its author if they have the role {@code author}; never the given user. Mails go
 * out after the call returns, one per recipient; failures are only logged.
 */
public interface StaffNotifier {

    /**
     * @param contentId the content the message is about
     * @param subject   one line, without the site name (the application adds it)
     * @param text      plain text; do not include anything the recipients might not be allowed to read
     * @param adminPath where the link in the mail leads, below {@code /admin}, e.g.
     *                  {@code /plugin/comments/moderation}
     * @param exceptUserId user who gets no mail (whoever caused it), or null
     */
    void notifyStaff(long contentId, String subject, String text, String adminPath, Long exceptUserId);
}
