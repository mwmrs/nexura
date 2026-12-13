package de.mwmrs.nexura.core.auth;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The security audit log (SPEC §2.2, table {@code security_event}, append-only for the app role).
 * Events are written in their own transaction, so that a failed login is recorded even when the
 * surrounding work rolls back. Details never contain passwords, codes, tokens or e-mail addresses.
 */
@ApplicationScoped
public class SecurityEvents {

    public enum Type {
        LOGIN_SUCCESS, LOGIN_FAILURE, ACCOUNT_LOCKED, LOGOUT,
        MFA_SUCCESS, MFA_FAILURE, MFA_ENABLED, MFA_DISABLED, RECOVERY_CODE_USED, RECOVERY_CODES_REGENERATED,
        REAUTH_SUCCESS, REAUTH_FAILURE,
        PASSWORD_CHANGED, SESSION_REVOKED, SESSIONS_REVOKED, DEVICE_TRUSTED, TRUSTED_DEVICES_REVOKED,
        API_TOKEN_CREATED, API_TOKEN_REVOKED, API_TOKENS_REVOKED,
        PASSWORD_RESET_REQUESTED, PASSWORD_RESET_COMPLETED, EMAIL_CHANGE_REQUESTED, EMAIL_CHANGED,
        INVITE_SENT, INVITE_ACCEPTED, BOOTSTRAP_ADMIN,
        CONTENT_ACCESS_CHANGED, CONTENT_ACL_CHANGED, CONTENT_DELETED,
        USER_CREATED, USER_IMPORTED, USER_UPDATED, ROLE_CHANGED, USER_ACTIVATED, USER_DEACTIVATED, USER_UNLOCKED, USER_DELETED,
        MFA_RESET,
        GROUP_CREATED, GROUP_UPDATED, GROUP_MEMBERS_CHANGED, GROUP_DELETED,
        MEDIA_REJECTED, MEDIA_DELETED,
        PLUGIN_ENABLED, PLUGIN_DISABLED, PLUGIN_SETTINGS_CHANGED,
        THEME_ACTIVATED, THEME_SETTINGS_CHANGED, SITE_ICON_CHANGED,
        AI_RUN_STARTED,
        /** An event reported by a plugin; details carry {@code plugin} and {@code event}. */
        PLUGIN;

        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern PLUGIN_EVENT = Pattern.compile("[a-z][a-z0-9_]{0,39}");

    private final EntityManager entityManager;

    SecurityEvents(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    public void record(Type type, Long userId, String ipHash) {
        record(type, userId, ipHash, Map.of());
    }

    /**
     * Records an event of a plugin as type {@code plugin}. The event code must match
     * {@code [a-z][a-z0-9_]{0,39}}; {@code plugin} and {@code event} win over equally named details.
     */
    public void recordPlugin(String pluginId, String event, Long userId, String ipHash, Map<String, ?> details) {
        if (event == null || !PLUGIN_EVENT.matcher(event).matches()) {
            throw new IllegalArgumentException("invalid plugin event: " + event);
        }
        Map<String, Object> all = new LinkedHashMap<>(details == null ? Map.of() : details);
        all.put("plugin", pluginId);
        all.put("event", event);
        record(Type.PLUGIN, userId, ipHash, all);
    }

    public void record(Type type, Long userId, String ipHash, Map<String, ?> details) {
        String json;
        try {
            json = JSON.writeValueAsString(details);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
        QuarkusTransaction.requiringNew().run(() -> entityManager.createNativeQuery(
                        "INSERT INTO security_event (type, user_id, ip_hash, details) VALUES (?1, cast(?2 AS bigint), cast(?3 AS text), cast(?4 AS jsonb))")
                .setParameter(1, type.code())
                .setParameter(2, userId)
                .setParameter(3, ipHash)
                .setParameter(4, json)
                .executeUpdate());
    }
}
