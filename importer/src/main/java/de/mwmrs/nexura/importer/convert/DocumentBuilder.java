package de.mwmrs.nexura.importer.convert;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.mwmrs.nexura.core.html.UrlPolicy;
import de.mwmrs.nexura.core.media.MediaKind;
import de.mwmrs.nexura.core.render.Embeds;
import de.mwmrs.nexura.core.render.HtmlSanitizer;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * Converts WordPress content (Gutenberg blocks or classic HTML) into a Nexura document (SPEC §7.1,
 * §16.3). Known blocks become their Nexura counterparts; dynamic blocks are dropped; whatever has
 * no counterpart becomes a sanitized {@code html} block. Media and own links are resolved through
 * {@link Links}, so no address of the old site remains. Everything noteworthy goes to
 * {@link Remarks}.
 */
public final class DocumentBuilder {

    private static final JsonNodeFactory F = JsonNodeFactory.instance;
    private static final int MAX_ALT = 500;
    private static final int MAX_CAPTION = 1000;
    private static final int MAX_BUTTON = 200;
    private static final int MAX_GALLERY = 50;

    /** Blocks rendered by WordPress from the database; Nexura has widgets and templates for that. */
    static final Set<String> DYNAMIC = Set.of("query", "latest-posts", "post-title", "post-template",
            "post-featured-image", "post-excerpt", "post-date", "post-content", "post-author", "post-terms",
            "post-comments-form", "post-navigation-link", "comments", "comments-query-loop", "comment-template",
            "latest-comments", "social-links", "social-link", "navigation", "navigation-link", "search", "archives",
            "categories", "tag-cloud", "page-list", "site-title", "site-tagline", "site-logo", "loginout", "rss",
            "calendar", "query-pagination", "query-title", "query-no-results", "read-more", "avatar",
            "template-part", "block", "pattern", "footnotes");
    /** Blocks without content worth a remark. */
    static final Set<String> SILENT = Set.of("spacer", "more", "nextpage");
    static final Set<String> INLINE_TAGS = Set.of("a", "abbr", "b", "bdi", "bdo", "br", "cite", "code", "data",
            "dfn", "del", "em", "font", "i", "img", "iframe", "ins", "kbd", "mark", "q", "s", "samp", "small", "span",
            "strike", "strong", "sub", "sup", "time", "u", "var", "wbr");
    private static final Set<String> DROPPED_TAGS = Set.of("script", "style", "noscript", "template", "link", "meta",
            "form", "input", "select", "textarea", "button", "object", "embed", "svg", "canvas", "source", "track");
    private static final Pattern URL_IN_TEXT = Pattern.compile("https?://[^\\s<>\"]+");
    private static final Pattern WP_IMAGE_CLASS = Pattern.compile("(?:^|\\s)wp-image-([0-9]{1,18})(?:\\s|$)");
    /** Collapsible white space as in HTML; no-break spaces stay. */
    private static final Pattern WHITESPACE = Pattern.compile("[ \\t\\n\\r\\f]+");

    private final Links links;
    private final Remarks remarks;
    private final Map<String, EmbedMeta> oembeds = new HashMap<>();

    /** Height and title of an embed from the provider's iframe code. */
    record EmbedMeta(Integer height, String title) {
    }

    public DocumentBuilder(Links links, Remarks remarks) {
        this(links, remarks, List.of());
    }

    /**
     * @param oembeds the provider answers WordPress cached for this content (iframe HTML,
     *                {@code _oembed_*} meta); they give charts their height and a title
     */
    public DocumentBuilder(Links links, Remarks remarks, List<String> oembeds) {
        this.links = links;
        this.remarks = remarks;
        for (String html : oembeds) {
            Element iframe = Jsoup.parseBodyFragment(html == null ? "" : html).body().selectFirst("iframe[src]");
            if (iframe != null) {
                Embeds.parse(iframe.attr("src")).ifPresent(embed ->
                        this.oembeds.putIfAbsent(embed.playerUrl(), meta(iframe)));
            }
        }
    }

    /** Height (50–3000 px) and title (or aria-label) of a provider iframe. */
    static EmbedMeta meta(Element iframe) {
        Integer height = null;
        try {
            int value = Integer.parseInt(iframe.attr("height").strip());
            if (value >= 50 && value <= 3000) {
                height = value;
            }
        } catch (NumberFormatException ignored) {
            // no height
        }
        String title = iframe.attr("title").isBlank() ? iframe.attr("aria-label") : iframe.attr("title");
        return new EmbedMeta(height, title.isBlank() ? null : limit(title.strip(), 200));
    }

    /** The document for the content of a post or page; never empty (an empty paragraph at least). */
    public ObjectNode document(String content) {
        ArrayNode out = F.arrayNode();
        blocks(GutenbergParser.parse(content), out);
        if (out.isEmpty()) {
            out.add(F.objectNode().put("type", "paragraph"));
        }
        ObjectNode doc = F.objectNode().put("type", "doc");
        doc.set("content", out);
        return doc;
    }

    // ---------------------------------------------------------------- blocks

    private void blocks(List<Block> blocks, ArrayNode out) {
        for (Block block : blocks) {
            block(block, out);
        }
    }

