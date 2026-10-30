package de.mwmrs.nexura.core.admin;

import de.mwmrs.nexura.core.term.Taxonomy;
import jakarta.validation.constraints.NotNull;

/**
 * A category or tag for the admin. {@code version} is also sent as {@code ETag}.
 *
 * @param posts number of live posts with this term that the viewer may read (SPEC §6.3)
 */
public record TermDetail(@NotNull Long id, @NotNull Taxonomy taxonomy, @NotNull String name, @NotNull String slug,
        String description, Long parentId, @NotNull Long posts, @NotNull Long version) {
}
