package de.mwmrs.nexura.core.plugin;

/** A plugin is unusable: invalid descriptor, extension or migration. Stops the application at startup. */
public class PluginException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public PluginException(String message) {
        super(message);
    }

    public PluginException(String message, Throwable cause) {
        super(message, cause);
    }
}