    private void block(Block b, ArrayNode out) {
        String name = b.shortName();
        if (!b.name().startsWith("core/")) {
            remarks.add(Remarks.NOTES, "Block „" + b.name() + "“ ohne Gegenstück, Inhalt als Text/HTML übernommen");
            unwrap(b, out);
            return;
        }
        switch (name) {
            case "paragraph" -> first(b, "p").ifPresentOrElse(p -> paragraph(p, out), () -> html(b.innerHtml(), out));
            case "heading" -> first(b, "h1, h2, h3, h4, h5, h6").ifPresent(h -> heading(h, out));
            case "list", "table" -> html(b.fullHtml(), out);
            case "quote", "pullquote" -> quote(b, out);
            case "separator" -> out.add(F.objectNode().put("type", "horizontalRule"));
            case "image" -> image(b, out);
            case "gallery" -> gallery(b, out);
            case "embed" -> embed(b, out);
            case "columns" -> columns(b, out);
            case "buttons" -> b.innerBlocks().forEach(button -> block(button, out));
            case "button" -> button(b, out);
            case "code", "preformatted", "verse" -> code(b, out);
            case "html", "freeform", "shortcode" -> html(Shortcodes.expand(b.fullHtml(), remarks), out);
            case "audio", "video" -> media(b, out);
            case "file" -> file(b, out);
            case "details" -> details(b, out);
            case "media-text" -> mediaText(b, out);
            case "group", "column", "cover", "row", "stack" -> unwrap(b, out);
            default -> {
                if (SILENT.contains(name)) {
                    return;
                }
                if (DYNAMIC.contains(name)) {
                    remarks.add(Remarks.DROPPED, "Block „" + name + "“");
                    return;
                }
                remarks.add(Remarks.NOTES, "Block „" + name + "“ ohne Gegenstück, Inhalt als Text/HTML übernommen");
                unwrap(b, out);
            }
        }
    }

    /** Inner blocks if there are any, otherwise the block's own HTML. */
    private void unwrap(Block b, ArrayNode out) {
        if (!b.innerBlocks().isEmpty()) {
            blocks(b.innerBlocks(), out);
        } else {
            html(b.innerHtml(), out);
        }
    }

    private void quote(Block b, ArrayNode out) {
        ArrayNode content = F.arrayNode();
        Element root = Jsoup.parseBodyFragment(b.innerHtml()).body();
        if (!b.innerBlocks().isEmpty()) {
            blocks(b.innerBlocks(), content);
        } else {
            Element quote = root.selectFirst("blockquote");
            Element source = quote == null ? root : quote;
            source.select("cite").remove();
            children(source, content);
        }
        Element cite = root.selectFirst("cite");
        if (cite != null && !cite.text().isBlank()) {
            ArrayNode run = F.arrayNode();
            addText(run, "— " + cite.text().strip(), List.of(mark("italic")));
            content.add(paragraphNode(run));
        }
        if (!content.isEmpty()) {
            out.add(F.objectNode().put("type", "blockquote").set("content", content));
        }
    }

    private void image(Block b, ArrayNode out) {
        Element root = Jsoup.parseBodyFragment(b.innerHtml()).body();
        Element img = root.selectFirst("img");
        Element caption = root.selectFirst("figcaption");
        String align = align(b.attrs());
        long id = b.attrs().path("id").asLong(0);
        Optional<UUID> media = id > 0 ? links.image(id) : Optional.empty();
        String alt = img == null ? null : img.attr("alt");
        if (media.isPresent()) {
            out.add(imageNode(media.get(), alt, caption == null ? null : caption.text(), align));
        } else if (img != null) {
            img(img, caption == null ? null : caption.text(), align, out);
        }
    }

    private void gallery(Block b, ArrayNode out) {
        List<UUID> ids = new ArrayList<>();
        for (Block inner : b.innerBlocks()) {
            if (inner.name().equals("core/image")) {
                long id = inner.attrs().path("id").asLong(0);
                Optional<UUID> media = id > 0 ? links.image(id) : Optional.empty();
                if (media.isEmpty()) {
                    Element img = Jsoup.parseBodyFragment(inner.innerHtml()).body().selectFirst("img");
                    media = img == null ? Optional.empty() : uploadedImage(img.attr("src"));
                }
                media.ifPresent(ids::add);
            }
        }
        for (JsonNode id : b.attrs().path("ids")) {
            links.image(id.asLong()).filter(u -> !ids.contains(u)).ifPresent(ids::add);
        }
        if (ids.isEmpty()) {
            for (Element img : Jsoup.parseBodyFragment(b.innerHtml()).body().select("img")) {
                imageId(img).or(() -> uploadedImage(img.attr("src"))).filter(u -> !ids.contains(u)).ifPresent(ids::add);
            }
        }
        galleryNode(ids, b.attrs().path("columns").asInt(3), align(b.attrs()), out);
    }

    private void embed(Block b, ArrayNode out) {
        Element root = Jsoup.parseBodyFragment(b.innerHtml()).body();
        String url = b.attrs().path("url").asText("");
        if (url.isBlank()) {
            Element wrapper = root.selectFirst(".wp-block-embed__wrapper");
            url = wrapper == null ? root.text() : wrapper.text();
        }
        Element caption = root.selectFirst("figcaption");
        embedUrl(url.strip(), caption == null ? null : caption.text(), align(b.attrs()), out);
    }

