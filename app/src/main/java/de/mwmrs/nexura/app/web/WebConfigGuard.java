package de.mwmrs.nexura.app.web;

import de.mwmrs.nexura.core.admin.MediaUploads;
import de.mwmrs.nexura.core.ai.AiSettings;
import de.mwmrs.nexura.core.auth.KeyRing;
import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.site.SecurityTxt;
import io.quarkus.runtime.LaunchMode;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.runtime.configuration.MemorySize;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Refuses to start the web app in production without the settings that login, e-mails, sessions
 * and media depend on. Complements {@code ProductionConfigGuard} in core, which the importer shares.
 */
@Singleton
public class WebConfigGuard {

    /** Room for the multipart envelope and the text fields of an upload. */
    static final long MULTIPART_ENVELOPE = 64 * 1024;

    private static final Logger LOG = Logger.getLogger(WebConfigGuard.class);

    private final NexuraConfig config;
    private final long maxBodySize;

    WebConfigGuard(NexuraConfig config,
            @ConfigProperty(name = "quarkus.http.limits.max-body-size") MemorySize maxBodySize) {
        this.config = config;
        this.maxBodySize = maxBodySize.asLongValue();
    }

    void onStart(@Observes StartupEvent event) {
        // A malformed security.txt is refused in every mode, so it never reaches production.
        List<String> securityTxt = SecurityTxt.check(config.securityTxt());
        if (!securityTxt.isEmpty()) {
            throw new IllegalStateException("Invalid configuration: " + String.join("; ", securityTxt));
        }
        if (LaunchMode.current() != LaunchMode.NORMAL) {
            return;
        }
        if (config.ai().apiKey().filter(key -> !key.isBlank()).isPresent() && config.ai().model().isEmpty()) {
            LOG.warn("The OpenRouter key is set but nexura.ai.model is not: AI alt texts stay off");
        }
        if (config.securityTxt().contact().isEmpty()) {
            LOG.warn("nexura.security-txt.contact is not set, /.well-known/security.txt answers 404");
        }
        List<String> violations = check(config, maxBodySize);
        if (!violations.isEmpty()) {
            throw new IllegalStateException("Unsafe configuration for production: " + String.join("; ", violations));
        }
    }

    static List<String> check(NexuraConfig config, long maxBodySize) {
        List<String> violations = new ArrayList<>();
        Optional<String> baseUrl = config.site().baseUrl();
        if (baseUrl.isEmpty() || !isHttpsOrigin(baseUrl.get())) {
            violations.add("nexura.site.base-url must be an https URL without path, query or fragment");
        }
        if (config.mail().host().isEmpty() || config.mail().from().isEmpty()) {
            violations.add("nexura.mail.host and nexura.mail.from must be set");
        }
        NexuraConfig.Keys keys = config.keys();
        if (!KeyRing.isValid(keys.totp()) || !KeyRing.isValid(keys.ipHash()) || !KeyRing.isValid(keys.csrf())) {
            violations.add("the secrets totp_encryption_key, ip_hash_key and csrf_key must contain at least "
                    + "32 random bytes as hex");
        }
        NexuraConfig.Ai ai = config.ai();
        if (ai.model().isPresent() && !AiSettings.validModel(ai.model().get())) {
            violations.add("nexura.ai.model must name one fixed model as vendor/model, without OpenRouter routing");
        }
        if (ai.costLimit().signum() <= 0) {
            violations.add("nexura.ai.cost-limit must be greater than 0");
        }
        NexuraConfig.S3 s3 = config.media().s3();
        if (s3.accessKey().isEmpty() || s3.secretKey().isEmpty()) {
            violations.add("the secrets s3_access_key and s3_secret_key must be set");
        }
        if (config.media().maxUploadSize() + MULTIPART_ENVELOPE > maxBodySize) {
            violations.add("quarkus.http.limits.max-body-size must exceed nexura.media.max-upload-size by at least "
                    + MULTIPART_ENVELOPE + " bytes");
        }
        if (MediaUploads.PART_SIZE > maxBodySize) {
            violations.add("quarkus.http.limits.max-body-size must not be smaller than an upload part of "
                    + MediaUploads.PART_SIZE + " bytes");
        }
        if (config.media().maxAvSize() < 1
                || config.media().maxAvSize() > (long) MediaUploads.PART_SIZE * MediaUploads.MAX_PARTS) {
            violations.add("nexura.media.max-av-size must fit into " + MediaUploads.MAX_PARTS + " upload parts");
        }
        if (config.media().uploadParts() < 1) {
            violations.add("nexura.media.upload-parts must be at least 1");
        }
        return violations;
    }

    private static boolean isHttpsOrigin(String value) {
        try {
            URI uri = new URI(value);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null
                    && (uri.getRawPath() == null || uri.getRawPath().isEmpty() || uri.getRawPath().equals("/"))
                    && uri.getRawQuery() == null && uri.getRawFragment() == null;
        } catch (Exception e) {
            return false;
        }
    }
}
