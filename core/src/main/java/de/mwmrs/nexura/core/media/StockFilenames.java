package de.mwmrs.nexura.core.media;

import java.util.List;
import java.util.Locale;

/**
 * File names that photo agencies give their downloads (#101). The library offers them as a filter
 * because such pictures rarely show private persons and can usually be sent to the AI provider.
 */
public final class StockFilenames {

    /** Lower-case parts of a file name; each one marks a stock photo. */
    public static final List<String> MARKERS = List.of("unsplash", "pixabay", "pexels", "shutterstock",
            "adobestock", "istock", "gettyimages", "depositphotos", "freepik", "stocksnap");

    private StockFilenames() {
    }

    /** Whether the name contains one of the {@link #MARKERS}, case ignored. */
    public static boolean matches(String filename) {
        String name = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        return MARKERS.stream().anyMatch(name::contains);
    }

    /**
     * The same test in HQL for a medium with the given alias. The markers are constants without
     * wildcards, so they are written into the query.
     */
    public static String hql(String alias) {
        StringBuilder condition = new StringBuilder("(");
        for (String marker : MARKERS) {
            if (condition.length() > 1) {
                condition.append(" or ");
            }
            condition.append("lower(").append(alias).append(".originalFilename) like '%").append(marker).append("%'");
        }
        return condition.append(')').toString();
    }
}