    private void columns(Block b, ArrayNode out) {
        List<ArrayNode> columns = new ArrayList<>();
        for (Block column : b.innerBlocks()) {
            ArrayNode content = F.arrayNode();
            unwrap(column, content);
            if (!content.isEmpty()) {
                columns.add(content);
            }
        }
        if (columns.size() < 2 || columns.size() > 3) {
            if (columns.size() > 3) {
                remarks.add(Remarks.NOTES, columns.size() + " Spalten untereinander übernommen (Nexura: höchstens 3)");
            }
            columns.forEach(out::addAll);
            return;
        }
        ArrayNode content = F.arrayNode();
        for (ArrayNode column : columns) {
            content.add(F.objectNode().put("type", "column").set("content", column));
        }
        ObjectNode node = F.objectNode().put("type", "columns");
        align(b.attrs(), node);
        node.set("content", content);
        out.add(node);
    }

    private void button(Block b, ArrayNode out) {
        Element a = Jsoup.parseBodyFragment(b.innerHtml()).body().selectFirst("a");
        if (a == null || a.text().isBlank()) {
            return;
        }
        String text = limit(a.text().strip(), MAX_BUTTON);
        Optional<String> url = href(a.attr("href"), text, out);
        if (url.isEmpty()) {
            ArrayNode run = F.arrayNode();
            addText(run, text, List.of());
            out.add(paragraphNode(run));
            return;
        }
        ObjectNode attrs = F.objectNode().put("text", text).put("url", url.get());
        String classes = b.attrs().path("className").asText("") + " " + a.className();
        attrs.put("variant", classes.contains("is-style-outline") ? "secondary" : "primary");
        out.add(F.objectNode().put("type", "button").set("attrs", attrs));
    }

    private void code(Block b, ArrayNode out) {
        Element root = Jsoup.parseBodyFragment(b.innerHtml()).body();
        Element pre = root.selectFirst("pre");
        Element source = pre == null ? root : pre;
        source.select("br").forEach(br -> br.replaceWith(new TextNode("\n")));
        String text = source.wholeText();
        ObjectNode node = F.objectNode().put("type", "codeBlock");
        if (!text.isBlank()) {
            ArrayNode content = F.arrayNode();
            content.add(F.objectNode().put("type", "text").put("text", text.replaceAll("^\\n+|\\s+$", "")));
            node.set("content", content);
        }
        out.add(node);
    }

    private void media(Block b, ArrayNode out) {
        Element root = Jsoup.parseBodyFragment(b.innerHtml()).body();
        Element caption = root.selectFirst("figcaption");
        List<String> sources = sources(root);
        if (sources.isEmpty()) {
            sources = List.of(b.attrs().path("src").asText(""));
        }
        player(playable(b.attrs().path("id").asLong(0)), sources, b.shortName().equals("audio") ? "Audio" : "Video",
                caption == null ? null : caption.text(), align(b.attrs()), out);
    }

    private Optional<Links.Upload.Imported> playable(long attachmentId) {
        return attachmentId > 0 ? links.attachment(attachmentId).filter(Links.Upload.Imported::playable)
                : Optional.empty();
    }

    /** The addresses of an audio or video element (or of those inside), in order. */
    private static List<String> sources(Element root) {
        return root.select("audio[src], video[src], source[src]").stream().map(e -> e.attr("src").strip())
                .filter(src -> !src.isBlank()).toList();
    }

    private Optional<Links.Upload.Imported> firstImported(List<String> sources) {
        return sources.stream().map(links::upload).filter(Links.Upload.Imported.class::isInstance)
                .map(Links.Upload.Imported.class::cast).findFirst();
    }

    /**
     * The given medium or the first imported one of the sources. Without one, a note for an own file
     * and a link for a foreign one; nothing if there is no source at all.
     */
    private void player(Optional<Links.Upload.Imported> medium, List<String> sources, String label, String caption,
            String align, ArrayNode out) {
        Optional<Links.Upload.Imported> found = medium.or(() -> firstImported(sources));
        if (found.isPresent()) {
            out.add(mediumNode(found.get(), caption, align));
            return;
        }
        String src = sources.stream().filter(s -> !s.isBlank()).findFirst().orElse("");
        if (src.isEmpty()) {
            return;
        }
        if (links.upload(src) instanceof Links.Upload.Skipped skipped) {
            notImported(label, skipped, out);
            return;
        }
        String url = src.startsWith("//") ? "https:" + src : src;
        Optional<String> href = links.isOwn(url) || !url.matches("(?i)https?://.*") ? Optional.empty()
                : UrlPolicy.check(url);
        if (href.isEmpty()) {
            // an unknown path, or an address like blob: that only worked in someone's browser
            note(label + " „" + filename(src) + "“ wurde nicht übernommen.", out);
            remarks.add(Remarks.NOT_IMPORTED_FILES, filename(src));
            return;
        }
        remarks.add(Remarks.EXTERNAL_MEDIA, href.get());
        out.add(linkParagraph(href.get(), caption == null || caption.isBlank() ? href.get() : caption.strip()));
    }

    private void notImported(String label, Links.Upload.Skipped skipped, ArrayNode out) {
        remarks.add(Remarks.NOT_IMPORTED_FILES, skipped.filename() + " (" + skipped.reason() + ")");
        note(label + " „" + skipped.filename() + "“ wurde nicht übernommen.", out);
    }

