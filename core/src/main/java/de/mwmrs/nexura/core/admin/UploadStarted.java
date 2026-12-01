package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * An upload that waits for its parts, numbered from 1.
 *
 * @param partSize size of every part in bytes; only the last one is smaller if there is a rest
 */
public record UploadStarted(@NotNull UUID id, @NotNull Integer partSize) {
}
