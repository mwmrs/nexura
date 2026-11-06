package de.mwmrs.nexura.plugins.comments;

import de.mwmrs.nexura.plugin.PluginSettings;
import java.util.Map;
import java.util.Set;

/** Constants and settings of the plugin. */
final class Comments {

    static final String ID = "comments";
    static final String FORM_ACTION = "/api/v1/plugins/comments/comments";
    static final String MODERATION = "/api/v1/plugins/comments/moderation";
    /** The moderation page below {@code /admin} (descriptor: {@code adminPages}). */
    static final String ADMIN_PAGE = "/plugin/comments/moderation";
    /** Roles whose comments are visible at once: they moderate anyway. */
    static final Set<String> MODERATOR_ROLES = Set.of("admin", "editor");

    /** The plugin settings from the descriptor, with defaults applied. */
    record Settings(boolean enabled, boolean autoApprove, int maxDepth, int maxLength, int maxLinks, int minSeconds,
            int perUserPerHour, int perIpPerHour, boolean notifyModerators) {

        static Settings of(PluginSettings settings) {
            Map<String, Object> values = settings.of(ID);
            return new Settings(
                    bool(values, "enabled", true),
                    bool(values, "autoApprove", false),
                    integer(values, "maxDepth", 3),
                    integer(values, "maxLength", 5000),
                    integer(values, "maxLinks", 2),
                    integer(values, "minSeconds", 3),
                    integer(values, "perUserPerHour", 10),
                    integer(values, "perIpPerHour", 30),
                    bool(values, "notify", false));
        }

        private static boolean bool(Map<String, Object> values, String key, boolean fallback) {
            return values.get(key) instanceof Boolean value ? value : fallback;
        }

        private static int integer(Map<String, Object> values, String key, int fallback) {
            return values.get(key) instanceof Number value ? value.intValue() : fallback;
        }
    }

    /** Purpose of the render stamp of a content's form. */
    static String stampPurpose(long contentId) {
        return ID + ":" + contentId;
    }

    private Comments() {
    }
}
