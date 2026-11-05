package de.mwmrs.nexura.plugin;

import java.util.Map;

/**
 * Adds top-level values to the templates of the public site (SPEC §10.5, §12). The keys must
 * be declared as {@code templateKeys} in the descriptor; they are null while the plugin is
 * disabled and on pages where it returns nothing, so themes test them with {@code ??}.
 *
 * <p>Pages for guests are cached, so the result must depend only on the page, not on time or
 * request details. Values are strings, numbers, booleans, records annotated with
 * {@code @TemplateData}, or lists and maps of them; templates escape them.
 */
public interface TemplateDataContributor {

    Map<String, Object> contribute(PageContext page);
}
