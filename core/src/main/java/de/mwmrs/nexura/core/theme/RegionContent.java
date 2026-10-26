package de.mwmrs.nexura.core.theme;

/** Rendered widgets of a region, read by {@code {#region 'name' /}}. Data key: {@code regions}. */
public interface RegionContent {

    /** HTML of all widgets in the region the viewer may see; empty if there are none. */
    String html(String region);
}
