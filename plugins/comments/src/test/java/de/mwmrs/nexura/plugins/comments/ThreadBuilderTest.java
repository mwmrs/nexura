package de.mwmrs.nexura.plugins.comments;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class ThreadBuilderTest {

    record Row(long id, Long parent) {
    }

    record Node(long id, List<Node> replies) {
    }

    @Test
    void nestsRepliesInOrderAndDropsOrphans() {
        List<Row> rows = List.of(new Row(1, null), new Row(2, 1L), new Row(3, null), new Row(4, 2L),
                new Row(5, 1L), new Row(6, 99L), new Row(7, 6L));
        List<Node> tree = ThreadBuilder.build(rows, Row::id, Row::parent, (row, replies) -> new Node(row.id(), replies));
        assertEquals(List.of(
                new Node(1, List.of(new Node(2, List.of(new Node(4, List.of()))), new Node(5, List.of()))),
                new Node(3, List.of())), tree);
    }
}
