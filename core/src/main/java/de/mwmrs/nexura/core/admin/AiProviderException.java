package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.ai.OpenRouterProtocol.Kind;
import java.time.Duration;
import java.util.Optional;

/** The AI provider did not deliver a text (#101): invalid key, no credits, rate limit or another error. */
public class AiProviderException extends RuntimeException {

    private final Kind kind;
    private final Optional<Duration> retryAfter;

    public AiProviderException(Kind kind, Optional<Duration> retryAfter) {
        super("AI provider failed: " + kind);
        this.kind = kind;
        this.retryAfter = retryAfter;
    }

    public Kind kind() {
        return kind;
    }

    public Optional<Duration> retryAfter() {
        return retryAfter;
    }
}
