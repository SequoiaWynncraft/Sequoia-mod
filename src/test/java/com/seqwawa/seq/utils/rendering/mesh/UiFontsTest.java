package com.seqwawa.seq.utils.rendering.mesh;

import static com.seqwawa.seq.utils.rendering.UiRenderer.*;
import static org.junit.jupiter.api.Assertions.*;

import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import java.io.IOException;
import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

class UiFontsTest {
    @Test
    void measuresTheSameBaselineAndSpacingBeforeAndAfterRescaling() throws IOException {
        try (var fonts = new UiFonts()) {
            register(fonts, FONT);
            var one = fonts.measure("A", FONT, 12);
            assertEquals(-10, one.minY(), .001);
            assertEquals(2, one.maxY(), .001);
            assertEquals(6, fonts.measure("AA", FONT, 12).width() - one.width(), .001);
            assertEquals(6 + 2f / 3, fonts.measure("AA", BOLD, 12).width() - one.width(), .001);
            fonts.beginFrame(new UiRenderMetrics(1600, 900, 2, 1.5f));
            var scaled = fonts.measure("A", FONT, 12);
            assertEquals(one.height(), scaled.height(), .001);
            assertEquals(6.75, fonts.measure("AA", BOLD, 12).width() - scaled.width(), .001);
        }
    }

    @Test
    void missingCharactersUseTheFallbackWithoutChangingLineHeight() throws IOException {
        try (var fonts = new UiFonts()) {
            register(fonts, FONT);
            var missing = fonts.measure("…", FONT, 12);
            register(fonts, FALLBACK);
            var resolved = fonts.measure("…", FONT, 12);
            assertTrue(resolved.width() > missing.width());
            assertEquals(fonts.measure("…", FALLBACK, 12).width(), resolved.width());
            assertEquals(missing.height(), resolved.height());
        }
    }

    private static void register(UiFonts fonts, String face) throws IOException {
        try (var file = UiFontsTest.class.getResourceAsStream("/assets/seq/fonts/" + face + ".ttf")) {
            assertTrue(fonts.register(face, ByteBuffer.wrap(file.readAllBytes())));
        }
    }
}
