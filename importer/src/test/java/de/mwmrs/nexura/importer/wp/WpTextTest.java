package de.mwmrs.nexura.importer.wp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class WpTextTest {

    @Test
    void decodesPercentEncodedUtf8() {
        assertEquals("größere-projekte", WpText.percentDecode("gr%c3%b6%c3%9fere-projekte"));
        assertEquals("café", WpText.percentDecode("caf%C3%A9"));
        assertEquals("plain-slug", WpText.percentDecode("plain-slug"));
        assertEquals("100%", WpText.percentDecode("100%"));
        assertEquals("a+b", WpText.percentDecode("a+b"));
        // not UTF-8: left as it is
        assertEquals("caf%e9", WpText.percentDecode("caf%e9"));
    }

    @Test
    void decodesEntities() {
        assertEquals("Kunst & Kultur", WpText.decodeEntities("Kunst &amp; Kultur"));
        assertEquals("„Zitat“ – €", WpText.decodeEntities("&bdquo;Zitat&#8220; &ndash; &#x20AC;"));
        assertEquals("&unknown; &#0; &#xD800;", WpText.decodeEntities("&unknown; &#0; &#xD800;"));
    }

    @Test
    void turnsHtmlIntoPlainText() {
        assertEquals("Ein Unterprojekt & mehr", WpText.plainText("<p>Ein <strong>Unterprojekt</strong> &amp; mehr</p>"));
        assertEquals("Ein Foto", WpText.plainText("Ein &lt;b&gt;Foto&lt;/b&gt;"));
        assertEquals("a < b", WpText.plainText("a &lt; b"));
    }
}
