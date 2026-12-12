package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class UiStackTest {
    private final ScrollPane scroll = new ScrollPane();
    private final UiBounds view = new UiBounds(20, 100, 300, 200);

    @Test
    void collapsingAtTheBottomClampsScrollBeforePlacingRows() {
        var tall = new UiStack<>(List.of(56, 56, 300), Integer::doubleValue, 8, 6);
        tall.visible(scroll, view, 0);
        scroll.scrollTo(scroll.max());
        assertEquals(238, scroll.offset());

        var shortList = new UiStack<>(List.of(56, 56, 56), Integer::doubleValue, 8, 6);
        var drawn = shortList.visible(scroll, view, 0);

        assertEquals(0, scroll.offset());
        assertEquals(108, drawn.getFirst().bounds().y());
        assertEquals(drawn, shortList.visible(scroll, view, 0));
    }

    @Test
    void keepsBothPartiallyVisibleRowsAtTheirUnclippedPositions() {
        var stack = new UiStack<>(List.of(20, 140, 180, 90), Integer::doubleValue, 8, 6);
        stack.visible(scroll, view, 0);
        scroll.scrollTo(80);

        assertEquals(List.of(
                new UiStack.Row<>(140, new UiBounds(20, 54, 300, 140)),
                new UiStack.Row<>(180, new UiBounds(20, 200, 300, 180))),
                stack.visible(scroll, view, 0));
    }

    @Test
    void includesDecorationsAboveTheNextCardWithoutAddingScrollRoom() {
        var stack = new UiStack<>(List.of(190, 60), Integer::doubleValue, 8, 6);
        assertEquals(1, stack.visible(scroll, view, 0).size());
        assertEquals(2, stack.visible(scroll, view, 5).size());
        assertEquals(70, scroll.max());

        scroll.scrollTo(60);
        assertTrue(stack.visible(scroll, new UiBounds(20, 100, 300, 0), 5).isEmpty());
    }
}
