package de.mwmrs.nexura.core.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The icon of a menu address comes from its host (and for some networks its path). */
class SocialNetworkTest {

    @ParameterizedTest
    @CsvSource({
        "https://www.instagram.com/famz/, instagram",
        "https://facebook.com/famz, facebook",
        "https://m.facebook.com/famz, facebook",
        "https://fb.com/famz, facebook",
        "https://www.youtube.com/@famz, youtube",
        "https://youtu.be/abc, youtube",
        "https://mastodon.social/@famz, mastodon",
        "https://chaos.social/@famz, mastodon",
        "https://social.example/@famz/, mastodon",
        "https://bsky.app/profile/famz.bsky.social, bluesky",
        "https://x.com/famz, x",
        "https://twitter.com/famz, x",
        "https://www.tiktok.com/@famz, tiktok",
        "https://www.linkedin.com/company/famz, linkedin",
        "https://whatsapp.com/channel/0029Va, whatsapp",
        "https://www.whatsapp.com/channel/0029Va, whatsapp",
        "https://www.threads.net/@famz, threads",
        "https://www.threads.com/@famz, threads",
        "https://famz.substack.com/, substack",
        "https://substack.com/@famz, substack",
        "/feed, rss",
        "/category/politik/feed, rss",
        "HTTPS://WWW.INSTAGRAM.COM/famz, instagram",
    })
    void recognisesKnownNetworks(String url, String network) {
        assertEquals(network, SocialNetwork.of(url));
    }

    @ParameterizedTest
    @CsvSource({
        "https://example.org/",
        "https://example.org/@famz/posts",
        "https://notinstagram.com/famz",
        "https://instagram.com.example.org/famz",
        "https://wa.me/49123",
        "https://www.whatsapp.com/download",
        "/impressum",
        "https://example.org/feed",
        "mailto:redaktion@example.org",
        "'not a url %%'",
    })
    void fallsBackToAPlainLink(String url) {
        assertEquals(SocialNetwork.LINK, SocialNetwork.of(url));
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "''", "'  '"}, nullValues = "NULL")
    void emptyAddressesAreLinks(String url) {
        assertEquals(SocialNetwork.LINK, SocialNetwork.of(url));
    }
}
