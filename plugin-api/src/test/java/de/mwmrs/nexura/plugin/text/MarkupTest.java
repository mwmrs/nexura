package de.mwmrs.nexura.plugin.text;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class MarkupTest {

    private static Segment text(String text) {
        return new Segment(text, null);
    }

    @Test
    void plainTextKeepsItsMeaning() {
        assertEquals(List.of(text("Erste Hochrechnung <b>fett</b> & 2*3 = 6")),
                Markup.inline("Erste Hochrechnung <b>fett</b> & 2*3 = 6"));
        assertEquals(List.of(text("Bürger*innen und Lehrer*innen")), Markup.inline("Bürger*innen und Lehrer*innen"));
        assertEquals(List.of(text("ein * Stern und ** zwei")), Markup.inline("ein * Stern und ** zwei"));
        assertEquals(List.of(text("[kein Link] (und keine Adresse)")), Markup.inline("[kein Link] (und keine Adresse)"));
    }

    @Test
    void boldAndItalic() {
        assertEquals(List.of(text("Das ist "), new Segment("wichtig", null, true, false), text(" und "),
                new Segment("betont", null, false, true), text(".")),
                Markup.inline("Das ist **wichtig** und *betont*."));
        assertEquals(List.of(new Segment("kursiv ", null, false, true), new Segment("fett", null, true, true),
                new Segment(" kursiv", null, false, true)), Markup.inline("*kursiv **fett** kursiv*"));
        assertEquals(List.of(new Segment("die Bürger*innen", null, true, false)),
                Markup.inline("**die Bürger*innen**"));
    }

    @Test
    void unclosedOrSpacedMarkersStayText() {
        assertEquals(List.of(text("**offen und *auch")), Markup.inline("**offen und *auch"));
        assertEquals(List.of(text("** nicht fett **")), Markup.inline("** nicht fett **"));
        assertEquals(List.of(text("*a*b")), Markup.inline("*a*b"));
    }

    @Test
    void backslashKeepsMarkersLiteral() {
        assertEquals(List.of(text("*kein* [Link] \\")), Markup.inline("\\*kein\\* \\[Link\\] \\\\"));
        assertEquals(List.of(text("[Link]("), new Segment("example.org", "https://example.org"), text(")")),
                Markup.inline("\\[Link\\](https://example.org)"), "the address alone still links");
    }

    @Test
    void linksWithShortText() {
        assertEquals(List.of(text("Mehr "), new Segment("im Artikel", "https://example.org/a?b=1"), text(".")),
                Markup.inline("Mehr [im Artikel](https://example.org/a?b=1)."));
        assertEquals(List.of(new Segment("fett", "https://example.org", true, false)),
                Markup.inline("**[fett](https://example.org)**"));
    }

    @Test
    void onlyHttpLinksAreLinks() {
        assertEquals(List.of(text("[x](javascript:alert(1))")), Markup.inline("[x](javascript:alert(1))"));
        assertEquals(List.of(text("[x](javascript:alert)")), Markup.inline("[x](javascript:alert)"));
        assertEquals(List.of(text("[x](/relativ)")), Markup.inline("[x](/relativ)"));
        assertEquals(List.of(text("[x](https://)")), Markup.inline("[x](https://)"));
    }

    @Test
    void bareAddressesShowTheirHost() {
        assertEquals(List.of(text("Siehe "), new Segment("example.org", "https://www.example.org/wahl"), text(".")),
                Markup.inline("Siehe https://www.example.org/wahl."));
        assertEquals(List.of(text("xhttps://example.org")), Markup.inline("xhttps://example.org"));
        assertEquals(List.of(new Segment("sub.example.org", "http://Sub.Example.org/a_b_")),
                Markup.inline("http://Sub.Example.org/a_b_"));
    }

    @Test
    void paragraphsAndLists() {
        List<Markup.Block> blocks = Markup.blocks("Einleitung\nzweite Zeile\n- eins\n* zwei\n\nSchluss");
        assertEquals(3, blocks.size());
        assertEquals(new Markup.Block(false, List.of(new Line(List.of(text("Einleitung"))),
                new Line(List.of(text("zweite Zeile"))))), blocks.get(0));
        assertEquals(new Markup.Block(true, List.of(new Line(List.of(text("eins"))),
                new Line(List.of(text("zwei"))))), blocks.get(1));
        assertEquals(new Markup.Block(false, List.of(new Line(List.of(text("Schluss"))))), blocks.get(2));
        assertEquals(List.of(), Markup.blocks(""));
        assertEquals(new Markup.Block(false, List.of(new Line(List.of(text("-kein Punkt"))))),
                Markup.blocks("-kein Punkt").get(0));
    }

    @Test
    void plainWithoutMarkup() {
        assertEquals("Lage **ruhig** Mehr im Artikel eins",
                Markup.plain("Lage \\*\\*ruhig\\*\\*\nMehr [im Artikel](https://example.org)\n\n- eins"));
        assertEquals("Lage ruhig", Markup.plain("Lage **ruhig**"));
    }
}
