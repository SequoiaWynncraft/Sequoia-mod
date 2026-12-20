package com.seqwawa.seq.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.utils.ColorRamp;
import com.seqwawa.seq.utils.RankGradientAnimation;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.Test;

class GlyphSweepTest {

    private static final ColorRamp RAMP = ColorRamp.of(List.of(0x000000, 0xC86432));
    private static final int OPAQUE = 0xFF000000;
    private static final int TEXT = OPAQUE | 0x123456;
    private static final int SHADOW = OPAQUE | 0x040D15;

    private record Painted(ColorRamp ramp, float left, float scale, float phase) {}

    private static final class Recorder implements GlyphSweep.Glyph {
        private final TextColor color;
        private Painted painted;

        private Recorder(TextColor color) {
            this.color = color;
        }

        @Override
        public TextColor seq$color() {
            return color;
        }

        @Override
        public void seq$sweep(ColorRamp ramp, float left, float scale, float phase) {
            painted = new Painted(ramp, left, scale, phase);
        }
    }

    @Test
    void givesEachCornerTheRampAtItsOwnX() {
        GlyphSweep.begin(RAMP, 10f, 1f / 40f, Float.NaN, TEXT, 1f);

        assertEquals(OPAQUE, paintAt(10f, TEXT));
        assertEquals(OPAQUE | 0x32190D, paintAt(20f, TEXT));
        assertEquals(OPAQUE | 0x643219, paintAt(30f, TEXT));
        assertEquals(OPAQUE | 0xC86432, paintAt(50f, TEXT));
    }

    @Test
    void neighbouringGlyphsMeetAtTheSameColourSoNoStepShowsBetweenLetters() {
        GlyphSweep.begin(RAMP, 0f, 1f / 60f, Float.NaN, TEXT, 1f);
        int rightEdgeOfOneLetter = paintAt(24f, TEXT);

        GlyphSweep.begin(RAMP, 0f, 1f / 60f, Float.NaN, TEXT, 1f);
        int leftEdgeOfTheNext = paintAt(24f, TEXT);

        assertEquals(rightEdgeOfOneLetter, leftEdgeOfTheNext);
    }

    @Test
    void holdsTheEndStopsOutsideTheRun() {
        GlyphSweep.begin(RAMP, 10f, 1f / 40f, Float.NaN, TEXT, 1f);

        assertEquals(OPAQUE, paintAt(8f, TEXT), "an italic's sheared corner left of the run");
        assertEquals(OPAQUE | 0xC86432, paintAt(53f, TEXT), "an italic's sheared corner right of the run");
    }

    @Test
    void shadesTheShadowFromTheSameRampOneShadowOffsetBack() {
        GlyphSweep.begin(RAMP, 10f, 1f / 40f, Float.NaN, TEXT, 1f);

        assertEquals(OPAQUE | 0x0C0603, paintAt(21f, SHADOW));
        assertEquals(OPAQUE | 0x32190C, paintAt(51f, SHADOW));
    }

    @Test
    void keepsTheAlphaOfAFadingLine() {
        int fading = 0x80000000 | 0x123456;
        GlyphSweep.begin(RAMP, 10f, 1f / 40f, Float.NaN, fading, 1f);

        assertEquals(0x80000000 | 0xC86432, paintAt(50f, fading));
        assertEquals(0x80000000 | 0x32190C, paintAt(51f, 0x80000000 | 0x040D15));
    }

    @Test
    void leavesGlyphsWithoutASweepAndOtherColoursAlone() {
        GlyphSweep.begin(null, 0f, 0f, Float.NaN, TEXT, 1f);
        assertEquals(TEXT, paintAt(20f, TEXT), "a solid rank, or any other text");

        GlyphSweep.begin(RAMP, 10f, 1f / 40f, Float.NaN, TEXT, 1f);
        assertEquals(0xFF2A2A2A, paintAt(20f, 0xFF2A2A2A), "a shadow colour the style chose itself");
    }

    @Test
    void scrollsAnAnimatedRampAndStartsWhereTheStillOneDoes() {
        assertEquals(
                GlyphSweep.rgbAt(RAMP, 10f, 1f / 40f, Float.NaN, 30f),
                GlyphSweep.rgbAt(RAMP, 10f, 1f / 40f, 0f, 30f));
        assertEquals(RAMP.scroll(0.5d, 0.25d), GlyphSweep.rgbAt(RAMP, 10f, 1f / 40f, 0.25f, 30f));
    }

    @Test
    void movesCornersOffWynncraftShaderMarkers() {
        assertEquals(
                0x49EC00,
                GlyphSweep.rgbAt(ColorRamp.of(List.of(0x25FF00, 0x72D400)), 0f, 1f / 17f, Float.NaN, 8f));
        assertEquals(
                0x9AEC13,
                GlyphSweep.rgbAt(ColorRamp.of(List.of(0x40FF40, 0xC0E100)), 0f, 1f / 17f, Float.NaN, 12f));
    }

    @Test
    void spansAnUnbrokenRunOverItsWholeWidthAndStopsWhereItEnds() {
        Recorder before = new Recorder(null);
        Recorder first = new Recorder(null);
        Recorder last = new Recorder(null);
        Recorder after = new Recorder(null);
        List<Object> glyphs = new ArrayList<>(List.of(before, first, "an emote", last, after));

        GlyphSweep.span(glyphs, 1, 4, null, RAMP, 12f, 62f, 0.5f);

        assertNull(before.painted);
        assertEquals(new Painted(RAMP, 12f, 1f / 50f, 0.5f), first.painted);
        assertEquals(first.painted, last.painted);
        assertNull(after.painted);
    }

    @Test
    void paintsOnlyThePillsFillWhenItsLabelSitsBetweenTheBlocks() {
        RankGradientAnimation.Sweep fill = RankGradientAnimation.newSweep();
        Recorder left = new Recorder(fillColor(fill, 0d));
        Recorder letter = new Recorder(TextColor.fromRgb(0x1F2126));
        Recorder right = new Recorder(fillColor(fill, 1d));
        Recorder otherPill = new Recorder(fillColor(RankGradientAnimation.newSweep(), 0d));

        GlyphSweep.span(List.of(left, letter, right, otherPill), 0, 4, fill, RAMP, 0f, 20f, Float.NaN);

        assertEquals(new Painted(RAMP, 0f, 1f / 20f, Float.NaN), left.painted);
        assertEquals(left.painted, right.painted);
        assertNull(letter.painted, "the label keeps its one dark colour");
        assertNull(otherPill.painted);
    }

    @Test
    void anEmptyRunHasNoWidthToDivideBy() {
        Recorder only = new Recorder(null);

        GlyphSweep.span(List.of(only), 0, 1, null, RAMP, 12f, 12f, Float.NaN);

        assertEquals(0f, only.painted.scale());
        assertTrue(Float.isNaN(only.painted.phase()));
    }

    private static TextColor fillColor(RankGradientAnimation.Sweep sweep, double position) {
        return RankGradientAnimation.sweepColor(
                RAMP, RAMP, position, RankGradientAnimation.Target.RANK_BADGE, sweep, null);
    }

    private static int paintAt(float x, int color) {
        GlyphSweep.at(x);
        return GlyphSweep.paint(color);
    }
}
