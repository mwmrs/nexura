package de.mwmrs.nexura.core.ai;

import jakarta.enterprise.context.ApplicationScoped;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * The real connection (#101): HTTPS to the fixed host {@code openrouter.ai}, no redirects, limited
 * time and answer size. Only the API key goes along, no referrer or site name.
 */
@ApplicationScoped
public class HttpOpenRouterTransport implements OpenRouterTransport {

    static final int MAX_ANSWER = 1024 * 1024;

    private final AiSettings settings;
    private final HttpClient client;

    HttpOpenRouterTransport(AiSettings settings) {
        this.settings = settings;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public Reply send(String json) throws IOException, InterruptedException {
        String key = settings.apiKey().orElseThrow(() -> new IllegalStateException("No OpenRouter API key"));
        HttpRequest request = HttpRequest.newBuilder(URI.create(OpenRouterProtocol.URL))
                .timeout(settings.config().timeout())
                .header("Authorization", "Bearer " + key)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        byte[] body;
        try (InputStream in = response.body()) {
            body = in.readNBytes(MAX_ANSWER + 1);
        }
        if (body.length > MAX_ANSWER) {
            throw new IOException("OpenRouter answer exceeds " + MAX_ANSWER + " bytes");
        }
        return new Reply(response.statusCode(), response.headers().firstValue("Retry-After"),
                new String(body, StandardCharsets.UTF_8));
    }
}
