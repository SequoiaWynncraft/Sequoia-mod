package com.seqwawa.seq.images;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.images.PreviewCard.Box;
import com.seqwawa.seq.images.PreviewCard.Content;
import com.seqwawa.seq.images.PreviewCard.Space;
import com.seqwawa.seq.images.PreviewCard.Zoom;
import java.net.URI;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class PreviewCardTest {
    private static final Space FULL_HD = new Space(1920, 1080, 3);

    @AfterEach
    void reset() {
        ImagePreviewSettings.setting().reset();
    }

    @Test
    void aLinkFromBeforePreviewsWereTurnedOffDrawsNothing() {
        Style[] link = new Style[1];
        ImagePreviews.decorate(Component.literal("https://i.imgur.com/cat.png")).visit((style, text) -> {
            link[0] = style;
            return Optional.empty();
        }, Style.EMPTY);
        assertEquals(URI.create("https://i.imgur.com/cat.png").toString(),
                link[0].getInsertion().substring("seqimg:".length()));
        ImagePreviewSettings.setting().setValue(false);
        assertTrue(ImagePreviews.hover(null, link[0], 10, 10));
        assertFalse(ImagePreviews.click(link[0], false, null), "the link opens like any other");
    }

    @Test
    void theCardStaysOnScreenAndOffThePointer() {
        for (var content : new Content[] {
            new Content(1920, 1080, 3, null), new Content(480, 480, 3, null), new Content(300, 2048, 3, null),
            Content.loading(3)
        })
            for (int x = 30; x < 1920; x += 90)
                for (int y = 30; y < 1080; y += 70) {
                    Box box = FULL_HD.beside(content, x, y);
                    assertTrue(box.x() >= 24 && box.y() >= 24, box.toString());
                    assertTrue(box.x() + box.width() <= 1896.001 && box.y() + box.height() <= 1056.001, box.toString());
                    assertFalse(x >= box.x() && x <= box.x() + box.width() && y >= box.y() && y <= box.y() + box.height(),
                            x + "," + y + " is under " + box);
                }
    }

    @Test
    void aScreenshotOpensOverHalfTheScreenWideFromTheChatBox() {
        Box box = FULL_HD.beside(new Content(1920, 1080, 3, null), 60, 960);
        assertEquals(1056, box.width(), 1);
        assertTrue(FULL_HD.centred(new Content(1920, 1080, 3, null)).width() > 1750);
    }

    @Test
    void theWheelKeepsThePointUnderThePointerAndNeverLosesThePicture() {
        var content = new Content(1920, 1080, 3, null);
        var whole = FULL_HD.zoomed(content, Zoom.NONE);
        var near = FULL_HD.zoom(content, Zoom.NONE, 3, 1000, 500);
        var box = FULL_HD.zoomed(content, near);
        assertEquals((1000 - whole.x()) / whole.width(), (1000 - box.x()) / box.width(), 0.001);
        assertEquals((500 - whole.y()) / whole.height(), (500 - box.y()) / box.height(), 0.001);
        var corner = FULL_HD.zoomed(content, FULL_HD.settled(content, new Zoom(3, 99_999, -99_999)));
        assertEquals(24, corner.x(), 0.001);
        assertEquals(1056, corner.y() + corner.height(), 0.001);
        assertEquals(whole, FULL_HD.zoomed(content, FULL_HD.zoom(content, near, 0.01, 40, 40)));
    }

    @Test
    void theGlowFollowsTheVividPartOfThePicture() {
        byte[] picture = new byte[4 * 100];
        for (int i = 0; i < 100; i++) {
            picture[4 * i] = (byte) 255;
            picture[4 * i + 1] = (byte) (i < 40 ? 200 : 40);
            picture[4 * i + 2] = 40;
            picture[4 * i + 3] = 40;
        }
        int glow = MediaFrames.Writer.glow(picture, 100);
        assertTrue((glow >> 16 & 255) > 3 * (glow & 255), Integer.toHexString(glow));
        assertEquals(0, MediaFrames.Writer.glow(new byte[4], 1), "nothing visible, no glow");
    }

    @Test
    void smallPicturesGrowToOnePixelPerGuiPixelAndNoFurther() {
        assertEquals(64 * 3 + 24, FULL_HD.centred(new Content(64, 64, 3, null)).width(), 0.001);
    }
}
