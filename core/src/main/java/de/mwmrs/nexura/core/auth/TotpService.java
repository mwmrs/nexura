package de.mwmrs.nexura.core.auth;

import com.eatthepath.otp.TimeBasedOneTimePasswordGenerator;
import jakarta.inject.Singleton;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.OptionalLong;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * TOTP after RFC 6238 (SPEC §13.2): 30-second steps, 6 digits, HMAC-SHA1 (what authenticator
 * apps support), one step of clock drift either way. Codes are computed by java-otp; secrets are
 * stored encrypted with AES-256-GCM, bound to the user ID as associated data.
 */
@Singleton
public class TotpService {

    static final Duration STEP = Duration.ofSeconds(30);
    private static final int SECRET_BYTES = 20;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final KeyRing keys;
    private final Clock clock;
    private final TimeBasedOneTimePasswordGenerator generator = new TimeBasedOneTimePasswordGenerator(STEP);

    TotpService(KeyRing keys, Clock clock) {
        this.keys = keys;
        this.clock = clock;
    }

    public byte[] newSecret() {
        return Tokens.randomBytes(SECRET_BYTES);
    }

    /** Base32 for manual entry in an authenticator app. */
    public String display(byte[] secret) {
        return Base32.encode(secret);
    }

    /** The {@code otpauth://} URI for the QR code. */
    public String uri(byte[] secret, String issuer, String account) {
        String label = encode(issuer) + ":" + encode(account);
        return "otpauth://totp/" + label + "?secret=" + Base32.encode(secret) + "&issuer=" + encode(issuer)
                + "&algorithm=SHA1&digits=6&period=30";
    }

    /**
     * The time step the code belongs to, if it is valid for the current, previous or next step and
     * newer than {@code lastStep} (a used code cannot be used again).
     */
    public OptionalLong verify(byte[] secret, String code, Long lastStep) {
        String digits = code == null ? "" : code.replaceAll("[\\s-]", "");
        if (!digits.matches("[0-9]{6}")) {
            return OptionalLong.empty();
        }
        long now = clock.instant().getEpochSecond() / STEP.toSeconds();
        SecretKeySpec key = new SecretKeySpec(secret, "HmacSHA1");
        for (long step = now - 1; step <= now + 1; step++) {
            if (lastStep != null && step <= lastStep) {
                continue;
            }
            if (Tokens.same(code(key, step), digits)) {
                return OptionalLong.of(step);
            }
        }
        return OptionalLong.empty();
    }

    /** For tests: the code of the current step. */
    String currentCode(byte[] secret) {
        return code(new SecretKeySpec(secret, "HmacSHA1"), clock.instant().getEpochSecond() / STEP.toSeconds());
    }

    /** IV (12 bytes) followed by ciphertext and tag. */
    public byte[] encrypt(byte[] secret, long userId) {
        try {
            byte[] iv = Tokens.randomBytes(IV_BYTES);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keys.totp(), new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(aad(userId));
            byte[] encrypted = cipher.doFinal(secret);
            return ByteBuffer.allocate(IV_BYTES + encrypted.length).put(iv).put(encrypted).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public byte[] decrypt(byte[] stored, long userId) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, keys.totp(), new GCMParameterSpec(TAG_BITS, stored, 0, IV_BYTES));
            cipher.updateAAD(aad(userId));
            return cipher.doFinal(stored, IV_BYTES, stored.length - IV_BYTES);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("TOTP secret cannot be decrypted", e);
        }
    }

    private String code(SecretKeySpec key, long step) {
        try {
            return String.format("%06d", generator.generateOneTimePassword(key,
                    Instant.ofEpochSecond(step * STEP.toSeconds())));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] aad(long userId) {
        return ("nexura-totp|v" + KeyRing.TOTP_KEY_VERSION + "|" + userId).getBytes(StandardCharsets.UTF_8);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
