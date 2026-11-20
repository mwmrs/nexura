package de.mwmrs.nexura.importer.steps;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.setting.SiteSettings;
import de.mwmrs.nexura.importer.wp.WpTerm;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WpMappingTest {

    @Test
    void mapsRolesToTheHighest() {
        assertEquals(Optional.of(Role.ADMIN), WpRoles.highest(List.of("subscriber", "administrator")));
        assertEquals(Optional.of(Role.EDITOR), WpRoles.highest(List.of("author", "shop_manager", "editor")));
        assertEquals(Optional.of(Role.MEMBER), WpRoles.highest(List.of("subscriber")));
        assertEquals(Optional.of(Role.CONTRIBUTOR), WpRoles.highest(List.of("contributor")));
        assertTrue(WpRoles.highest(List.of("shop_manager")).isEmpty());
        assertTrue(WpRoles.highest(List.of()).isEmpty());
    }

    @Test
    void mapsOnlyMatchingPermalinkStructures() {
        assertEquals(Optional.of(SiteSettings.PATTERN_DATE), WpPermalinks.pattern("/%year%/%monthnum%/%postname%/"));
        assertEquals(Optional.of(SiteSettings.PATTERN_SLUG), WpPermalinks.pattern("/%postname%/"));
        assertEquals(Optional.of(SiteSettings.PATTERN_SLUG), WpPermalinks.pattern("/%postname%"));
        assertEquals(Optional.of(SiteSettings.PATTERN_BLOG), WpPermalinks.pattern("/blog/%postname%/"));
        assertTrue(WpPermalinks.pattern("/%year%/%monthnum%/%day%/%postname%/").isEmpty());
        assertTrue(WpPermalinks.pattern("/index.php/%postname%/").isEmpty());
        assertTrue(WpPermalinks.pattern("").isEmpty());
        assertTrue(WpPermalinks.pattern(null).isEmpty());
    }

    @Test
    void makesTermSlugsValid() {
        assertEquals("groessere-projekte", TermsStep.slug(term("gr%c3%b6%c3%9fere-projekte", "Größere Projekte")));
        assertEquals("cafe", TermsStep.slug(term("caf%c3%a9", "Café")));
        assertEquals("kunst-kultur", TermsStep.slug(term("kunst-kultur", "Kunst &amp; Kultur")));
        assertEquals("aus-dem-namen", TermsStep.slug(term("%f0%9f%98%80", "Aus dem Namen")));
        assertEquals("begriff-7", TermsStep.slug(term("", "😀")));
    }

    @Test
    void parsesRegistrationTimes() {
        assertEquals("2015-03-01T10:00Z", UsersStep.registered("2015-03-01 10:00:00").toString());
        assertNull(UsersStep.registered("0000-00-00 00:00:00"));
        assertNull(UsersStep.registered("gestern"));
        assertNull(UsersStep.registered(null));
    }

    private static WpTerm term(String slug, String name) {
        return new WpTerm(7, 7, "category", name, slug, "", 0);
    }
}
