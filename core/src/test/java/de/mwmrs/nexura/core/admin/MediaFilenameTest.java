package de.mwmrs.nexura.core.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.mwmrs.nexura.core.media.MediaFormat;
import org.junit.jupiter.api.Test;

/** File names are kept for display only: without paths, control and bidi formatting characters. */
class MediaFilenameTest {

    @Test
    void stripsPathsAndInvisibleCharacters() {
        assertEquals("Urlaub.jpg", MediaManager.filename("../../etc/Urlaub.jpg", MediaFormat.JPEG));
        assertEquals("Urlaub.jpg", MediaManager.filename("C:\\Bilder\\Urlaub.jpg", MediaFormat.JPEG));
        // U+202E would show "Urlaubgpj.exe" as "Urlaubexe.jpg".
        assertEquals("Urlaubgpj.exe", MediaManager.filename("Urlaub\u202egpj.exe", MediaFormat.JPEG));
        assertEquals("Bild.png", MediaManager.filename(" Bild\u0000\n.png ", MediaFormat.PNG));
    }

    @Test
    void namesWhatIsLeftEmpty() {
        assertEquals("datei.pdf", MediaManager.filename(null, MediaFormat.PDF));
        assertEquals("datei.gif", MediaManager.filename("../", MediaFormat.GIF));
        assertEquals("datei.gif", MediaManager.filename("..", MediaFormat.GIF));
        assertEquals(255, MediaManager.filename("a".repeat(300) + ".jpg", MediaFormat.JPEG).length());
    }
}
