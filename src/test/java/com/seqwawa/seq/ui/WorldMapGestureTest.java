package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WorldMapGestureTest {
    @Test
    void aClickWaitsForReleaseAndToleratesASmallWobble() {
        var actions = new ArrayList<String>();
        var gesture = new WorldMapGesture(() -> actions.add("select"), (x, y) -> fail());
        gesture.drag(2, 1);
        gesture.drag(-1, -2);
        assertTrue(actions.isEmpty());
        assertFalse(gesture.panning());
        gesture.release();
        assertEquals(List.of("select"), actions);
    }

    @Test
    void panningIncludesEarlyMotionAndNeverClicksEvenWhenReturningToTheStart() {
        record Move(double x, double y) {}
        var moves = new ArrayList<Move>();
        var gesture = new WorldMapGesture(() -> fail(), (x, y) -> moves.add(new Move(x, y)));
        gesture.drag(1, -1);
        assertTrue(moves.isEmpty());
        gesture.drag(1, -2);
        assertTrue(gesture.panning());
        gesture.drag(-2, 3);
        gesture.release();
        assertEquals(List.of(new Move(2, -3), new Move(-2, 3)), moves);
    }
}
