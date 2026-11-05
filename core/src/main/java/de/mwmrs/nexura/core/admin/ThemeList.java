package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** All themes that can be activated, built-in ones first, then the installed ones by name. */
public record ThemeList(@NotNull List<ThemeDetail> items) {
}
