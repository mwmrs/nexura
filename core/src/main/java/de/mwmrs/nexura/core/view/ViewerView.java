package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;

/** Who is looking: no IDs, e-mail addresses or other sensitive data (SPEC §10.5). */
@TemplateData
public record ViewerView(boolean authenticated, String displayName, String role) {

    public static final ViewerView ANONYMOUS = new ViewerView(false, null, null);
}
