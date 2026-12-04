package de.mwmrs.nexura.core.ai;

import de.mwmrs.nexura.core.config.NexuraConfig;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Whether the AI provider can be used (#101). Without an API key or with a missing or invalid
 * model the feature is not configured, and the server refuses every call.
 */
@ApplicationScoped
public class AiSettings {

    /** {@code vendor/model}, optionally with a variant; no routing such as {@code openrouter/auto} or {@code ~vendor/…}. */
    private static final Pattern MODEL = Pattern.compile("[a-z0-9][a-z0-9._-]*/[A-Za-z0-9._-]+(:[a-z0-9-]+)?");

    private final NexuraConfig.Ai config;

    AiSettings(NexuraConfig config) {
        this.config = config.ai();
    }

    public boolean hasKey() {
        return config.apiKey().filter(key -> !key.isBlank()).isPresent();
    }

    public boolean hasModel() {
        return config.model().filter(AiSettings::validModel).isPresent();
    }

    public boolean configured() {
        return hasKey() && hasModel();
    }

    /** The model, if it is valid. */
    public Optional<String> model() {
        return config.model().filter(AiSettings::validModel);
    }

    Optional<String> apiKey() {
        return config.apiKey().filter(key -> !key.isBlank()).map(String::strip);
    }

    public NexuraConfig.Ai config() {
        return config;
    }

    /** A fixed model of one vendor; OpenRouter's own routers are not. */
    public static boolean validModel(String model) {
        return model != null && MODEL.matcher(model).matches() && !model.startsWith("openrouter/");
    }
}
