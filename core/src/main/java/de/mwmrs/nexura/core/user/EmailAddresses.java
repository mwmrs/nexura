package de.mwmrs.nexura.core.user;

import java.util.regex.Pattern;

/** The rule for e-mail addresses of accounts, shared by the user management and the account page. */
public final class EmailAddresses {

    public static final int MAX_LENGTH = 254;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s\\p{Cntrl}]+@[^@\\s\\p{Cntrl}]+$");

    private EmailAddresses() {
    }

    /** One {@code @}, no spaces or control characters, at most {@link #MAX_LENGTH} characters (already stripped). */
    public static boolean plausible(String email) {
        return email != null && email.length() <= MAX_LENGTH && EMAIL.matcher(email).matches();
    }
}