    /** The block for an imported medium by what it is; a link for a PDF. */
    private static ObjectNode mediumNode(Links.Upload.Imported medium, String caption, String align) {
        return switch (medium.kind()) {
            case IMAGE -> imageNode(medium.publicId(), null, caption, align);
            case PDF -> linkParagraph(medium.path(), caption == null || caption.isBlank() ? "PDF" : caption.strip());
            case AUDIO, VIDEO -> {
                boolean video = medium.kind() == MediaKind.VIDEO;
                ObjectNode attrs = F.objectNode().put("mediaId", medium.publicId().toString());
                if (caption != null && !caption.isBlank()) {
                    attrs.put("caption", limit(caption.strip(), MAX_CAPTION));
                }
                if (video && align != null) {
                    attrs.put("align", align);
                }
                yield (ObjectNode) F.objectNode().put("type", video ? "video" : "audio").set("attrs", attrs);
            }
        };
    }

    private static ObjectNode linkParagraph(String href, String text) {
        ArrayNode run = F.arrayNode();
        addText(run, text, List.of((ObjectNode) F.objectNode().put("type", "link")
                .set("attrs", F.objectNode().put("href", href))));
        return paragraphNode(run);
    }

    private void file(Block b, ArrayNode out) {
        Element a = Jsoup.parseBodyFragment(b.innerHtml()).body().selectFirst("a[href]");
        if (a == null) {
            return;
        }
        ArrayNode run = F.arrayNode();
        link(a, List.of(), run, new ArrayList<>());
        trim(run);
        if (!run.isEmpty()) {
            out.add(paragraphNode(run));
        }
    }

    private void details(Block b, ArrayNode out) {
        Element summary = Jsoup.parseBodyFragment(b.innerHtml()).body().selectFirst("summary");
        if (summary != null && !summary.text().isBlank()) {
            ArrayNode run = F.arrayNode();
            addText(run, summary.text().strip(), List.of(mark("bold")));
            out.add(paragraphNode(run));
        }
        blocks(b.innerBlocks(), out);
    }

    private void mediaText(Block b, ArrayNode out) {
        long id = b.attrs().path("mediaId").asLong(0);
        Optional<UUID> media = id > 0 ? links.image(id) : Optional.empty();
        Optional<Links.Upload.Imported> playable = playable(id);
        List<String> sources = sources(Jsoup.parseBodyFragment(b.innerHtml()).body());
        if (media.isPresent()) {
            out.add(imageNode(media.get(), null, null, null));
        } else if (playable.isPresent() || !sources.isEmpty()) {
            player(playable, sources, "Video", null, null, out);
        } else {
            Element img = Jsoup.parseBodyFragment(b.innerHtml()).body().selectFirst("img");
            if (img != null) {
                img(img, null, null, out);
            }
        }
        blocks(b.innerBlocks(), out);
    }

    // ---------------------------------------------------------------- HTML

    /** Converts an HTML fragment; elements without counterpart become sanitized html blocks. */
    private void html(String html, ArrayNode out) {
        if (html == null || html.isBlank()) {
            return;
        }
        children(Jsoup.parseBodyFragment(html).body(), out);
    }

    /** Child nodes of an element: runs of inline content become paragraphs, block elements their nodes. */
    private void children(Element parent, ArrayNode out) {
        ArrayNode run = F.arrayNode();
        List<ObjectNode> lifted = new ArrayList<>();
        for (Node node : parent.childNodes()) {
            if (node instanceof TextNode || node instanceof Element e && INLINE_TAGS.contains(e.normalName())) {
                inline(node, List.of(), run, lifted, out);
            } else if (node instanceof Element e) {
                flush(run, lifted, out);
                element(e, out);
            }
        }
        flush(run, lifted, out);
    }

    private void element(Element e, ArrayNode out) {
        String tag = e.normalName();
        switch (tag) {
            case "p" -> paragraph(e, out);
            case "h1", "h2", "h3", "h4", "h5", "h6" -> heading(e, out);
            case "ul", "ol" -> list(e, out);
            case "blockquote" -> {
                ArrayNode content = F.arrayNode();
                children(e, content);
                if (!content.isEmpty()) {
                    out.add(F.objectNode().put("type", "blockquote").set("content", content));
                }
            }
            case "pre" -> {
                e.select("br").forEach(br -> br.replaceWith(new TextNode("\n")));
                ObjectNode node = F.objectNode().put("type", "codeBlock");
                String text = e.wholeText().replaceAll("^\\n+|\\s+$", "");
                if (!text.isEmpty()) {
                    node.set("content", F.arrayNode().add(F.objectNode().put("type", "text").put("text", text)));
                }
                out.add(node);
            }
            case "hr" -> out.add(F.objectNode().put("type", "horizontalRule"));
            case "table" -> table(e, out);
            case "figure" -> figure(e, out);
            case "audio", "video" -> playerElement(e, null, out);
            case "nx-gallery" -> {
                List<UUID> ids = new ArrayList<>();
                for (String id : e.attr("data-ids").split(",")) {
                    try {
                        links.image(Long.parseLong(id.strip())).filter(u -> !ids.contains(u)).ifPresent(ids::add);
                    } catch (NumberFormatException ignored) {
                        // not an ID
                    }
                }
                int columns;
                try {
                    columns = Integer.parseInt(e.attr("data-columns"));
                } catch (NumberFormatException ex) {
                    columns = 3;
                }
                galleryNode(ids, columns, null, out);
            }
            case "nx-embed" -> embedUrl(e.attr("data-url"), null, null, out);
            case "div", "section", "article", "main", "header", "footer", "aside", "center", "nav", "address",
                    "body", "li", "figcaption", "picture", "details", "summary" -> children(e, out);
            default -> {
                if (DROPPED_TAGS.contains(tag)) {
                    return;
                }
                htmlNode(e.outerHtml(), tag, out);
            }
        }
    }

