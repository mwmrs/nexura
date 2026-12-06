package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.enterprise.context.ApplicationScoped;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CompletedPart;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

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

    /** Stores a file without holding it in memory. */
    public void put(String key, Path file, MediaFormat format) {
        s3.putObject(request -> request.bucket(bucket).key(key).contentType(format.mimeType()),
                RequestBody.fromFile(file));
    }

    public void put(String key, MediaIngest.Prepared prepared) {
        if (prepared.file() != null) {
            put(key, prepared.file(), prepared.format());
        } else {
            put(key, prepared.data(), prepared.format());
        }
    }

    /** The object, or empty if there is none under the key. */
    public Optional<byte[]> get(String key) {
        try {
            return Optional.of(s3.getObjectAsBytes(request -> request.bucket(bucket).key(key)).asByteArray());
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
    }

    /** Bytes {@code from} to {@code to} (both included) of the object, or empty if there is none. */
    public Optional<byte[]> getRange(String key, long from, long to) {
        try {
            return Optional.of(s3.getObjectAsBytes(request -> request.bucket(bucket).key(key)
                    .range("bytes=" + from + "-" + to)).asByteArray());
        } catch (NoSuchKeyException e) {
            return Optional.empty();
        }
    }

    /** Copies the object to {@code out} without holding it in memory. */
    public void copyTo(String key, OutputStream out) throws IOException {
        // Aborting instead of closing keeps the client from reading the rest when the viewer is gone.
        ResponseInputStream<GetObjectResponse> in = s3.getObject(request -> request.bucket(bucket).key(key));
        try {
            in.transferTo(out);
        } catch (IOException | RuntimeException e) {
            in.abort();
            throw e;
        }
        in.close();
    }

    /** Bucket of the originals and variants. */
    public String bucket() {
        return bucket;
    }

    /**
     * Whether the bucket answers with the app's key within {@code timeout} (for the admin overview).
     * Never throws: any failure means not reachable.
     */
    public boolean reachable(Duration timeout) {
        try {
            s3.headBucket(request -> request.bucket(bucket)
                    .overrideConfiguration(config -> config.apiCallTimeout(timeout)));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public boolean exists(String key) {
        try {
            s3.headObject(request -> request.bucket(bucket).key(key));
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        }
    }

    public void delete(String key) {
        s3.deleteObject(request -> request.bucket(bucket).key(key));
    }

    /** Starts an upload in parts and returns its S3 upload ID. */
    public String startMultipart(String key, MediaFormat format) {
        return s3.createMultipartUpload(request -> request.bucket(bucket).key(key).contentType(format.mimeType()))
                .uploadId();
    }

    /** Stores one part (not copied again) and returns its ETag; empty if the upload no longer exists. */
    public Optional<String> putPart(String key, String uploadId, int number, byte[] data) {
        try {
            return Optional.of(s3.uploadPart(request -> request.bucket(bucket).key(key).uploadId(uploadId)
                            .partNumber(number).contentLength((long) data.length),
                    RequestBody.fromContentProvider(() -> new ByteArrayInputStream(data), data.length,
                            "application/octet-stream")).eTag());
        } catch (S3Exception e) {
            // Garage answers before the part is sent completely; the error code is not always readable then.
            if (e.statusCode() == 404) {
                return Optional.empty();
            }
            throw e;
        }
    }

    /** Joins the parts (ETag by number); false if the upload no longer exists, e.g. already completed. */
    public boolean completeMultipart(String key, String uploadId, Map<Integer, String> parts) {
        var completed = new TreeMap<>(parts).entrySet().stream()
                .map(part -> CompletedPart.builder().partNumber(part.getKey()).eTag(part.getValue()).build())
                .toList();
        try {
            s3.completeMultipartUpload(request -> request.bucket(bucket).key(key).uploadId(uploadId)
                    .multipartUpload(upload -> upload.parts(completed)));
            return true;
        } catch (S3Exception e) {
            if (isNoSuchUpload(e)) {
                return false;
            }
            throw e;
        }
    }

    /** Discards the parts of an upload; no error if it no longer exists. */
    public void abortMultipart(String key, String uploadId) {
        try {
            s3.abortMultipartUpload(request -> request.bucket(bucket).key(key).uploadId(uploadId));
        } catch (S3Exception e) {
            if (!isNoSuchUpload(e)) {
                throw e;
            }
        }
    }

    private static boolean isNoSuchUpload(S3Exception e) {
        return e.awsErrorDetails() != null && "NoSuchUpload".equals(e.awsErrorDetails().errorCode());
    }
}
