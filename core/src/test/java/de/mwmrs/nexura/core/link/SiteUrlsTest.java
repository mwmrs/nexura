package de.mwmrs.nexura.core.link;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SiteUrlsTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "https://example.org/2026/05/hallo/                 | /2026/05/hallo/",
        "https://EXAMPLE.org/suche?q=a%20b#treffer          | /suche?q=a%20b#treffer",
        "https://example.org                                | /",
        "https://example.org?x=1                            | /?x=1",
        "https://example.org:443/a                          | /a",
        "http://example.org/a                               | /a",
        "https://example.org/%C3%BCber-uns                  | /%C3%BCber-uns",
        "'  https://example.org/a  '                        | /a",
        "https://example.org:8443/a                         | https://example.org:8443/a",
        "https://www.example.org/a                          | https://www.example.org/a",
        "https://example.org.evil.test/a                    | https://example.org.evil.test/a",
        "https://user@example.org/a                         | https://user@example.org/a",
        "mailto:info@example.org                            | mailto:info@example.org",
        "/schon/relativ                                     | /schon/relativ",
        "ftp://example.org/a                                | ftp://example.org/a",
        "https://example.org/a b                            | https://example.org/a b",
    })
    void shortensOwnUrls(String url, String expected) {
        assertEquals(expected, SiteUrls.relativize(url, List.of("https://example.org")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "http://localhost:8080/a  | /a",
        "http://localhost/a       | http://localhost/a",
        "https://localhost:8080/a | https://localhost:8080/a",
    })
    void comparesPortsWhenNotDefault(String url, String expected) {
        assertEquals(expected, SiteUrls.relativize(url, List.of("http://localhost:8080")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "https://alte-domain.de/x | /x",
        "http://www.alte-domain.de/y | /y",
        "https://neu.example/z | /z",
    })
    void acceptsSeveralOrigins(String url, String expected) {
        assertEquals(expected, SiteUrls.relativize(url,
                List.of("https://alte-domain.de", "http://www.alte-domain.de", "https://neu.example")));
    }
}
