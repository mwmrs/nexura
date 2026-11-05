package de.mwmrs.nexura.plugin;

import java.util.Map;

/**
 * Adds values to {@code content} in templates (SPEC §12), e.g. {@code content.readingTime}.
 * The keys must be declared as {@code contentKeys} in the descriptor. While the plugin is
 * disabled they are null, so themes test them with {@code ??}:
 * {@code {#if content.readingTime??}…{/if}}.
 *
 * <p>Values are strings, numbers, booleans, or lists and maps of them; templates escape them.
 */
public interface ContentDataContributor {

    Map<String, Object> contribute(ContentRef content);
}
