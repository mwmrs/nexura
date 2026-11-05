package de.mwmrs.nexura.core.cache;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/** A rendered page or generated file with its media type and strong entity tag. */
public record CachedPage(String body, String mediaType, String etag) {

    public static CachedPage of(String body, String mediaType) {
        return new CachedPage(body, mediaType, etag(body));
    }

    /** Entity tag of a body: the first 22 characters of its SHA-256 in base64url. */
    public static String etag(String body) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(body.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest).substring(0, 22);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Estimated memory of the body: two bytes per character. */
    long weight() {
        return 2L * body.length();
    }
}
