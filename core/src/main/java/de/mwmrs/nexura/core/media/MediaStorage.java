package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.util.UUID;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/**
 * Files in the private bucket (SPEC §11): {@code media/{uuid}/original.{ext}} and the variants
 * next to it. The bucket is never public; everything is delivered through the app.
 */
@ApplicationScoped
public class MediaStorage {

    private final S3Client s3;
    private final String bucket;

    MediaStorage(S3Client s3, NexuraConfig config) {
        this.s3 = s3;
        this.bucket = config.media().bucket();
    }

    public static String originalKey(UUID publicId, MediaFormat format) {
        return "media/" + publicId + "/original." + format.extension();
    }

    /** A variant: {@code media/{uuid}/w{width}.webp}. */
    public static String variantKey(UUID publicId, int width) {
        return "media/" + publicId + "/w" + width + ".webp";
    }

    public void put(String key, byte[] data, MediaFormat format) {
        s3.putObject(request -> request.bucket(bucket).key(key).contentType(format.mimeType())
                .contentLength((long) data.length), RequestBody.fromBytes(data));
    }

    /** The object, or empty if there is none under the key. */
    public Optional<byte[]> get(String key) {
        try {
            return Optional.of(s3.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asByteArray());
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
    }

    public void delete(String key) {
        s3.deleteObject(request -> request.bucket(bucket).key(key));
    }
}
