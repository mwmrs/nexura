package de.mwmrs.nexura.app.testing;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.mwmrs.nexura.core.ai.OpenRouterTransport;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stands in for OpenRouter in all tests (#101): records each request and answers with the queued
 * replies, then with a fixed text. Nothing leaves the machine.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FakeOpenRouter implements OpenRouterTransport {

    public static final String DEFAULT_TEXT = "Ein Bild aus dem Test";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ConcurrentLinkedDeque<Reply> replies = new ConcurrentLinkedDeque<>();
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final ConcurrentLinkedDeque<Runnable> hooks = new ConcurrentLinkedDeque<>();

    @Override
    public Reply send(String json) {
        requests.add(json);
        Runnable hook = hooks.poll();
        if (hook != null) {
            hook.run();
        }
        Reply reply = replies.poll();
        return reply != null ? reply : text(DEFAULT_TEXT, "0.0001");
    }

    /** Queues answers for the next requests. */
    public void answer(Reply... next) {
        replies.addAll(List.of(next));
    }

    /** Runs once while the next request waits for its answer, e.g. to change data meanwhile. */
    public void whenAsked(Runnable hook) {
        hooks.add(hook);
    }

    public void reset() {
        hooks.clear();
        replies.clear();
        requests.clear();
    }

    public List<JsonNode> requests() {
        return requests.stream().map(FakeOpenRouter::parse).toList();
    }

    /** A successful answer; {@code cost} null leaves the cost out. */
    public static Reply text(String alt, String cost) {
        String usage = cost == null ? "{\"prompt_tokens\":800,\"completion_tokens\":12}"
                : "{\"prompt_tokens\":800,\"completion_tokens\":12,\"cost\":" + cost + "}";
        try {
            return new Reply(200, Optional.empty(), "{\"choices\":[{\"message\":{\"content\":"
                    + JSON.writeValueAsString(alt) + "}}],\"usage\":" + usage + "}");
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Reply status(int status, String retryAfter) {
        return new Reply(status, Optional.ofNullable(retryAfter), "{\"error\":{\"code\":" + status + "}}");
    }

    private static JsonNode parse(String json) {
        try {
            return JSON.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
