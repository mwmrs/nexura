package de.mwmrs.nexura.core.link;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.mwmrs.nexura.core.content.Content;
import de.mwmrs.nexura.core.content.ContentType;
import de.mwmrs.nexura.core.setting.SiteSettings;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PermalinksTest {

    private static SiteSettings site(String pattern) {
        return new SiteSettings("t", "", ZoneId.of("Europe/Berlin"), Locale.GERMANY, "posts", "none", 10, pattern,
                "default", null);
    }

    private static Content post() {
        Content post = new Content();
        post.type = ContentType.POST;
        post.slug = "hallo";
        // 23:30 UTC on 31 January is already February in Berlin.
        post.publishedAt = OffsetDateTime.parse("2026-01-31T23:30:00Z");
        return post;
    }

    @Test
    void postUrlsFollowPatternInSiteTimezone() {
        assertEquals("/2026/02/hallo", Permalinks.post(post(), site(SiteSettings.PATTERN_DATE)));
        assertEquals("/hallo", Permalinks.post(post(), site(SiteSettings.PATTERN_SLUG)));
        assertEquals("/blog/hallo", Permalinks.post(post(), site(SiteSettings.PATTERN_BLOG)));
    }

    @Test
    void parsesOnlyTheConfiguredPattern() {
        assertEquals(Optional.of(new Permalinks.PostPath("hallo", 2026, 2)),
                Permalinks.parsePost(List.of("2026", "02", "hallo"), site(SiteSettings.PATTERN_DATE)));
        assertEquals(Optional.empty(), Permalinks.parsePost(List.of("hallo"), site(SiteSettings.PATTERN_DATE)));
        assertEquals(Optional.empty(), Permalinks.parsePost(List.of("26", "2", "hallo"), site(SiteSettings.PATTERN_DATE)));
        assertEquals(Optional.of(new Permalinks.PostPath("hallo", null, null)),
                Permalinks.parsePost(List.of("blog", "hallo"), site(SiteSettings.PATTERN_BLOG)));
        assertEquals(Optional.empty(), Permalinks.parsePost(List.of("blog", "hallo"), site(SiteSettings.PATTERN_SLUG)));
    }

    @Test
    void pagedUrls() {
        assertEquals("/", Permalinks.paged("/", 1));
        assertEquals("/page/2", Permalinks.paged("/", 2));
        assertEquals("/category/x/page/3", Permalinks.paged("/category/x", 3));
    }
}