    private void playerElement(Element e, String caption, ArrayNode out) {
        player(Optional.empty(), sources(e), e.normalName().equals("audio") ? "Audio" : "Video", caption, null, out);
    }

    private void paragraph(Element p, ArrayNode out) {
        ArrayNode run = F.arrayNode();
        List<ObjectNode> lifted = new ArrayList<>();
        for (Node node : p.childNodes()) {
            if (node instanceof Element e && !INLINE_TAGS.contains(e.normalName())) {
                flush(run, lifted, out);
                element(e, out);
            } else {
                inline(node, List.of(), run, lifted, out);
            }
        }
        flush(run, lifted, out);
    }

    private void heading(Element h, ArrayNode out) {
        ArrayNode run = F.arrayNode();
        List<ObjectNode> lifted = new ArrayList<>();
        for (Node node : h.childNodes()) {
            inline(node, List.of(), run, lifted, out);
        }
        trim(run);
        if (!run.isEmpty()) {
            int level = Math.clamp(Integer.parseInt(h.normalName().substring(1)), 2, 6);
            ObjectNode heading = F.objectNode().put("type", "heading");
            heading.set("attrs", F.objectNode().put("level", level));
            heading.set("content", run);
            out.add(heading);
        }
        out.addAll(lifted);
    }

    private void list(Element list, ArrayNode out) {
        ArrayNode items = F.arrayNode();
        for (Element li : list.children()) {
            if (!li.normalName().equals("li")) {
                continue;
            }
            ArrayNode content = F.arrayNode();
            children(li, content);
            if (content.isEmpty()) {
                content.add(F.objectNode().put("type", "paragraph"));
            }
            items.add(F.objectNode().put("type", "listItem").set("content", content));
        }
        if (items.isEmpty()) {
            return;
        }
        boolean ordered = list.normalName().equals("ol");
        ObjectNode node = F.objectNode().put("type", ordered ? "orderedList" : "bulletList");
        if (ordered) {
            try {
                int start = Integer.parseInt(list.attr("start"));
                if (start > 1) {
                    node.set("attrs", F.objectNode().put("start", start));
                }
            } catch (NumberFormatException ignored) {
                // no start
            }
        }
        node.set("content", items);
        out.add(node);
    }

    private void table(Element table, ArrayNode out) {
        ArrayNode rows = F.arrayNode();
        for (Element tr : table.select("tr")) {
            if (tr.closest("table") != table) {
                continue;
            }
            ArrayNode cells = F.arrayNode();
            for (Element cell : tr.children()) {
                if (!cell.normalName().equals("td") && !cell.normalName().equals("th")) {
                    continue;
                }
                boolean header = cell.normalName().equals("th") || tr.parent() != null
                        && tr.parent().normalName().equals("thead");
                ArrayNode content = F.arrayNode();
                children(cell, content);
                if (content.isEmpty()) {
                    content.add(F.objectNode().put("type", "paragraph"));
                }
                ObjectNode node = F.objectNode().put("type", header ? "tableHeader" : "tableCell");
                ObjectNode attrs = F.objectNode();
                span(cell, "colspan", 20, attrs);
                span(cell, "rowspan", 100, attrs);
                if (!attrs.isEmpty()) {
                    node.set("attrs", attrs);
                }
                node.set("content", content);
                cells.add(node);
            }
            if (!cells.isEmpty()) {
                rows.add(F.objectNode().put("type", "tableRow").set("content", cells));
            }
        }
        if (!rows.isEmpty()) {
            out.add(F.objectNode().put("type", "table").set("content", rows));
        }
        Element caption = table.selectFirst("caption");
        if (caption != null && !caption.text().isBlank()) {
            ArrayNode run = F.arrayNode();
            addText(run, caption.text().strip(), List.of(mark("italic")));
            out.add(paragraphNode(run));
        }
    }

    private void figure(Element figure, ArrayNode out) {
        Element caption = figure.selectFirst("figcaption");
        String captionText = caption == null ? null : caption.text();
        Element img = figure.selectFirst("img");
        Element iframe = figure.selectFirst("iframe");
        if (img != null && figure.select("img").size() == 1 && figure.selectFirst("table, blockquote") == null) {
            img(img, captionText, null, out);
        } else if (figure.select("audio, video").size() == 1) {
            playerElement(figure.selectFirst("audio, video"), captionText, out);
        } else if (iframe != null) {
            embedUrl(iframe.attr("src"), captionText, null, meta(iframe), out);
        } else {
            if (caption != null) {
                caption.remove();
            }
            children(figure, out);
            if (captionText != null && !captionText.isBlank()) {
                ArrayNode run = F.arrayNode();
                addText(run, captionText.strip(), List.of(mark("italic")));
                out.add(paragraphNode(run));
            }
        }
    }

    // ---------------------------------------------------------------- inline

