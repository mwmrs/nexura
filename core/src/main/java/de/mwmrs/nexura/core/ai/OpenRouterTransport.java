package de.mwmrs.nexura.core.ai;

import java.io.IOException;
import java.util.Optional;

/** Sends one request to the fixed OpenRouter endpoint; tests replace it. */
public interface OpenRouterTransport {

    /** The HTTP answer: status, the {@code Retry-After} header and the body. */
    record Reply(int status, Optional<String> retryAfter, String body) {
    }

    Reply send(String json) throws IOException, InterruptedException;
}
