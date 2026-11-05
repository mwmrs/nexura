package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** All installed plugins, ordered by ID. */
public record PluginList(@NotNull List<PluginDetail> items) {
}
