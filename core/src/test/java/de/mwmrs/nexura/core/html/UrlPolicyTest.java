package de.mwmrs.nexura.core.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UrlPolicyTest {

    @ParameterizedTest
    @ValueSource(strings = {"https://example.org/a?b=c", "http://example.org", "mailto:info@example.org", "/ueber-uns",
            "kontakt", "#anker", "?page=2", "HTTPS://EXAMPLE.ORG"})
    void allowsWebMailAndRelativeUrls(String url) {
        assertEquals(Optional.of(url), UrlPolicy.check(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "JaVaScRiPt:alert(1)", " javascript:alert(1)", "data:text/html,x",
            "vbscript:x", "//evil.example/x", "\\\\evil.example", "java\nscript:alert(1)", "java\tscript:alert(1)",
            "file:///etc/passwd", "ftp://example.org", "", "   "})
    void rejectsEverythingElse(String url) {
        assertTrue(UrlPolicy.check(url).isEmpty(), url);
    }
}
