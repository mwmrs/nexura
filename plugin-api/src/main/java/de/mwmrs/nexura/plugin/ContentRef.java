package de.mwmrs.nexura.plugin;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A post or page being rendered.
 *
 * @param id   null for content that has not been saved yet
 * @param type {@code post} or {@code page}
 * @param data what this plugin's {@link ContentAnalyzer} stored for it, empty if nothing yet
 */
public record ContentRef(Long id, String type, Map<String, Object> data) {

    public ContentRef {
        data = data == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(data));
    }
}
