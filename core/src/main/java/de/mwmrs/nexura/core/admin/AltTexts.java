package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.access.Viewer;
import de.mwmrs.nexura.core.admin.AiUnavailableException.Reason;
import de.mwmrs.nexura.core.ai.AiSettings;
import de.mwmrs.nexura.core.ai.AltTextContext;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Failure;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Kind;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Outcome;
import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Text;
import de.mwmrs.nexura.core.ai.OpenRouterTransport;
import de.mwmrs.nexura.core.media.ImageProcessor;
import de.mwmrs.nexura.core.media.Media;
import de.mwmrs.nexura.core.media.MediaBusyException;
import de.mwmrs.nexura.core.media.MediaStorage;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import org.jboss.logging.Logger;

/**
 * AI suggestions for alt texts (#101, SPEC §11). Only admins ask; only images with AI processing
 * allowed and without a person's alt text are sent, as a WebP of at most {@link #BOX} pixels with
 * the context from {@link AltTextContext}. Every request is logged with model and cost.
 */
@ApplicationScoped
public class AltTexts {

    /** Requests and their cost; the run log of SPEC §11. */
    static final Logger LOG = Logger.getLogger("nexura.ai");

    /** Longer side of the image sent to the provider. */
    static final int BOX = 1024;

    /** What is sent for one medium, read in a transaction before the request. */
    record Candidate(long id, UUID publicId, String storageKey, String context) {
    }

    private final EntityManager entityManager;
    private final AiSettings settings;
    private final AltTextContext context;
    private final OpenRouterTransport transport;
    private final MediaStorage storage;
    private final ImageProcessor images;

    AltTexts(EntityManager entityManager, AiSettings settings, AltTextContext context,
            OpenRouterTransport transport, MediaStorage storage, ImageProcessor images) {
        this.entityManager = entityManager;
        this.settings = settings;
        this.context = context;
        this.transport = transport;
        this.storage = storage;
        this.images = images;
    }

    /** A suggestion for one medium; it is shown to the admin and saved only when taken over. */
    public AltSuggestion suggest(Viewer viewer, UUID id) {
        if (!viewer.isAuthenticated() || !viewer.isAdmin()) {
            throw new ActionForbiddenException("suggest alt texts");
        }
        if (!settings.configured()) {
            throw new AiUnavailableException(Reason.NOT_CONFIGURED);
        }
        Candidate candidate = QuarkusTransaction.requiringNew().call(() -> candidate(id));
        Outcome outcome = describe(candidate);
        log(outcome, candidate, "user " + viewer.userId());
        if (outcome instanceof Text text) {
            return new AltSuggestion(text.alt());
        }
        Failure failure = (Failure) outcome;
        throw new AiProviderException(failure.kind(), failure.retryAfter());
    }

    private Candidate candidate(UUID id) {
        Media media = entityManager.createQuery("from Media m where m.publicId = :id and m.deletedAt is null",
                        Media.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst()
                .orElseThrow(() -> new UnknownRecordException("media"));
        if (!media.format.isImage() || !media.aiAllowed) {
            throw new AiUnavailableException(Reason.NOT_ALLOWED);
        }
        if (media.altText != null && !media.altText.isBlank() && !media.altAi) {
            throw new AiUnavailableException(Reason.HAS_ALT);
        }
        return candidate(media);
    }

    /** What is sent for this medium; inside a transaction. */
    Candidate candidate(Media media) {
        return new Candidate(media.id, media.publicId, media.storageKey,
                context.of(media.id, media.publicId, media.caption));
    }

    String model() {
        return settings.model().orElseThrow();
    }

    /**
     * Scales the image and asks the provider; outside any transaction. A missing or damaged file,
     * a storage or a connection error is a {@link Kind#FAILED} failure; a busy image worker is thrown.
     */
    Outcome describe(Candidate candidate) {
        byte[] webp;
        try {
            Optional<byte[]> original = storage.get(candidate.storageKey());
            if (original.isEmpty()) {
                return new Failure(Kind.FAILED, Optional.empty(), "file missing");
            }
            webp = images.fit(original.get(), BOX);
        } catch (MediaBusyException e) {
            throw e;
        } catch (RuntimeException e) {
            // A damaged file or a storage error: this image fails, a run goes on with the next.
            return new Failure(Kind.FAILED, Optional.empty(), e.getClass().getSimpleName());
        }
        String request = OpenRouterProtocol.request(model(), candidate.context(), webp);
        try {
            return OpenRouterProtocol.read(transport.send(request));
        } catch (IOException e) {
            return new Failure(Kind.FAILED, Optional.empty(), e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Failure(Kind.FAILED, Optional.empty(), "interrupted");
        }
    }

    /** One line per request: medium, model, outcome, cost and tokens, and who asked. */
    void log(Outcome outcome, Candidate candidate, String origin) {
        String model = settings.model().orElse("-");
        if (outcome instanceof Text text) {
            LOG.infof("Alt text for medium %s by %s (%s): cost %s, %d prompt and %d completion tokens",
                    candidate.publicId(), model, origin, text.cost().map(Object::toString).orElse("unknown"),
                    text.promptTokens(), text.completionTokens());
        } else if (outcome instanceof Failure failure) {
            LOG.warnf("No alt text for medium %s by %s (%s): %s (%s)", candidate.publicId(), model, origin,
                    failure.kind(), failure.detail());
        }
    }
}
