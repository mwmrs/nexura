package de.mwmrs.nexura.core.admin;

import jakarta.validation.constraints.NotNull;

/**
 * The content or term a menu item points to. Content the viewer does not see in the admin is
 * reported like deleted content: {@code missing}, without title (SPEC §6.3).
 *
 * @param kind   {@code post}, {@code page}, {@code category} or {@code tag}; null when missing
 * @param status the content's status; null for terms and when missing
 */
public record MenuTarget(String title, String kind, String status, @NotNull Boolean missing) {

    static final MenuTarget MISSING = new MenuTarget(null, null, null, true);
}
