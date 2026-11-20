package de.mwmrs.nexura.importer.wp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PhpUnserializerTest {

    @Test
    void readsScalars() {
        assertNull(PhpUnserializer.unserialize("N;"));
        assertEquals(true, PhpUnserializer.unserialize("b:1;"));
        assertEquals(false, PhpUnserializer.unserialize("b:0;"));
        assertEquals(-42L, PhpUnserializer.unserialize("i:-42;"));
        assertEquals(1.5, PhpUnserializer.unserialize("d:1.5;"));
        assertEquals(Double.POSITIVE_INFINITY, PhpUnserializer.unserialize("d:INF;"));
        assertEquals("", PhpUnserializer.unserialize("s:0:\"\";"));
    }

    @Test
    void countsStringLengthInUtf8Bytes() {
        assertEquals("Größe", PhpUnserializer.unserialize("s:7:\"Größe\";"));
        assertEquals("a\"b;c", PhpUnserializer.unserialize("s:5:\"a\"b;c\";"));
        assertThrows(PhpFormatException.class, () -> PhpUnserializer.unserialize("s:5:\"Größe\";"));
    }

    @Test
    void readsNestedArraysInOrder() {
        Object value = PhpUnserializer.unserialize(
                "a:3:{s:6:\"author\";b:1;i:0;a:1:{s:1:\"x\";i:1;}s:4:\"name\";s:3:\"Ben\";}");
        Map<?, ?> map = (Map<?, ?>) value;
        assertEquals(List.of("author", 0L, "name"), List.copyOf(map.keySet()));
        assertEquals(Map.of("x", 1L), map.get(0L));
    }

    @Test
    void extractsRolesFromCapabilities() {
        assertEquals(List.of("editor", "author"), PhpUnserializer.trueKeys(PhpUnserializer.unserialize(
                "a:3:{s:6:\"editor\";b:1;s:6:\"author\";b:1;s:10:\"subscriber\";b:0;}")));
        assertEquals(List.of(), PhpUnserializer.trueKeys("not an array"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "O:8:\"stdClass\":0:{}",
            "C:11:\"ArrayObject\":21:{x:i:0;a:0:{};m:a:0:{}}",
            "a:1:{i:0;r:1;}",
            "a:1:{i:0;R:1;}",
            "E:7:\"Foo:Bar\";",
            "a:1:{a:0:{}i:1;}",
            "b:2;",
            "i:;",
            "i:99999999999999999999;",
            "d:1e;",
            "s:3:\"ab\";",
            "s:-1:\"\";",
            "s:999:\"x\";",
            "a:2:{i:0;i:1;}",
            "a:-1:{}",
            "a:1:{i:0;i:1;",
            "i:1;i:2;",
            "",
            "x"})
    void rejectsUnsupportedOrBrokenInput(String input) {
        assertThrows(PhpFormatException.class, () -> PhpUnserializer.unserialize(input));
    }

    @Test
    void limitsDepthSizeAndElements() {
        String deep = "a:1:{i:0;".repeat(PhpUnserializer.MAX_DEPTH + 1) + "N;" + "}".repeat(PhpUnserializer.MAX_DEPTH + 1);
        assertThrows(PhpFormatException.class, () -> PhpUnserializer.unserialize(deep));
        String ok = "a:1:{i:0;".repeat(PhpUnserializer.MAX_DEPTH) + "N;" + "}".repeat(PhpUnserializer.MAX_DEPTH);
        PhpUnserializer.unserialize(ok);

        StringBuilder many = new StringBuilder("a:9000:{");
        for (int i = 0; i < 9000; i++) {
            many.append("i:").append(i).append(";N;");
        }
        assertThrows(PhpFormatException.class, () -> PhpUnserializer.unserialize(many.append('}').toString()));

        String big = "s:" + (PhpUnserializer.MAX_BYTES) + ":\"" + "x".repeat(PhpUnserializer.MAX_BYTES) + "\";";
        assertThrows(PhpFormatException.class, () -> PhpUnserializer.unserialize(big));
    }

    @Test
    void recognizesSerializedValuesLikeWordPress() {
        assertTrue(PhpUnserializer.looksSerialized("a:0:{}"));
        assertTrue(PhpUnserializer.looksSerialized("s:1:\"x\";"));
        assertTrue(PhpUnserializer.looksSerialized("N;"));
        assertFalse(PhpUnserializer.looksSerialized("administrator"));
        assertFalse(PhpUnserializer.looksSerialized(null));
    }
}
