package de.mwmrs.nexura.core.auth;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.inject.Singleton;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

/**
 * Argon2id password hashes in PHC string format ({@code $argon2id$v=19$m=…,t=…,p=…$salt$hash}),
 * computed by Bouncy Castle (SPEC §13.1). Only a limited number of hashes run at the same time,
 * so that a flood of login attempts cannot exhaust memory.
 */
@Singleton
public class PasswordHasher {

    /** Value of {@code app_user.password_scheme} for hashes made here. */
    public static final String ARGON2ID = "argon2id";
    private static final int SALT_BYTES = 16;
    private static final int HASH_BYTES = 32;
    private static final Pattern PHC = Pattern.compile(
            "^\\$argon2id\\$v=19\\$m=([0-9]{1,7}),t=([0-9]{1,2}),p=([0-9]{1,2})\\$([A-Za-z0-9+/]{11,86})\\$([A-Za-z0-9+/]{22,86})$");
    // Bounds for stored hashes: a manipulated row must not make verification arbitrarily expensive.
    private static final int MAX_MEMORY_KIB = 1 << 20;
    private static final int MAX_ITERATIONS = 10;
    private static final int MAX_PARALLELISM = 16;
    private static final Base64.Encoder B64 = Base64.getEncoder().withoutPadding();
    private static final Base64.Decoder B64_DECODER = Base64.getDecoder();

    private final Params params;
    private final Semaphore permits;
    private final SecureRandom random = new SecureRandom();
    private volatile String dummy;

    PasswordHasher(NexuraConfig config) {
        NexuraConfig.Argon2 argon2 = config.auth().argon2();
        this.params = new Params(argon2.memoryKib(), argon2.iterations(), argon2.parallelism());
        this.permits = new Semaphore(Math.max(1, argon2.maxConcurrent()), true);
    }

    public String hash(String password) {
        byte[] salt = new byte[SALT_BYTES];
        random.nextBytes(salt);
        byte[] hash = limited(() -> derive(bytes(password), salt, params, HASH_BYTES));
        return "$argon2id$v=19$m=" + params.memoryKib + ",t=" + params.iterations + ",p=" + params.parallelism
                + "$" + B64.encodeToString(salt) + "$" + B64.encodeToString(hash);
    }

    /** True if the password matches; false for wrong passwords and for malformed hashes. */
    public boolean verify(String password, String phc) {
        Optional<Parsed> parsed = parse(phc);
        if (parsed.isEmpty()) {
            verifyDummy(password);
            return false;
        }
        Parsed p = parsed.get();
        byte[] actual = limited(() -> derive(bytes(password), p.salt, p.params, p.hash.length));
        return MessageDigest.isEqual(actual, p.hash);
    }

    /**
     * Verifies a hash of the given scheme: {@code argon2id} or one imported from WordPress
     * ({@link LegacyPasswords}, SPEC §13.5). Unknown schemes never match and cost as much as a
     * normal check.
     */
    public boolean verify(String password, String hash, String scheme) {
        if (ARGON2ID.equals(scheme)) {
            return verify(password, hash);
        }
        if (!LegacyPasswords.isLegacy(scheme)) {
            verifyDummy(password);
            return false;
        }
        boolean valid = limited(() -> LegacyPasswords.verify(scheme, password, hash));
        if (!valid) {
            // phpass and MD5 are far faster than Argon2id: without this, the response time of a
            // failed login would reveal imported accounts (SPEC §13.4). Success is slow anyway,
            // because the caller then computes the new Argon2id hash.
            verifyDummy(password);
        }
        return valid;
    }

    /**
     * The {@code password_scheme} for a hash imported from WordPress ({@code wp_phpass},
     * {@code wp_bcrypt}, {@code wp_md5}); empty if the hash has no known format.
     */
    public static Optional<String> legacySchemeOf(String hash) {
        return Optional.ofNullable(LegacyPasswords.schemeOf(hash));
    }

    /** True if a hash of this scheme should be replaced by a new Argon2id hash after a successful check. */
    public boolean needsRehash(String hash, String scheme) {
        return !ARGON2ID.equals(scheme) || needsRehash(hash);
    }

    /**
     * Same work as {@link #verify} against a hash with the current parameters, for unknown users,
     * so that response times do not reveal whether an account exists (SPEC §13.4).
     */
    public void verifyDummy(String password) {
        String hash = dummy;
        if (hash == null) {
            hash = hash("dummy password that never matches");
            dummy = hash;
        }
        Parsed p = parse(hash).orElseThrow();
        limited(() -> derive(bytes(password), p.salt, p.params, p.hash.length));
    }

    /** True if the hash was made with other parameters than the configured ones. */
    public boolean needsRehash(String phc) {
        return parse(phc).map(p -> !p.params.equals(params) || p.salt.length != SALT_BYTES
                || p.hash.length != HASH_BYTES).orElse(true);
    }

    static byte[] derive(byte[] password, byte[] salt, Params params, int length) {
        return derive(password, salt, params, length, null, null);
    }

    static byte[] derive(byte[] password, byte[] salt, Params params, int length, byte[] secret,
            byte[] additional) {
        Argon2Parameters.Builder builder = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withMemoryAsKB(params.memoryKib)
                .withIterations(params.iterations)
                .withParallelism(params.parallelism)
                .withSalt(salt);
        if (secret != null) {
            builder.withSecret(secret);
        }
        if (additional != null) {
            builder.withAdditional(additional);
        }
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(builder.build());
        byte[] out = new byte[length];
        generator.generateBytes(password, out);
        return out;
    }

    static Optional<Parsed> parse(String phc) {
        if (phc == null) {
            return Optional.empty();
        }
        Matcher m = PHC.matcher(phc);
        if (!m.matches()) {
            return Optional.empty();
        }
        int memory = Integer.parseInt(m.group(1));
        int iterations = Integer.parseInt(m.group(2));
        int parallelism = Integer.parseInt(m.group(3));
        if (parallelism < 1 || parallelism > MAX_PARALLELISM || iterations < 1 || iterations > MAX_ITERATIONS
                || memory < 8 * parallelism || memory > MAX_MEMORY_KIB) {
            return Optional.empty();
        }
        try {
            byte[] salt = B64_DECODER.decode(m.group(4));
            byte[] hash = B64_DECODER.decode(m.group(5));
            if (salt.length < 8 || hash.length < 16 || hash.length > 64) {
                return Optional.empty();
            }
            return Optional.of(new Parsed(new Params(memory, iterations, parallelism), salt, hash));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private <T> T limited(Supplier<T> work) {
        try {
            if (!permits.tryAcquire(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("password hashing is overloaded");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        try {
            return work.get();
        } finally {
            permits.release();
        }
    }

    /** UTF-8 of the NFC form, so that the same visible password always gives the same hash. */
    private static byte[] bytes(String password) {
        return Normalizer.normalize(password, Normalizer.Form.NFC).getBytes(StandardCharsets.UTF_8);
    }

    record Params(int memoryKib, int iterations, int parallelism) {
    }

    record Parsed(Params params, byte[] salt, byte[] hash) {
    }
}
