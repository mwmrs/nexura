package de.mwmrs.nexura.plugin;

import java.time.ZoneId;
import java.util.Locale;

/** Settings of the site that plugins need to format output like the core does. */
public interface SiteSettingsInfo {

    ZoneId timezone();

    Locale locale();
}