    private void inline(Node node, List<ObjectNode> marks, ArrayNode run, List<ObjectNode> lifted, ArrayNode out) {
        if (node instanceof TextNode text) {
            String value = ownUrls(WHITESPACE.matcher(text.getWholeText()).replaceAll(" "));
            if (!value.isEmpty()) {
                addText(run, value, marks);
            }
            return;
        }
        if (!(node instanceof Element e)) {
            return;
        }
        switch (e.normalName()) {
            case "br" -> run.add(F.objectNode().put("type", "hardBreak"));
            case "img" -> {
                ArrayNode images = F.arrayNode();
                img(e, null, null, images);
                images.forEach(n -> lifted.add((ObjectNode) n));
            }
            case "iframe" -> {
                ArrayNode embeds = F.arrayNode();
                embedUrl(e.attr("src"), null, null, meta(e), embeds);
                embeds.forEach(n -> lifted.add((ObjectNode) n));
            }
            case "audio", "video" -> {
                ArrayNode players = F.arrayNode();
                playerElement(e, null, players);
                players.forEach(n -> lifted.add((ObjectNode) n));
            }
            case "a" -> link(e, marks, run, lifted);
            case "strong", "b" -> inlineChildren(e, with(marks, mark("bold")), run, lifted, out);
            case "em", "i", "cite", "dfn", "var" -> inlineChildren(e, with(marks, mark("italic")), run, lifted, out);
            case "u", "ins" -> inlineChildren(e, with(marks, mark("underline")), run, lifted, out);
            case "s", "del", "strike" -> inlineChildren(e, with(marks, mark("strike")), run, lifted, out);
            case "code", "kbd", "samp" -> inlineChildren(e, with(marks, mark("code")), run, lifted, out);
            case "mark" -> inlineChildren(e, with(marks, mark("highlight")), run, lifted, out);
            case "sub" -> inlineChildren(e, with(marks, mark("subscript")), run, lifted, out);
            case "sup" -> inlineChildren(e, with(marks, mark("superscript")), run, lifted, out);
            case "script", "style", "noscript", "template", "svg" -> {
                // dropped
            }
            default -> inlineChildren(e, marks, run, lifted, out);
        }
    }

    /** Own absolute addresses written as text (e.g. as link text) become paths, too. */
    private String ownUrls(String text) {
        if (!text.contains("://")) {
            return text;
        }
        return URL_IN_TEXT.matcher(text).replaceAll(m -> Matcher.quoteReplacement(
                links.isOwn(m.group()) ? links.relativize(m.group()) : m.group()));
    }

    private void inlineChildren(Element e, List<ObjectNode> marks, ArrayNode run, List<ObjectNode> lifted, ArrayNode out) {
        for (Node child : e.childNodes()) {
            inline(child, marks, run, lifted, out);
        }
    }

    private void link(Element a, List<ObjectNode> marks, ArrayNode run, List<ObjectNode> lifted) {
        String text = a.text().strip();
        ArrayNode noteTarget = F.arrayNode();
        Optional<String> href = href(a.attr("href"), text, noteTarget);
        List<ObjectNode> inner = marks;
        if (href.isPresent()) {
            ObjectNode attrs = F.objectNode().put("href", href.get());
            if ("_blank".equals(a.attr("target"))) {
                attrs.put("target", "_blank");
            }
            inner = with(marks, (ObjectNode) F.objectNode().put("type", "link").set("attrs", attrs));
        }
        inlineChildren(a, inner, run, lifted, F.arrayNode());
        if (href.isEmpty() && !noteTarget.isEmpty()) {
            // the note for a link to a file that was not imported, right after the link text
            noteTarget.get(0).path("content").forEach(n -> run.add(n.deepCopy()));
        }
    }

    /**
     * The URL to link to: imported files become media paths, own addresses paths; empty for files
     * that were not imported (a note goes to {@code notes}) and for forbidden schemes.
     */
    private Optional<String> href(String href, String text, ArrayNode notes) {
        if (href == null || href.isBlank()) {
            return Optional.empty();
        }
        String url = href.strip().startsWith("//") ? "https:" + href.strip() : href.strip();
        Links.Upload upload = links.upload(url);
        if (upload instanceof Links.Upload.Imported imported) {
            return Optional.of(imported.path());
        }
        if (upload instanceof Links.Upload.Skipped skipped) {
            remarks.add(Remarks.NOT_IMPORTED_FILES, skipped.filename() + " (" + skipped.reason() + ")");
            ArrayNode run = F.arrayNode();
            addText(run, " (Datei „" + skipped.filename() + "“ nicht übernommen)", List.of(mark("italic")));
            notes.add(paragraphNode(run));
            return Optional.empty();
        }
        String relative = links.relativize(url);
        return UrlPolicy.check(relative);
    }

    // ---------------------------------------------------------------- nodes

    private void img(Element img, String caption, String align, ArrayNode out) {
        Optional<UUID> id = imageId(img);
        if (id.isPresent()) {
            out.add(imageNode(id.get(), img.attr("alt"), caption, align));
            return;
        }
        Links.Upload upload = links.upload(img.attr("src"));
        switch (upload) {
            case Links.Upload.Imported imported when imported.image() ->
                    out.add(imageNode(imported.publicId(), img.attr("alt"), caption, align));
            case Links.Upload.Skipped skipped -> {
                remarks.add(Remarks.NOT_IMPORTED_FILES, skipped.filename() + " (" + skipped.reason() + ")");
                note("Bild „" + skipped.filename() + "“ wurde nicht übernommen.", out);
            }
            default -> {
                String src = img.attr("src");
                if (!src.isBlank()) {
                    remarks.add(Remarks.NOT_IMPORTED_FILES, "externes Bild " + (links.isOwn(src) ? filename(src) : src));
                }
            }
        }
    }

