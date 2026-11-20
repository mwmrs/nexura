package de.mwmrs.nexura.importer.wp;

import java.util.List;

/**
 * A row of {@code wp_users} with the roles from {@code wp_capabilities}.
 *
 * @param roles        role names whose capability flag is true; empty if none or unreadable
 * @param capabilities null if the user has no capabilities row, otherwise the raw meta value
 * @param registered   {@code user_registered} as text ({@code yyyy-MM-dd HH:mm:ss}, UTC)
 */
public record WpUser(
        long id,
        String login,
        String email,
        String nicename,
        String displayName,
        String registered,
        String passwordHash,
        List<String> roles,
        String capabilities) {
}
