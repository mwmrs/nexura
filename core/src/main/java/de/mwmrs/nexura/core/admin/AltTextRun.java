package de.mwmrs.nexura.core.admin;

import com.fasterxml.jackson.annotation.JsonValue;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Locale;

/**
 * A background run for missing alt texts (#101). {@code processed} counts the images handled,
 * {@code written} the texts saved and {@code failed} the images without a text; costs are in USD.
 */
public record AltTextRun(@NotNull Long id, @NotNull RunStatus status, RunPauseReason pauseReason, @NotNull String model,
        @NotNull BigDecimal costLimit, @NotNull BigDecimal costSpent, @NotNull Integer total, @NotNull Integer processed,
        @NotNull Integer written, @NotNull Integer failed, @NotNull OffsetDateTime startedAt,
        OffsetDateTime finishedAt) {

    public enum RunStatus {
        RUNNING, PAUSED, DONE, LIMIT_REACHED, CANCELLED;

        @JsonValue
        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }

        static RunStatus of(String code) {
            return valueOf(code.toUpperCase(Locale.ROOT));
        }
    }

    /** Why a run waits; it goes on only when an admin resumes it. */
    public enum RunPauseReason {
        /** An admin paused it. */
        ADMIN,
        /** 401 from the provider. */
        KEY_INVALID,
        /** 402 from the provider. */
        NO_CREDITS,
        /** An answer without its cost; the run cannot keep to its limit. */
        COST_UNKNOWN,
        /** Several requests in a row failed. */
        ERRORS,
        /** Key or model were removed from the configuration. */
        NOT_CONFIGURED;

        @JsonValue
        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }

        static RunPauseReason of(String code) {
            return code == null ? null : valueOf(code.toUpperCase(Locale.ROOT));
        }
    }
}
