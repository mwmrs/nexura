/**
 * Events the application delivers to plugins (SPEC §12). They carry IDs and codes only;
 * plugins load anything else through services that apply the permissions of the current user.
 * Observe them with {@link de.mwmrs.nexura.plugin.ForPlugin}.
 */
package de.mwmrs.nexura.plugin.event;
