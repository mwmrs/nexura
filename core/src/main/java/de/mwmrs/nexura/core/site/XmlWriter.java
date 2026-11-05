package de.mwmrs.nexura.core.site;

import java.io.StringWriter;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/**
 * A small wrapper around the JDK's {@link XMLStreamWriter}: it escapes text and attributes, and
 * {@link #clean} drops characters XML 1.0 does not allow (control characters in a title would
 * otherwise make the whole feed unreadable).
 */
final class XmlWriter {

    private final StringWriter out = new StringWriter();
    private final XMLStreamWriter xml;

    XmlWriter() {
        try {
            xml = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(out);
            xml.writeStartDocument("UTF-8", "1.0");
            xml.writeCharacters("\n");
        } catch (XMLStreamException e) {
            throw new IllegalStateException(e);
        }
    }

    XmlWriter start(String name) {
        return run(() -> xml.writeStartElement(name));
    }

    XmlWriter namespace(String prefix, String uri) {
        return run(() -> {
            if (prefix.isEmpty()) {
                xml.writeDefaultNamespace(uri);
            } else {
                xml.writeNamespace(prefix, uri);
            }
        });
    }

    XmlWriter attribute(String name, String value) {
        return run(() -> xml.writeAttribute(name, clean(value)));
    }

    XmlWriter text(String text) {
        return run(() -> xml.writeCharacters(clean(text)));
    }

    XmlWriter end() {
        return run(xml::writeEndElement);
    }

    /** {@code <name>text</name>}; nothing for null. */
    XmlWriter element(String name, String text) {
        if (text == null) {
            return this;
        }
        return run(() -> {
            xml.writeStartElement(name);
            xml.writeCharacters(clean(text));
            xml.writeEndElement();
        });
    }

    /** An empty element with attributes as name/value pairs. */
    XmlWriter empty(String name, String... attributes) {
        return run(() -> {
            xml.writeEmptyElement(name);
            for (int i = 0; i + 1 < attributes.length; i += 2) {
                xml.writeAttribute(attributes[i], clean(attributes[i + 1]));
            }
        });
    }

    String finish() {
        run(() -> {
            xml.writeEndDocument();
            xml.close();
        });
        return out.toString() + "\n";
    }

    /** Removes characters outside the XML 1.0 {@code Char} production. */
    static String clean(String text) {
        StringBuilder result = null;
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            int next = i + Character.charCount(c);
            boolean allowed = c == 0x9 || c == 0xA || c == 0xD || (c >= 0x20 && c <= 0xD7FF)
                    || (c >= 0xE000 && c <= 0xFFFD) || (c >= 0x10000 && c <= 0x10FFFF);
            if (!allowed && result == null) {
                result = new StringBuilder(text.length()).append(text, 0, i);
            } else if (allowed && result != null) {
                result.appendCodePoint(c);
            }
            i = next;
        }
        return result == null ? text : result.toString();
    }

    private XmlWriter run(Step step) {
        try {
            step.run();
        } catch (XMLStreamException e) {
            throw new IllegalStateException(e);
        }
        return this;
    }

    @FunctionalInterface
    private interface Step {
        void run() throws XMLStreamException;
    }
}
