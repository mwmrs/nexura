package de.mwmrs.nexura.app.testing;

import io.quarkus.mailer.Mail;
import io.quarkus.mailer.MockMailbox;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the mock mailbox; mails are sent asynchronously, so reading waits a little. */
public final class Mails {

    private Mails() {
    }

    public static Mail await(MockMailbox mailbox, String to) {
        for (int i = 0; i < 100; i++) {
            List<Mail> mails = mailbox.getMailsSentTo(to);
            if (mails != null && !mails.isEmpty()) {
                return mails.getLast();
            }
            sleep();
        }
        throw new AssertionError("no e-mail to " + to);
    }

    /** The last mail to {@code to} whose subject contains {@code subject}. */
    public static Mail await(MockMailbox mailbox, String to, String subject) {
        for (int i = 0; i < 100; i++) {
            List<Mail> mails = mailbox.getMailsSentTo(to);
            if (mails != null) {
                List<Mail> matching = mails.stream().filter(m -> m.getSubject().contains(subject)).toList();
                if (!matching.isEmpty()) {
                    return matching.getLast();
                }
            }
            sleep();
        }
        throw new AssertionError("no e-mail \"" + subject + "\" to " + to);
    }

    /** Waits briefly and checks that nothing was sent. */
    public static boolean none(MockMailbox mailbox, String to) {
        for (int i = 0; i < 10; i++) {
            sleep();
        }
        List<Mail> mails = mailbox.getMailsSentTo(to);
        return mails == null || mails.isEmpty();
    }

    /** The path of the first link to the site (https://nexura.test/...) in the mail. */
    public static String link(Mail mail) {
        Matcher m = Pattern.compile("https://nexura\\.test(/\\S+)").matcher(mail.getText());
        if (!m.find()) {
            throw new AssertionError("no link in: " + mail.getText());
        }
        return m.group(1);
    }

    private static void sleep() {
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
