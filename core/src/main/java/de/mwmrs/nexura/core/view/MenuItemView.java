package de.mwmrs.nexura.core.view;

import io.quarkus.qute.TemplateData;
import java.util.List;

/** A menu item the viewer may see; {@code current} marks the page being shown. */
@TemplateData
public record MenuItemView(String label, String url, boolean newTab, boolean external, boolean current,
        List<MenuItemView> children) {

    public MenuItemView {
        children = List.copyOf(children);
    }

    /** The network the address belongs to, for an icon ({@link SocialNetwork}). */
    public String icon() {
        return SocialNetwork.of(url);
    }
}
