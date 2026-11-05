package de.mwmrs.nexura.plugin.event;

/**
 * An account was created (invitation or first administrator).
 *
 * @param role {@code admin}, {@code editor}, {@code author}, {@code contributor} or {@code member}
 */
public record UserCreated(long id, String role) {
}
