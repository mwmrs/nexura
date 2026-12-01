package de.mwmrs.nexura.importer.convert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.mwmrs.nexura.core.access.Role;
import de.mwmrs.nexura.core.render.DocumentSchema;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentBuilderTest {

    private final Remarks remarks = new Remarks();

    private JsonNode convert(String content) {
        ObjectNode doc = new DocumentBuilder(new FakeLinks(), remarks).document(content);
        List<String> errors = DocumentSchema.check(doc, Role.ADMIN);
        assertTrue(errors.isEmpty(), errors + "\n" + doc.toPrettyString());
        assertFalse(doc.toString().contains("famz.test"), doc.toPrettyString());
        assertFalse(doc.toString().contains("wp-content"), doc.toPrettyString());
        return doc.get("content");
    }

    @Test
    void paragraphsWithMarksAndOwnLinks() {
        JsonNode content = convert("""
                <!-- wp:paragraph -->
                <p>Hallo <strong>fett <em>kursiv</em></strong> und <a href="https://famz.test/2024/05/x/">intern</a>,
                <a href="https://example.org" target="_blank" rel="noopener">extern</a><br>neu &amp; mehr,
                siehe <a href="https://famz.test/a/">https://famz.test/a/</a></p>
                <!-- /wp:paragraph -->""");
        assertEquals(1, content.size());
        JsonNode p = content.get(0);
        assertEquals("paragraph", p.get("type").asText());
        String json = p.toString();
        assertTrue(json.contains("\"href\":\"/2024/05/x/\""), json);
        assertTrue(json.contains("\"target\":\"_blank\""), json);
        assertTrue(json.contains("hardBreak"), json);
        assertTrue(json.contains("neu & mehr"), json);
        assertTrue(json.contains("\"text\":\"/a/\""), json);
        assertTrue(json.contains("[{\"type\":\"bold\"},{\"type\":\"italic\"}]"), json);
    }

    @Test
    void headingsListsQuotesSeparators() {
        JsonNode content = convert("""
                <!-- wp:heading {"level":1} --><h1>Titel</h1><!-- /wp:heading -->
                <!-- wp:list {"ordered":true,"start":3} --><ol start="3"><!-- wp:list-item --><li>eins<!-- wp:list -->
                <ul><!-- wp:list-item --><li>tief</li><!-- /wp:list-item --></ul><!-- /wp:list --></li><!-- /wp:list-item -->
                <!-- wp:list-item --><li>zwei</li><!-- /wp:list-item --></ol><!-- /wp:list -->
                <!-- wp:quote --><blockquote class="wp-block-quote"><!-- wp:paragraph --><p>Zitat</p><!-- /wp:paragraph -->
                <cite>Jemand</cite></blockquote><!-- /wp:quote -->
                <!-- wp:separator --><hr class="wp-block-separator"/><!-- /wp:separator -->
                <!-- wp:spacer --><div style="height:40px" class="wp-block-spacer"></div><!-- /wp:spacer -->""");
        assertEquals(List.of("heading", "orderedList", "blockquote", "horizontalRule"), types(content));
        assertEquals(2, content.get(0).path("attrs").path("level").asInt());
        assertEquals(3, content.get(1).path("attrs").path("start").asInt());
        assertTrue(content.get(1).toString().contains("bulletList"));
        assertTrue(content.get(2).toString().contains("— Jemand"));
    }

    @Test
    void imagesGalleriesAndMediaLinks() {
        JsonNode content = convert("""
                <!-- wp:image {"id":10,"align":"wide"} --><figure class="wp-block-image alignwide"><img src="https://famz.test/wp-content/uploads/2024/05/foto-1024x768.jpg" alt="Foto" class="wp-image-10"/><figcaption>Unterschrift</figcaption></figure><!-- /wp:image -->
                <!-- wp:image {"align":"right"} --><figure class="wp-block-image alignright"><img src="https://famz.test/wp-content/uploads/2024/05/bild-300x200.png" alt=""/></figure><!-- /wp:image -->
                <!-- wp:gallery {"columns":5} --><figure class="wp-block-gallery"><!-- wp:image {"id":10} --><figure><img src="x" class="wp-image-10"/></figure><!-- /wp:image -->
                <!-- wp:image {"id":11} --><figure><img src="y" class="wp-image-11"/></figure><!-- /wp:image --></figure><!-- /wp:gallery -->
                <!-- wp:file --><div class="wp-block-file"><a href="https://famz.test/wp-content/uploads/2024/05/flyer.pdf">Flyer</a></div><!-- /wp:file -->
                <!-- wp:paragraph --><p>Hör mal: <a href="https://famz.test/wp-content/uploads/2024/05/folge.mp3">Folge 1</a></p><!-- /wp:paragraph -->
                <!-- wp:audio --><figure class="wp-block-audio"><audio controls src="https://famz.test/wp-content/uploads/2024/05/folge.mp3"></audio></figure><!-- /wp:audio -->""");
        assertEquals(List.of("image", "image", "gallery", "paragraph", "paragraph", "paragraph"), types(content));
        JsonNode image = content.get(0).get("attrs");
        assertEquals(FakeLinks.IMAGE_10.toString(), image.get("mediaId").asText());
        assertEquals("Unterschrift", image.get("caption").asText());
        assertEquals("wide", image.get("align").asText());
        assertEquals(FakeLinks.IMAGE_11.toString(), content.get(1).get("attrs").get("mediaId").asText());
        assertEquals(4, content.get(2).get("attrs").get("columns").asInt());
        assertTrue(content.get(3).toString().contains("/media/" + FakeLinks.PDF_12 + "/original.pdf"));
        assertEquals("Hör mal: Folge 1 (Datei „folge.mp3“ nicht übernommen)", text(content.get(4)));
        assertTrue(content.get(5).toString().contains("Audio „folge.mp3“ wurde nicht übernommen."));
        assertTrue(remarks.all().stream().anyMatch(r -> r.text().startsWith("folge.mp3")));
    }

    @Test
    void embedsColumnsButtonsAndDynamicBlocks() {
        JsonNode content = convert("""
                <!-- wp:embed {"url":"https://www.youtube.com/watch?v=dQw4w9WgXcQ","type":"video","providerNameSlug":"youtube"} -->
                <figure class="wp-block-embed"><div class="wp-block-embed__wrapper">https://www.youtube.com/watch?v=dQw4w9WgXcQ</div><figcaption>Video</figcaption></figure><!-- /wp:embed -->
                <!-- wp:embed {"url":"https://datawrapper.dwcdn.net/AbC12/3/","type":"rich","providerNameSlug":"datawrapper"} -->
                <figure class="wp-block-embed"><div class="wp-block-embed__wrapper">https://datawrapper.dwcdn.net/AbC12/3/</div></figure><!-- /wp:embed -->
                <!-- wp:embed {"url":"https://famz.test/2024/05/anderer-beitrag/","type":"wp-embed","providerNameSlug":"famz"} -->
                <figure class="wp-block-embed"><div class="wp-block-embed__wrapper">https://famz.test/2024/05/anderer-beitrag/</div></figure><!-- /wp:embed -->
                <!-- wp:embed {"url":"https://x.com/jemand/status/1","providerNameSlug":"x"} --><figure><div class="wp-block-embed__wrapper">https://x.com/jemand/status/1</div></figure><!-- /wp:embed -->
                <!-- wp:columns {"align":"wide"} --><div class="wp-block-columns alignwide"><!-- wp:column --><div class="wp-block-column"><!-- wp:paragraph --><p>links</p><!-- /wp:paragraph --></div><!-- /wp:column -->
                <!-- wp:column --><div class="wp-block-column"><!-- wp:buttons --><div class="wp-block-buttons"><!-- wp:button {"className":"is-style-outline"} --><div class="wp-block-button is-style-outline"><a class="wp-block-button__link" href="https://famz.test/kontakt/">Kontakt</a></div><!-- /wp:button --></div><!-- /wp:buttons --></div><!-- /wp:column --></div><!-- /wp:columns -->
                <!-- wp:latest-posts {"postsToShow":3} /-->
                <!-- wp:social-links --><ul class="wp-block-social-links"><!-- wp:social-link {"url":"https://instagram.com/x","service":"instagram"} /--></ul><!-- /wp:social-links -->""");
        assertEquals(List.of("embed", "embed", "paragraph", "paragraph", "columns"), types(content));
        assertTrue(content.get(2).toString().contains("\"href\":\"/2024/05/anderer-beitrag/\""));
        JsonNode columns = content.get(4);
        assertEquals("wide", columns.get("attrs").get("align").asText());
        JsonNode button = columns.get("content").get(1).get("content").get(0);
        assertEquals("button", button.get("type").asText());
        assertEquals("/kontakt/", button.get("attrs").get("url").asText());
        assertEquals("secondary", button.get("attrs").get("variant").asText());
        assertTrue(remarks.all().contains(new Remarks.Remark(Remarks.DROPPED, "Block „latest-posts“")));
        assertTrue(remarks.all().contains(new Remarks.Remark(Remarks.DROPPED, "Block „social-links“")));
        assertTrue(remarks.all().contains(new Remarks.Remark(Remarks.EMBEDS, "https://x.com/jemand/status/1")));
    }

    @Test
    void htmlBlocksBecomeEmbedsOrSanitizedHtml() {
        JsonNode content = convert("""
                <!-- wp:html -->
                <iframe title="Diagramm" src="https://datawrapper.dwcdn.net/XyZ98/1/" height="400"></iframe><script type="text/javascript">!function(){}();</script>
                <!-- /wp:html -->
                <!-- wp:html --><dl><dt>Begriff</dt><dd><a href="https://famz.test/x/" onclick="evil()">Erklärung</a></dd></dl><!-- /wp:html -->
                <!-- wp:html --><form action="/x"><input name="q"></form><!-- /wp:html -->""");
        assertEquals(List.of("embed", "html"), types(content));
        String html = content.get(1).get("attrs").get("html").asText();
        assertTrue(html.contains("href=\"/x/\""), html);
        assertFalse(html.contains("onclick"), html);
    }

    @Test
    void classicContentWithShortcodes() {
        JsonNode content = convert("""
                Erster Absatz
                mit Umbruch.

                [caption id="attachment_10" align="alignnone" width="300"]<a href="https://famz.test/wp-content/uploads/2024/05/foto.jpg"><img class="size-medium wp-image-10" src="https://famz.test/wp-content/uploads/2024/05/foto-300x200.jpg" alt="Foto" /></a> Bildunterschrift[/caption]

                [gallery columns="2" ids="10,11"]

                https://youtu.be/dQw4w9WgXcQ

                [contact-form-7 id="5"]""");
        assertEquals(List.of("paragraph", "image", "gallery", "embed", "paragraph"), types(content));
        assertTrue(content.get(0).toString().contains("hardBreak"));
        assertEquals("Bildunterschrift", content.get(1).get("attrs").get("caption").asText());
        assertTrue(remarks.all().contains(new Remarks.Remark(Remarks.SHORTCODES, "[contact-form-7]")));
    }

    @Test
    void tablesAndCode() {
        JsonNode content = convert("""
                <!-- wp:table --><figure class="wp-block-table"><table><thead><tr><th>A</th><th>B</th></tr></thead><tbody><tr><td colspan="2">x</td></tr></tbody></table><figcaption>Tabelle</figcaption></figure><!-- /wp:table -->
                <!-- wp:code --><pre class="wp-block-code"><code>a &lt; b
                  c</code></pre><!-- /wp:code -->""");
        assertEquals(List.of("table", "paragraph", "codeBlock"), types(content));
        assertEquals("tableHeader", content.get(0).at("/content/0/content/0/type").asText());
        assertEquals(2, content.get(0).at("/content/1/content/0/attrs/colspan").asInt());
        assertEquals("a < b\n  c", content.get(2).at("/content/0/text").asText());
    }

    @Test
    void fallbackHtmlKeepsNoOldAddress() {
        String html = new DocumentBuilder(new FakeLinks(), remarks).cleanHtml("""
                <!-- wp:paragraph --><p><a href="https://famz.test/x/">intern</a>
                <a href="https://famz.test/wp-content/uploads/2024/05/folge.mp3">Folge</a>
                <img src="https://famz.test/wp-content/uploads/2024/05/foto-300x200.jpg" srcset="https://famz.test/a.jpg 300w">
                <img src="https://famz.test/wp-content/uploads/2024/05/fehlt.jpg"></p><!-- /wp:paragraph -->""");
        assertFalse(html.contains("famz.test"), html);
        assertFalse(html.contains("wp-content"), html);
        assertTrue(html.contains("href=\"/x/\""), html);
        assertTrue(html.contains("src=\"/media/" + FakeLinks.IMAGE_10 + "/original.webp\""), html);
    }

    @Test
    void chartsTakeTheirHeightFromTheOembedCacheOrTheIframe() {
        String oembed = "<iframe title=\"Wahl in Hannover\" id=\"datawrapper-chart-AbC12\" "
                + "src=\"https://datawrapper.dwcdn.net/AbC12/3/\" scrolling=\"no\" height=\"591\"></iframe>"
                + "<script>window.addEventListener('message', function () {});</script>";
        ObjectNode doc = new DocumentBuilder(new FakeLinks(), remarks, List.of(oembed, "{{unknown}}", "<p>kein iframe</p>")).document("""
                <!-- wp:embed {"url":"https://datawrapper.dwcdn.net/AbC12/3/","providerNameSlug":"datawrapper"} -->
                <figure class="wp-block-embed"><div class="wp-block-embed__wrapper">https://datawrapper.dwcdn.net/AbC12/3/</div></figure><!-- /wp:embed -->
                <!-- wp:html --><iframe aria-label="Karte" src="https://datawrapper.dwcdn.net/XyZ98/1/" height="400"></iframe><!-- /wp:html -->
                <!-- wp:embed {"url":"https://www.youtube.com/watch?v=dQw4w9WgXcQ"} --><figure><div class="wp-block-embed__wrapper">https://www.youtube.com/watch?v=dQw4w9WgXcQ</div></figure><!-- /wp:embed -->""");
        assertTrue(DocumentSchema.check(doc, Role.ADMIN).isEmpty(), DocumentSchema.check(doc, Role.ADMIN).toString());
        JsonNode content = doc.get("content");
        assertEquals(591, content.get(0).at("/attrs/height").asInt());
        assertEquals("Wahl in Hannover", content.get(0).at("/attrs/title").asText());
        assertEquals(400, content.get(1).at("/attrs/height").asInt());
        assertEquals("Karte", content.get(1).at("/attrs/title").asText());
        // videos keep their aspect ratio
        assertTrue(content.get(2).at("/attrs/height").isMissingNode());
    }

    @Test
    void audioAndVideoBecomePlayersOfTheImportedKind() {
        String uploads = "https://famz.test/wp-content/uploads/2024/05/";
        JsonNode content = convert("""
                <!-- wp:audio {"id":13} --><figure class="wp-block-audio"><audio controls src="%1$ston.mp3"></audio><figcaption>Folge <b>1</b></figcaption></figure><!-- /wp:audio -->
                <!-- wp:video {"id":99,"align":"wide"} --><figure class="wp-block-video alignwide"><video controls poster="%1$sfoto.jpg" src="%1$sfilm.mp4"></video></figure><!-- /wp:video -->
                <!-- wp:video {"id":13} --><figure><video controls src="%1$ston.mp3"></video></figure><!-- /wp:video -->
                <!-- wp:audio {"id":10} --><figure><audio src="%1$ston.mp3"></audio></figure><!-- /wp:audio -->
                <!-- wp:embed {"url":"%1$sfilm.mp4","type":"video"} --><figure class="wp-block-embed"><div class="wp-block-embed__wrapper">
                %1$sfilm.mp4
                </div><figcaption>Der Film</figcaption></figure><!-- /wp:embed -->
                <!-- wp:media-text {"mediaId":14,"mediaType":"video"} --><div class="wp-block-media-text"><figure><video controls src="%1$sfilm.mp4"></video></figure><div><!-- wp:paragraph --><p>Text</p><!-- /wp:paragraph --></div></div><!-- /wp:media-text -->
                <!-- wp:html --><video controls><source src="%1$sfilm.ogv"><source src="%1$sfilm.mp4"></video><!-- /wp:html -->
                <!-- wp:html --><p>Davor <strong><audio src="%1$ston.mp3"></audio></strong> danach</p><!-- /wp:html -->
                <!-- wp:video --><figure class="wp-block-video"></figure><!-- /wp:video -->""".formatted(uploads));
        assertEquals(List.of("audio", "video", "audio", "audio", "video", "video", "paragraph", "video", "paragraph",
                "audio"), types(content));
        assertEquals(FakeLinks.AUDIO_13.toString(), content.get(0).at("/attrs/mediaId").asText());
        assertEquals("Folge 1", content.get(0).at("/attrs/caption").asText());
        assertEquals(FakeLinks.VIDEO_14.toString(), content.get(1).at("/attrs/mediaId").asText());
        assertEquals("wide", content.get(1).at("/attrs/align").asText());
        assertTrue(content.get(2).at("/attrs/align").isMissingNode());
        assertEquals(FakeLinks.AUDIO_13.toString(), content.get(3).at("/attrs/mediaId").asText());
        assertEquals("Der Film", content.get(4).at("/attrs/caption").asText());
        assertEquals(List.of(), remarks.all());
    }

    @Test
    void audioAndVideoInClassicContentAndFromElsewhere() {
        String uploads = "https://famz.test/wp-content/uploads/2024/05/";
        JsonNode content = convert("""
                [video width="640" mp4="%1$sfilm.mp4"][/video]

                %1$ston.mp3

                <figure><audio src="%1$ston.mp3"></audio><figcaption>Ton</figcaption></figure>

                <video src="https://andere.example/film.mp4"></video>

                <video src="blob:https://famz.test/febb9694"></video>

                <video src="%1$sfehlt.mp4"></video>""".formatted(uploads));
        assertEquals(List.of("video", "audio", "audio", "paragraph", "paragraph", "paragraph"), types(content));
        assertEquals("Ton", content.get(2).at("/attrs/caption").asText());
        assertTrue(content.get(3).toString().contains("\"href\":\"https://andere.example/film.mp4\""));
        assertTrue(remarks.all().contains(new Remarks.Remark(Remarks.EXTERNAL_MEDIA, "https://andere.example/film.mp4")));
        assertEquals("Video „febb9694“ wurde nicht übernommen.", text(content.get(4)));
        assertEquals("Video „fehlt.mp4“ wurde nicht übernommen.", text(content.get(5)));
    }

    @Test
    void fallbackHtmlLinksToAudioAndVideo() {
        String html = new DocumentBuilder(new FakeLinks(), remarks).cleanHtml(
                "<video src=\"https://famz.test/wp-content/uploads/2024/05/film.mp4\"></video>"
                        + "<audio src=\"https://famz.test/wp-content/uploads/2024/05/fehlt.mp3\"></audio>");
        assertEquals("<a href=\"/media/" + FakeLinks.VIDEO_14 + "/original.mp4\">film.mp4</a>", html);
    }

    @Test
    void emptyContentGivesAnEmptyParagraph() {
        assertEquals(List.of("paragraph"), types(convert("")));
        assertEquals(List.of("paragraph"), types(convert("<!-- wp:paragraph --><p></p><!-- /wp:paragraph -->")));
    }

    private static String text(JsonNode node) {
        StringBuilder text = new StringBuilder();
        node.path("content").forEach(n -> text.append(n.path("text").asText()));
        return text.toString();
    }

    private static List<String> types(JsonNode content) {
        return java.util.stream.StreamSupport.stream(content.spliterator(), false)
                .map(n -> n.get("type").asText()).toList();
    }
}
