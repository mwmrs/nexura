package de.mwmrs.nexura.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HtmlSanitizerTest {

    /** Common XSS vectors (OWASP cheat sheet); none may leave anything executable. */
    @ParameterizedTest
    @ValueSource(strings = {
            "<script>alert(1)</script>",
            "<img src=x onerror=alert(1)>",
            "<a href=\"javascript:alert(1)\">x</a>",
            "<a href=\"JaVaScRiPt:alert(1)\">x</a>",
            "<a href=\"&#106;avascript:alert(1)\">x</a>",
            "<svg onload=alert(1)>",
            "<iframe src=\"https://evil.example\"></iframe>",
            "<p style=\"background:url(javascript:alert(1))\">x</p>",
            "<style>body{}</style>",
            "<math><mi xlink:href=\"javascript:alert(1)\">x</mi></math>",
            "<form action=\"https://evil.example\"><input name=x></form>",
            "<object data=\"x\"></object><embed src=\"x\">",
            "<div onclick=\"alert(1)\">x</div>",
            "<<script>script>alert(1)<</script>/script>",
            "<base href=\"https://evil.example/\">",
            "<meta http-equiv=\"refresh\" content=\"0;url=https://evil.example\">",
            "<img src=\"data:image/svg+xml;base64,PHN2Zz4=\">",
            "<a href=\"data:text/html,<script>alert(1)</script>\">x</a>"})
    void removesExecutableContent(String payload) {
        String out = HtmlSanitizer.sanitize(payload).getValue().toLowerCase(Locale.ROOT);
        for (String forbidden : new String[] {"<script", "onerror", "onload", "onclick", "javascript:", "<iframe",
                "style", "<svg", "<form", "<input", "<object", "<embed", "<base", "<meta", "data:"}) {
            assertFalse(out.contains(forbidden), () -> payload + " -> " + out);
        }
    }

    @Test
    void keepsStructureAndHardensLinks() {
        assertEquals("<h2>Titel</h2><p><strong>fett</strong> <a href=\"https://example.org\" target=\"_blank\""
                        + " rel=\"noopener noreferrer\">Link</a></p>",
                HtmlSanitizer.sanitize("<h1>Titel</h1><p class=\"x\"><b>fett</b> <a href=\"https://example.org\""
                        + " target=\"_blank\">Link</a></p>").getValue()
                        .replace("<b>", "<strong>").replace("</b>", "</strong>"));
    }
}
