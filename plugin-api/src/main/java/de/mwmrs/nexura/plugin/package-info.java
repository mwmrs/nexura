/**
 * Public API for Nexura build-time plugins.
 *
 * <p>Everything in this package and its subpackages is a stable contract: changes must stay
 * backwards compatible within a major version. This module must not depend on any other
 * Nexura module. Plugins depend on this module only, never on {@code core} directly.
 *
 * <p>Extension points (events, render filters, template data contributors) follow in M6.
 */
package de.mwmrs.nexura.plugin;
