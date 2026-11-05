package de.mwmrs.nexura.core.view;

import de.mwmrs.nexura.core.plugin.PluginRegistry;
import io.quarkus.qute.CompletedStage;
import io.quarkus.qute.EngineBuilder;
import io.quarkus.qute.EvalContext;
import io.quarkus.qute.ValueResolver;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.stream.Collectors;

/**
 * Resolves {@code content.<key>} for the content keys plugins declare (SPEC §12) from
 * {@link ContentView#extra()}. Only declared keys resolve, so strict rendering still reports a
 * misspelt property; a declared key of a disabled plugin is null.
 */
@ApplicationScoped
public class ContentExtrasResolver implements ValueResolver {

    private final Set<String> keys;

    // Only the registry: this bean is created while the engine is built, before anything needing the engine.
    ContentExtrasResolver(PluginRegistry registry) {
        this.keys = registry.all().stream().flatMap(plugin -> plugin.contentKeys().stream())
                .collect(Collectors.toUnmodifiableSet());
    }

    void register(@Observes EngineBuilder builder) {
        builder.addValueResolver(this);
    }

    @Override
    public boolean appliesTo(EvalContext context) {
        return context.getBase() instanceof ContentView && keys.contains(context.getName());
    }

    @Override
    public CompletionStage<Object> resolve(EvalContext context) {
        return CompletedStage.of(((ContentView) context.getBase()).extra().get(context.getName()));
    }
}
