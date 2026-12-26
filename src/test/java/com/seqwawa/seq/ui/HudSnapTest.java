package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.ui.unlock.UnlockOverlay;
import java.util.List;
import org.junit.jupiter.api.Test;

class HudSnapTest {
    private static final UiBounds ROOM = new UiBounds(7, 7, 946, 526);

    private static HudSnap snap(float x, float y, UiBounds... others) {
        return HudSnap.lines(new UiBounds(x, y, 48, 32), ROOM, List.of(others), 6, null);
    }

    @Test
    void aPieceSnapsToTheCentreAndTheEdges() {
        var centre = snap(459, 250);
        assertEquals(456, centre.x());
        assertEquals(254, centre.y());
        assertEquals(480, centre.across().at());
        var corner = snap(903, 4);
        assertEquals(905, corner.x());
        assertEquals(7, corner.y());
    }

    @Test
    void awayFromEverythingItGoesExactlyWhereItIsDropped() {
        var free = snap(300, 120);
        assertEquals(300, free.x());
        assertEquals(120, free.y());
        assertNull(free.across());
        assertNull(free.down());
    }

    @Test
    void itLinesUpWithTheNearestOtherPiece() {
        var other = new UiBounds(200, 300, 100, 60);
        var left = snap(203, 120, other);
        assertEquals(200, left.x());
        assertEquals(120, left.across().from());
        assertEquals(360, left.across().to());
        assertEquals(252, snap(250, 120, other).x(), "right edges");
        assertEquals(226, snap(228, 120, other).x(), "centres");
    }

    @Test
    void piecesSitSideBySideWithAnEvenGap() {
        var other = new UiBounds(200, 300, 100, 60);
        assertEquals(372, snap(230, 369, other).y(), "below it");
        assertEquals(256, snap(230, 259, other).y(), "above it");
        assertEquals(312, snap(309, 310, other).x(), "to its right");
        assertEquals(369, snap(500, 369, other).y(), "but only when they are near each other");
    }

    @Test
    void aCaughtPieceNeedsAFirmerPullToLeave() {
        var box = new UiBounds(449, 120, 48, 32);
        assertNull(HudSnap.lines(box, ROOM, List.of(), 6, null).across());
        var caught = HudSnap.lines(new UiBounds(455, 120, 48, 32), ROOM, List.of(), 6, null);
        assertEquals(456, HudSnap.lines(box, ROOM, List.of(), 6, caught).x());
    }

    @Test
    void theGridGrowsFromTheMiddleOfTheScreen() {
        var left = HudSnap.grid(new UiBounds(203, 118, 48, 32), ROOM, 10);
        assertEquals(200, left.x());
        assertEquals(120, left.y());
        var right = HudSnap.grid(new UiBounds(703, 418, 48, 32), ROOM, 10);
        assertEquals(750, right.x() + 48, "the outer edge lands on a line");
        assertEquals(450, right.y() + 32);
        assertEquals(905, HudSnap.grid(new UiBounds(904, 418, 48, 32), ROOM, 10).x(), 5, "and never leaves the screen");
    }

    @Test
    void jumpingStopsAtEveryEdgeAndCentreOnTheWay() {
        var others = List.of(new float[] {200, 100});
        assertEquals(200, HudSnap.jump(7, 48, 7, 953, others, 1));
        assertEquals(226, HudSnap.jump(200, 48, 7, 953, others, 1));
        assertEquals(252, HudSnap.jump(226, 48, 7, 953, others, 1));
        assertEquals(456, HudSnap.jump(252, 48, 7, 953, others, 1));
        assertEquals(905, HudSnap.jump(456, 48, 7, 953, others, 1));
        assertEquals(905, HudSnap.jump(905, 48, 7, 953, others, 1));
        assertEquals(456, HudSnap.jump(905, 48, 7, 953, others, -1));
    }

    @Test
    void popupsStartBelowTheQueueTimersInTheSameCorner() {
        UiBounds alone = UnlockOverlay.sampleBounds(960, 540, null);
        assertEquals(960, alone.right());
        var queues = new UiBounds(660, 7, 293, 69);
        UiBounds below = UnlockOverlay.sampleBounds(960, 540, queues);
        assertEquals(alone.x(), below.x());
        assertEquals(queues.bottom() + 12, below.y());
        var elsewhere = new UiBounds(7, 7, 293, 69);
        assertEquals(alone, UnlockOverlay.sampleBounds(960, 540, elsewhere));
    }

    @Test
    void aSpringComesToRest() {
        UiMotion.setting().setValue(true);
        UiMotion.nextFrame();
        try {
            var spring = new Spring(560, 28);
            spring.shift(300);
            spring.settle(1 / 60f, 0);
            assertTrue(spring.value > 100 && spring.value < 300);
            for (int i = 0; i < 200; i++) {
                spring.settle(1 / 60f, 0);
                assertTrue(spring.value > -10, "a long flight home does not sail past");
            }
            assertEquals(0, spring.value);
        } finally {
            UiMotion.setting().setValue(false);
        }
    }
}
