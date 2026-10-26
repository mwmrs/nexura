package de.mwmrs.nexura.core.widget;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** All widget types known to the application, by ID. */
@ApplicationScoped
public class WidgetTypes {

    private final Map<String, WidgetType> types;

    WidgetTypes(Instance<WidgetType> types) {
        this.types = types.stream().collect(Collectors.toUnmodifiableMap(WidgetType::id, Function.identity()));
    }

    public Optional<WidgetType> find(String id) {
        return Optional.ofNullable(types.get(id));
    }
}