    private Optional<UUID> imageId(Element img) {
        Matcher m = WP_IMAGE_CLASS.matcher(img.className());
        if (m.find()) {
            Optional<UUID> id = links.image(Long.parseLong(m.group(1)));
            if (id.isPresent()) {
                return id;
            }
        }
        return Optional.empty();
    }

    private Optional<UUID> uploadedImage(String src) {
        return links.upload(src) instanceof Links.Upload.Imported imported && imported.image()
                ? Optional.of(imported.publicId()) : Optional.empty();
    }

    private static ObjectNode imageNode(UUID id, String alt, String caption, String align) {
        ObjectNode attrs = F.objectNode().put("mediaId", id.toString());
        if (alt != null && !alt.isBlank()) {
            attrs.put("alt", limit(alt.strip(), MAX_ALT));
        }
        if (caption != null && !caption.isBlank()) {
            attrs.put("caption", limit(caption.strip(), MAX_CAPTION));
        }
        if (align != null) {
            attrs.put("align", align);
        }
        return (ObjectNode) F.objectNode().put("type", "image").set("attrs", attrs);
    }

    private static void galleryNode(List<UUID> ids, int columns, String align, ArrayNode out) {
        if (ids.size() == 1) {
            out.add(imageNode(ids.getFirst(), null, null, align));
            return;
        }
        for (int from = 0; from < ids.size(); from += MAX_GALLERY) {
            ArrayNode list = F.arrayNode();
            ids.subList(from, Math.min(ids.size(), from + MAX_GALLERY)).forEach(id -> list.add(id.toString()));
            ObjectNode attrs = F.objectNode();
            attrs.set("mediaIds", list);
            attrs.put("columns", Math.clamp(columns, 2, 4));
            if (align != null) {
                attrs.put("align", align);
            }
            out.add(F.objectNode().put("type", "gallery").set("attrs", attrs));
        }
    }

    private void embedUrl(String url, String caption, String align, ArrayNode out) {
        embedUrl(url, caption, align, null, out);
    }

    /** {@code meta}: from the iframe in the content itself; else from the cached oEmbed answer. */
    private void embedUrl(String url, String caption, String align, EmbedMeta meta, ArrayNode out) {
        if (url == null || url.isBlank()) {
            return;
        }
        String value = url.strip().startsWith("//") ? "https:" + url.strip() : url.strip();
        Optional<Embeds.Embed> embed = Embeds.parse(value);
        if (embed.isPresent()) {
            ObjectNode attrs = F.objectNode().put("url", value);
            if (caption != null && !caption.isBlank()) {
                attrs.put("caption", limit(caption.strip(), MAX_CAPTION));
            }
            EmbedMeta cached = oembeds.get(embed.get().playerUrl());
            Integer height = meta != null && meta.height() != null ? meta.height()
                    : cached == null ? null : cached.height();
            String title = meta != null && meta.title() != null ? meta.title()
                    : cached == null ? null : cached.title();
            // Only charts: a video keeps its aspect ratio, whatever height WordPress stored.
            if (height != null && embed.get().chart()) {
                attrs.put("height", height);
            }
            if (title != null) {
                attrs.put("title", title);
            }
            if (align != null) {
                attrs.put("align", align);
            }
            out.add(F.objectNode().put("type", "embed").set("attrs", attrs));
            return;
        }
        // WordPress also embeds the address of a file.
        switch (links.upload(value)) {
            case Links.Upload.Imported imported -> {
                out.add(mediumNode(imported, caption, align));
                return;
            }
            case Links.Upload.Skipped skipped -> {
                notImported(MediaFiles.label(value), skipped, out);
                return;
            }
            case Links.Upload.None none -> {
                // a page or a foreign provider
            }
        }
        String relative = links.relativize(value);
        Optional<String> href = UrlPolicy.check(relative);
        if (href.isEmpty()) {
            return;
        }
        if (!links.isOwn(value)) {
            remarks.add(Remarks.EMBEDS, value);
        }
        out.add(linkParagraph(href.get(), caption != null && !caption.isBlank() ? caption.strip() : href.get()));
    }

    /**
     * HTML with own links and uploads rewritten like in documents: links to imported files point to
     * the medium, own addresses become paths, links to files that were not imported become text,
     * images that were not imported are removed, audio and video become a link or are removed. Not sanitized; the caller does that.
     */
    public String cleanHtml(String html) {
        Element body = Jsoup.parseBodyFragment(html == null ? "" : html).body();
        for (Element a : body.select("a[href]")) {
            Optional<String> href = href(a.attr("href"), a.text(), F.arrayNode());
            if (href.isPresent()) {
                a.attr("href", href.get());
            } else {
                a.unwrap();
            }
        }
        for (Element img : body.select("img")) {
            Links.Upload upload = links.upload(img.attr("src"));
            if (upload instanceof Links.Upload.Imported imported) {
                img.attr("src", imported.path());
                img.removeAttr("srcset");
            } else {
                img.remove();
            }
        }
        for (Element media : body.select("audio, video")) {
            List<String> sources = sources(media);
            Optional<Links.Upload.Imported> imported = firstImported(sources);
            if (imported.isPresent()) {
                media.replaceWith(new Element("a").attr("href", imported.get().path())
                        .text(filename(sources.getFirst())));
            } else {
                media.remove();
            }
        }
        for (Element iframe : body.select("iframe")) {
            iframe.remove();
        }
        return body.html();
    }

