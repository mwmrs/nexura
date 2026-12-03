package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * The API tokens of a user that have not expired, newest first.
 *
 * @param allowed the user's role may hold tokens (author, contributor)
 */
public record ApiTokenList(@NotNull List<ApiTokenSummary> items, @NotNull Boolean allowed) {
}
