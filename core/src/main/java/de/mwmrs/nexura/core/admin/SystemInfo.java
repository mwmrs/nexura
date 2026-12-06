package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;

/**
 * What runs (admins only): the build of the server, when it started, Java, PostgreSQL, the
 * schema version (latest core migration), the object storage, the active theme and the plugins.
 *
 * @param builtAt {@code null} if the build left no time (e.g. dev mode without filtered resources)
 * @param schemaVersion {@code null} if Flyway's history could not be read
 */
public record SystemInfo(@NotNull String version, @NotNull String commit, OffsetDateTime builtAt,
        @NotNull OffsetDateTime startedAt, @NotNull String java, @NotNull String postgres, String schemaVersion,
        @NotNull StorageInfo storage, @NotNull ThemeInfo theme, @NotNull Long pluginsEnabled, @NotNull Long pluginsInstalled) {

    /**
     * The object storage (Garage) of the media.
     *
     * @param endpoint the configured S3 endpoint without user info, path, query or fragment
     * @param reachable whether the bucket answered with the app's key
     */
    public record StorageInfo(@NotNull String endpoint, @NotNull String bucket, @NotNull Boolean reachable) {
    }

    public record ThemeInfo(@NotNull String name, @NotNull String title, @NotNull String version) {
    }
}
