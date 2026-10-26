package de.mwmrs.nexura.core.theme;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TemplateResolverTest {

    @Test
    void postChainStartsWithOfferedLayout() {
        assertEquals(List.of("single-layout-wide-hero", "single-post-hallo", "single-post", "single", "index"),
                TemplateResolver.single("hallo", "wide-hero", Set.of("wide-hero", "no-sidebar")));
    }

    @Test
    void layoutNotOfferedByThemeIsIgnored() {
        assertEquals(List.of("single-post-hallo", "single-post", "single", "index"),
                TemplateResolver.single("hallo", "gibt-es-nicht", Set.of("wide-hero")));
        assertEquals(List.of("page-ueber-uns", "page", "index"), TemplateResolver.page("ueber-uns", "landing", Set.of()));
        assertEquals(List.of("page-ueber-uns", "page", "index"), TemplateResolver.page("ueber-uns", null, Set.of("landing")));
    }

    @Test
    void chainsFromSpec() {
        assertEquals(List.of("page-layout-landing", "page-angebot", "page", "index"),
                TemplateResolver.page("angebot", "landing", Set.of("landing")));
        assertEquals(List.of("category-news", "category", "archive", "index"), TemplateResolver.category("news"));
        assertEquals(List.of("tag-x", "tag", "archive", "index"), TemplateResolver.tag("x"));
        assertEquals(List.of("author", "archive", "index"), TemplateResolver.author());
        assertEquals(List.of("front-page", "home", "index"), TemplateResolver.frontPage(false));
        assertEquals(List.of("front-page-members", "front-page", "home", "index"), TemplateResolver.frontPage(true));
        assertEquals(List.of("search", "index"), TemplateResolver.search());
        assertEquals(List.of("404", "index"), TemplateResolver.notFound());
    }

    @Test
    void firstExistingTemplateWins() {
        Set<String> available = Set.of("single", "index");
        assertEquals("single", TemplateResolver.first(TemplateResolver.single("a", "wide-hero", Set.of("wide-hero")),
                available::contains));
        assertEquals("index", TemplateResolver.first(TemplateResolver.author(), Set.of("index")::contains));
    }
}
