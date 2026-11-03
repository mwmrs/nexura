package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.UUID;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Files in the private bucket (SPEC §11): {@code media/{uuid}/original.{ext}}. The bucket is never
 * public; everything is delivered through the app.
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

    public void put(String key, byte[] data, MediaFormat format) {
        s3.putObject(request -> request.bucket(bucket).key(key).contentType(format.mimeType())
                .contentLength((long) data.length), RequestBody.fromBytes(data));
    }

    public void delete(String key) {
        s3.deleteObject(request -> request.bucket(bucket).key(key));
    }
}
