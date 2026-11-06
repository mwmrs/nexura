package de.mwmrs.nexura.plugins.comments;

/**
 * CDI event of this plugin, fired when a comment has been stored (SPEC §12). Observe it with
 * {@code @Observes(during = TransactionPhase.AFTER_SUCCESS)}; {@link CommentNotifications} mails the moderators from it.
 *
 * @param status {@code pending} or {@code approved}
 */
public record CommentCreated(long commentId, long contentId, String status) {
}