    /** A sanitized html block, with own links and uploads rewritten; dropped if nothing is left. */
    private void htmlNode(String html, String tag, ArrayNode out) {
        Element body = Jsoup.parseBodyFragment(cleanHtml(html)).body();
        String sanitized = HtmlSanitizer.sanitize(body.html()).toString().strip();
        Element check = Jsoup.parseBodyFragment(sanitized).body();
        if (check.text().isBlank() && check.select("img, hr").isEmpty()) {
            return;
        }
        remarks.add(Remarks.HTML, "<" + tag + ">");
        out.add(F.objectNode().put("type", "html").set("attrs", F.objectNode().put("html", sanitized)));
    }

    private void note(String text, ArrayNode out) {
        ArrayNode run = F.arrayNode();
        addText(run, text, List.of(mark("italic")));
        out.add(paragraphNode(run));
    }

    private static void flush(ArrayNode run, List<ObjectNode> lifted, ArrayNode out) {
        trim(run);
        if (!run.isEmpty()) {
            out.add(paragraphNode(run.deepCopy()));
        }
        run.removeAll();
        out.addAll(lifted);
        lifted.clear();
    }

    private static ObjectNode paragraphNode(ArrayNode run) {
        ObjectNode p = F.objectNode().put("type", "paragraph");
        if (!run.isEmpty()) {
            p.set("content", run);
        }
        return p;
    }

    /** Drops whitespace and line breaks at the start and end of a run. */
    private static void trim(ArrayNode run) {
        while (!run.isEmpty() && blank(run.get(0))) {
            run.remove(0);
        }
        while (!run.isEmpty() && blank(run.get(run.size() - 1))) {
            run.remove(run.size() - 1);
        }
        if (run.isEmpty()) {
            return;
        }
        if (run.get(0).has("text")) {
            ((ObjectNode) run.get(0)).put("text", run.get(0).get("text").asText().stripLeading());
        }
        JsonNode last = run.get(run.size() - 1);
        if (last.has("text")) {
            ((ObjectNode) last).put("text", last.get("text").asText().stripTrailing());
        }
    }

    private static boolean blank(JsonNode node) {
        return node.path("type").asText().equals("hardBreak")
                || node.has("text") && node.get("text").asText().isBlank();
    }

    private static void addText(ArrayNode run, String text, List<ObjectNode> marks) {
        if (text.isEmpty()) {
            return;
        }
        if (!run.isEmpty()) {
            JsonNode last = run.get(run.size() - 1);
            if (last.has("text") && marksOf(last).equals(marks)) {
                ((ObjectNode) last).put("text", last.get("text").asText() + text);
                return;
            }
        }
        ObjectNode node = F.objectNode().put("type", "text").put("text", text);
        if (!marks.isEmpty()) {
            ArrayNode array = F.arrayNode();
            marks.forEach(array::add);
            node.set("marks", array);
        }
        run.add(node);
    }

    private static List<JsonNode> marksOf(JsonNode text) {
        List<JsonNode> marks = new ArrayList<>();
        text.path("marks").forEach(marks::add);
        return marks;
    }

    private static ObjectNode mark(String type) {
        return F.objectNode().put("type", type);
    }

    private static List<ObjectNode> with(List<ObjectNode> marks, ObjectNode mark) {
        if (marks.stream().anyMatch(m -> m.path("type").asText().equals(mark.path("type").asText()))) {
            return marks;
        }
        List<ObjectNode> all = new ArrayList<>(marks);
        all.add(mark);
        return List.copyOf(all);
    }

    private static Optional<Element> first(Block b, String selector) {
        return Optional.ofNullable(Jsoup.parseBodyFragment(b.innerHtml()).body().selectFirst(selector));
    }

    private static String align(JsonNode attrs) {
        String align = attrs.path("align").asText("");
        return align.equals("wide") || align.equals("full") ? align : null;
    }

    private static void align(JsonNode attrs, ObjectNode node) {
        String align = align(attrs);
        if (align != null) {
            node.set("attrs", F.objectNode().put("align", align));
        }
    }

    private static void span(Element cell, String name, int max, ObjectNode attrs) {
        try {
            int value = Integer.parseInt(cell.attr(name));
            if (value > 1 && value <= max) {
                attrs.put(name, value);
            }
        } catch (NumberFormatException ignored) {
            // not set
        }
    }

    /** The decoded file name in a URL, for notes. */
    public static String filename(String url) {
        if (url == null || url.isBlank()) {
            return "unbekannt";
        }
        String path = url.replaceAll("[?#].*$", "");
        String name = path.substring(path.lastIndexOf('/') + 1);
        try {
            name = URLDecoder.decode(name.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ignored) {
            // keep as is
        }
        return name.isBlank() ? "unbekannt" : name;
    }

    private static String limit(String text, int max) {
        return text.length() > max ? text.substring(0, max).strip() : text;
    }
}
