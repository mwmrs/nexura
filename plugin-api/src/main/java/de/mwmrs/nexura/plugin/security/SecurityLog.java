package de.mwmrs.nexura.plugin.security;

import java.util.Map;

/**
 * The security audit log (SPEC §2.2). Entries have the type {@code plugin} and carry the plugin
 * ID, the event, the current user and the IP hash.
 */
public interface SecurityLog {

    /**
     * @param event   lower-case code, {@code [a-z][a-z0-9_]{0,39}}, e.g. {@code rate_limited}
     * @param details small values only; never texts, e-mail addresses or tokens
     */
    void record(String pluginId, String event, Map<String, ?> details);
}
