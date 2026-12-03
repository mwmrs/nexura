package de.mwmrs.nexura.core.admin;

/**
 * A new API token (SPEC §13.6).
 *
 * @param name what the token is for, e.g. "n8n FamZ-Redakteur"
 * @param days validity in days, 1 to 365
 */
public record ApiTokenInput(String name, Integer days) {
}
