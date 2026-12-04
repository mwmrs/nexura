package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;

/**
 * Figures of the admin overview (SPEC §15), each counted with the viewer's access conditions.
 * {@code redirects} is set for admins and editors, {@code users} and {@code system} for admins only.
 */
public record Overview(@NotNull ContentCounts posts, @NotNull ContentCounts pages, @NotNull MediaCounts media,
        @NotNull TermCounts terms, Long redirects, UserCounts users, SystemInfo system) {

    /** Content per status that the viewer sees in the admin. */
    public record ContentCounts(@NotNull Long published, @NotNull Long scheduled, @NotNull Long pending,
            @NotNull Long draft, @NotNull Long trash) {
    }

    /**
     * Media per kind in the viewer's library; {@code bytes} (stored size) and {@code missingAlt}
     * (images without alt text) only for admins and editors.
     */
    public record MediaCounts(@NotNull Long image, @NotNull Long audio, @NotNull Long video, @NotNull Long pdf,
            Long bytes, Long missingAlt) {
    }

    public record TermCounts(@NotNull Long categories, @NotNull Long tags) {
    }

    /**
     * Active accounts per role, plus deactivated ones, accounts locked after failed logins,
     * invitations not yet accepted (no password) and groups.
     */
    public record UserCounts(@NotNull Long admin, @NotNull Long editor, @NotNull Long author,
            @NotNull Long contributor, @NotNull Long member, @NotNull Long inactive, @NotNull Long locked,
            @NotNull Long invited, @NotNull Long groups) {
    }
}
