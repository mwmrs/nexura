package de.mwmrs.nexura.core.site;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SafeRedirectTest {

    @ParameterizedTest
    @ValueSource(strings = {"/", "/account", "/mitglieder/intern", "/search?q=a+b", "/a%2Fb"})
    void keepsLocalPaths(String next) {
        assertEquals(next, SafeRedirect.of(next));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "//evil.example", "/\\evil.example", "/\\/evil.example", "https://evil.example",
            "javascript:alert(1)", "evil.example", " /account", "/account\r\nSet-Cookie: x=y", "/a/../b",
            "/ä", "/a\tb"})
    void replacesEverythingElse(String next) {
        assertEquals("/", SafeRedirect.of(next));
    }
}
