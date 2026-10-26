package de.mwmrs.nexura.core.theme;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The template hierarchy (SPEC §8.2): candidate template names in order, the first one the
 * theme provides wins. A layout variant the theme does not offer is ignored.
 */
public final class TemplateResolver {

    /** Account templates; a theme may provide them, otherwise the built-in defaults are used. */
    public static final Set<String> AUTH_TEMPLATES = Set.of("login", "account", "password-reset");

    private TemplateResolver() {
    }

    public static List<String> single(String slug, String layout, Set<String> postLayouts) {
        List<String> chain = new ArrayList<>();
        if (layout != null && postLayouts.contains(layout)) {
            chain.add("single-layout-" + layout);
        }
        chain.addAll(List.of("single-post-" + slug, "single-post", "single", "index"));
        return chain;
    }

    public static List<String> page(String slug, String layout, Set<String> pageLayouts) {
        List<String> chain = new ArrayList<>();
        if (layout != null && pageLayouts.contains(layout)) {
            chain.add("page-layout-" + layout);
        }
        chain.addAll(List.of("page-" + slug, "page", "index"));
        return chain;
    }

    public static List<String> category(String slug) {
        return List.of("category-" + slug, "category", "archive", "index");
    }

    public static List<String> tag(String slug) {
        return List.of("tag-" + slug, "tag", "archive", "index");
    }

    public static List<String> author() {
        return List.of("author", "archive", "index");
    }

    public static List<String> frontPage(boolean members) {
        return members
                ? List.of("front-page-members", "front-page", "home", "index")
                : List.of("front-page", "home", "index");
    }

    public static List<String> search() {
        return List.of("search", "index");
    }

    public static List<String> notFound() {
        return List.of("404", "index");
    }

    public static List<String> error() {
        return List.of("error", "index");
    }

    public static String first(List<String> chain, Predicate<String> exists) {
        return chain.stream().filter(exists).findFirst().orElse(chain.getLast());
    }
}
