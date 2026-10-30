package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/** A group with its members, ordered by display name. {@code version} is also sent as {@code ETag}. */
public record GroupDetail(@NotNull Long id, @NotNull String name, String description,
        @NotNull List<GroupMember> members, @NotNull Long version) {
}
