package de.mwmrs.nexura.plugin;

import jakarta.enterprise.util.AnnotationLiteral;
import jakarta.inject.Qualifier;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Qualifies an observer of a Nexura event with the ID of the plugin it belongs to. The
 * application delivers each event once to every enabled plugin, so a disabled plugin receives
 * nothing. Observers must use the plugin's own ID and {@code during = TransactionPhase.AFTER_SUCCESS}:
 * they run after the change has been committed and cannot undo it. Startup fails otherwise.
 *
 * <pre>{@code
 * void onSaved(@Observes(during = TransactionPhase.AFTER_SUCCESS) @ForPlugin("reading-time") ContentSaved event)
 * }</pre>
 */
@Qualifier
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.PARAMETER, ElementType.FIELD, ElementType.METHOD, ElementType.TYPE})
public @interface ForPlugin {

    /** The plugin ID from the descriptor. */
    String value();

    /** For firing events programmatically. */
    final class Literal extends AnnotationLiteral<ForPlugin> implements ForPlugin {

        private static final long serialVersionUID = 1L;

        private final String value;

        private Literal(String value) {
            this.value = value;
        }

        public static Literal of(String pluginId) {
            return new Literal(pluginId);
        }

        @Override
        public String value() {
            return value;
        }
    }
}
