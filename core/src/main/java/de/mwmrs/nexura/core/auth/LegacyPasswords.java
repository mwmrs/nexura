package de.mwmrs.nexura.core.auth;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.generators.OpenBSDBCrypt;

/**
 * Verifies password hashes imported from WordPress (SPEC §13.5), following
 * {@code wp_check_password} in {@code wp-includes/pluggable.php} (WordPress 7.1):
 * <ul>
 * <li>{@code wp_bcrypt}: {@code $wp$2y$…} is bcrypt over base64(HMAC-SHA384(password, "wp-sha384")),
 * a plain {@code $2y$…}/{@code $2b$…} (from plugins) is bcrypt over the password;</li>
 * <li>{@code wp_phpass}: phpass portable hashes {@code $P$…} and the phpBB variant {@code $H$…}
 * ({@code class-phpass.php}, {@code crypt_private});</li>
 * <li>{@code wp_md5}: unsalted MD5 as 32 lower-case hex digits (very old WordPress).</li>
 * </ul>
 * Like WordPress, the password is checked as UTF-8 exactly as entered: no Unicode normalization,
 * no trimming. Work factors are bounded, so that a manipulated row cannot make a check arbitrarily
 * expensive; anything outside the bounds or malformed simply does not match.
 */
final class LegacyPasswords {

    static final String PHPASS = "wp_phpass";
    static final String BCRYPT = "wp_bcrypt";
    static final String MD5 = "wp_md5";

    /** Same limit as WordPress. */
    private static final int MAX_PASSWORD_BYTES = 4096;
    /** WordPress writes {@code B} = 2^13 rounds; phpass allows up to 2^30. */
    private static final int MAX_PHPASS_LOG2 = 16;
    /** WordPress uses PHP's default 10 (12 since PHP 8.4). */
    private static final int MAX_BCRYPT_COST = 14;

    private static final String ITOA64 = "./0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final Pattern PHPASS_HASH = Pattern.compile("^\\$[PH]\\$[./0-9A-Za-z]{31}$");
    private static final Pattern BCRYPT_HASH = Pattern.compile("^\\$2[aby]\\$([0-9]{2})\\$[./0-9A-Za-z]{53}$");
    private static final Pattern MD5_HASH = Pattern.compile("^[0-9a-f]{32}$");
    private static final byte[] WP_SHA384_KEY = "wp-sha384".getBytes(StandardCharsets.US_ASCII);

    private LegacyPasswords() {
    }

    static boolean isLegacy(String scheme) {
        return PHPASS.equals(scheme) || BCRYPT.equals(scheme) || MD5.equals(scheme);
    }

    /**
     * The scheme of a hash as WordPress stores it in {@code user_pass}, or null if it is none of
     * the known formats (then the account cannot log in with its old password).
     */
    static String schemeOf(String hash) {
        if (hash == null) {
            return null;
        }
        if (PHPASS_HASH.matcher(hash).matches()) {
            return PHPASS;
        }
        if (BCRYPT_HASH.matcher(hash.startsWith("$wp$") ? hash.substring(3) : hash).matches()) {
            return BCRYPT;
        }
        return MD5_HASH.matcher(hash).matches() ? MD5 : null;
    }

    /** True if {@code password} matches {@code hash} of the given legacy scheme. */
    static boolean verify(String scheme, String password, String hash) {
        if (password == null || hash == null || scheme == null) {
            return false;
        }
        byte[] bytes = password.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_PASSWORD_BYTES) {
            return false;
        }
        return switch (scheme) {
            case PHPASS -> phpass(bytes, hash);
            case BCRYPT -> hash.startsWith("$wp$") ? bcrypt(wpPrehash(bytes), hash.substring(3)) : bcrypt(bytes, hash);
            case MD5 -> MD5_HASH.matcher(hash).matches()
                    && MessageDigest.isEqual(hex(md5(bytes)).getBytes(StandardCharsets.US_ASCII),
                            hash.getBytes(StandardCharsets.US_ASCII));
            default -> false;
        };
    }

    private static boolean phpass(byte[] password, String hash) {
        if (!PHPASS_HASH.matcher(hash).matches()) {
            return false;
        }
        int log2 = ITOA64.indexOf(hash.charAt(3));
        if (log2 < 7 || log2 > MAX_PHPASS_LOG2) {
            return false;
        }
        byte[] salt = hash.substring(4, 12).getBytes(StandardCharsets.US_ASCII);
        MessageDigest md5 = md5();
        md5.update(salt);
        md5.update(password);
        byte[] digest = md5.digest();
        for (int count = 1 << log2; count > 0; count--) {
            md5.update(digest);
            md5.update(password);
            digest = md5.digest();
        }
        String expected = hash.substring(0, 12) + encode64(digest, 16);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                hash.getBytes(StandardCharsets.US_ASCII));
    }

    private static boolean bcrypt(byte[] password, String hash) {
        var m = BCRYPT_HASH.matcher(hash);
        if (!m.matches() || Integer.parseInt(m.group(1)) < 4 || Integer.parseInt(m.group(1)) > MAX_BCRYPT_COST) {
            return false;
        }
        // PHP's bcrypt uses the first 72 bytes; Bouncy Castle refuses longer input.
        byte[] input = password.length > 72 ? java.util.Arrays.copyOf(password, 72) : password;
        try {
            return OpenBSDBCrypt.checkPassword(hash, input);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** {@code base64_encode(hash_hmac('sha384', $password, 'wp-sha384', true))}. */
    private static byte[] wpPrehash(byte[] password) {
        try {
            Mac mac = Mac.getInstance("HmacSHA384");
            mac.init(new SecretKeySpec(WP_SHA384_KEY, "HmacSHA384"));
            return Base64.getEncoder().encode(mac.doFinal(password));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** phpass' own base64 variant (little-endian groups, alphabet {@link #ITOA64}). */
    static String encode64(byte[] input, int count) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        do {
            int value = input[i++] & 0xff;
            out.append(ITOA64.charAt(value & 0x3f));
            if (i < count) {
                value |= (input[i] & 0xff) << 8;
            }
            out.append(ITOA64.charAt((value >> 6) & 0x3f));
            if (i++ >= count) {
                break;
            }
            if (i < count) {
                value |= (input[i] & 0xff) << 16;
            }
            out.append(ITOA64.charAt((value >> 12) & 0x3f));
            if (i++ >= count) {
                break;
            }
            out.append(ITOA64.charAt((value >> 18) & 0x3f));
        } while (i < count);
        return out.toString();
    }

    private static byte[] md5(byte[] input) {
        return md5().digest(input);
    }

    private static MessageDigest md5() {
        try {
            return MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            out.append(Character.forDigit((b >> 4) & 0xf, 16)).append(Character.forDigit(b & 0xf, 16));
        }
        return out.toString();
    }
}
