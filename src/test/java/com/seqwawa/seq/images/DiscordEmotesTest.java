package com.seqwawa.seq.images;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.font.GlyphInfo;
import com.seqwawa.seq.model.DiscordEmoji;
import com.seqwawa.seq.model.DiscordSticker;
import com.seqwawa.seq.utils.ComponentTextEditor;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class DiscordEmotesTest {
    private static final DiscordEmoji HAPPY = new DiscordEmoji("steamhappy", 1221539839619633363L, false);
    private static final DiscordEmoji PLEADING = new DiscordEmoji("cat_pleading", 1221552852917424199L, false);
    private static final Style CYAN = Style.EMPTY.withColor(TextColor.fromRgb(0x55FFFF));
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);

    private static BakedGlyph glyph(float advance) {
        return new BakedGlyph() {
            private final GlyphInfo info = GlyphInfo.simple(advance);

            @Override
            public GlyphInfo info() {
                return info;
            }

            @Override
            public TextRenderable.Styled createGlyph(
                    float x, float y, int color, int shadow, Style style, float bold, float shadowOffset) {
                return null;
            }
        };
    }

    private static final BakedGlyph COLON = glyph(2);
    private static final BakedGlyph LETTER = glyph(6);
    private static final GlyphSource TEXT = new GlyphSource() {
        @Override
        public BakedGlyph getGlyph(int codepoint) {
            return codepoint == ':' ? COLON : LETTER;
        }

        @Override
        public BakedGlyph getRandomGlyph(RandomSource random, int width) {
            return LETTER;
        }
    };

    private final LinkedBlockingQueue<Runnable> gameThread = new LinkedBlockingQueue<>();
    private final ThreadPoolExecutor workers =
            new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16));
    private final AtomicInteger loads = new AtomicInteger();
    private final AtomicLong clock = new AtomicLong(1_000 * SECOND);
    private long textureBytes = 1_000;

    @AfterEach
    void reset() {
        DiscordEmotes.install(null);
        DiscordEmotes.setting().setValue(true);
        workers.shutdownNow();
    }

    private void install() {
        DiscordEmotes.install(new EmoteCache(workers, gameThread::add, (emoji, cancellation, lease) -> {
            loads.incrementAndGet();
            return EmoteCacheTest.still();
        }, (key, image) -> new EmoteCacheTest.FakeTexture(textureBytes), clock::get, () -> 2,
                DiscordEmotes::widthChanged));
    }

    private void runGameThread() throws InterruptedException {
        Runnable task = gameThread.poll(30, TimeUnit.SECONDS);
        assertNotNull(task, "no load finished");
        task.run();
    }

    private static EmoteGlyphs font(DiscordEmoji emoji, boolean head) {
        return assertInstanceOf(EmoteGlyphs.class, DiscordEmotes.glyphs(DiscordEmotes.fontId(emoji, head), TEXT));
    }

    private static float advance(GlyphSource source, int codepoint) {
        return source.getGlyph(codepoint).info().getAdvance(false);
    }

    @Test
    void stickersKeepReadableTextAndRequireBothImageSettings() {
        install();
        var sticker = new DiscordSticker("7", "Good Luck", 2);
        var label = DiscordEmotes.sticker(sticker, false);
        assertEquals("[Sticker: Good Luck]", label.getString());
        assertEquals("seqimg:" + sticker.picture(), label.getStyle().getInsertion());
        assertTrue(DiscordEmotes.keysIn(label).contains(EmoteCache.Key.of(sticker)));
        assertTrue(DiscordEmotes.keysIn(DiscordEmotes.sticker(sticker, true)).isEmpty());
        assertNull(DiscordEmotes.sticker(new DiscordSticker("8", "Wave", 3), false).getStyle().getClickEvent());
        for (var setting : List.of(DiscordEmotes.setting(), ImagePreviewSettings.mediaSetting(), ImagePreviewSettings.setting())) {
            try {
                setting.setValue(false);
                var plain = DiscordEmotes.sticker(sticker, false);
                assertEquals(label.getString(), plain.getString());
                assertNull(plain.getStyle().getClickEvent());
                assertTrue(DiscordEmotes.keysIn(plain).isEmpty());
            } finally {
                setting.reset();
            }
        }
        assertEquals(0, loads.get());
    }

    @Test
    void standardEmojiUseOneBundledImagePerGraphemeAndCopyAsTyped() throws Exception {
        String text = "hello 😄😭❤️👍🏾👩‍💻🇸🇪1️⃣ :steamhappy: `😭` © ♥︎";
        var line = DiscordEmotes.text(text, new EmoteTokens.Walk(text, List.of(HAPPY)), CYAN);
        assertEquals(text, line.getString());
        assertEquals(8, DiscordEmotes.keysIn(line).size());
        for (String token : List.of("😄", "😭", "❤️", "👍🏾", "👩‍💻", "🇸🇪", "1️⃣")) {
            var emoji = UnicodeEmojis.find(token);
            assertNotNull(emoji, token);
            assertTrue(DiscordEmotes.keysIn(line).contains(EmoteCache.Key.of(emoji)), token);
            try (var lease = new ByteBudget(1 << 20).open()) {
                var image = EmoteDecoder.decode(UnicodeEmojis.read(emoji), lease, new MediaCancellation());
                assertEquals(72, image.width());
                assertEquals(1, image.frameCount());
            }
        }
        assertEquals(List.of(new EmoteTokens.Text("`😄` © ♥︎")),
                new EmoteTokens.Walk("`😄` © ♥︎", List.of()).line("`😄` © ♥︎"));
    }

    @Test
    void aTokenReadsAsItsTextAndHoversItsName() {
        var line = DiscordEmotes.text("gg :steamhappy: :other:", new EmoteTokens.Walk("gg :steamhappy: :other:", List.of(HAPPY)), CYAN);
        assertEquals("gg :steamhappy: :other:", line.getString());
        var fragments = ComponentTextEditor.flatten(line);
        assertEquals(List.of("gg ", ":", "steamhappy:", " :other:"),
                fragments.stream().map(ComponentTextEditor.Fragment::text).toList());
        for (var fragment : fragments.subList(1, 3)) {
            var style = fragment.style();
            assertTrue(style.getFont() instanceof FontDescription.Resource font && DiscordEmotes.claims(font.id()));
            assertEquals(0x55FFFF, style.getColor().getValue(), "the line's own colour, for when it is text");
            var hover = assertInstanceOf(HoverEvent.ShowText.class, style.getHoverEvent());
            assertEquals(":steamhappy:", hover.value().getString());
        }
        assertEquals(FontDescription.DEFAULT, fragments.getLast().style().getFont());
    }

    @Test
    void aLineWithoutEmotesIsOneTextComponent() {
        var line = DiscordEmotes.text("hello :steamhappy:", EmoteTokens.Walk.none(), CYAN);
        assertEquals("hello :steamhappy:", line.getString());
        assertEquals(1, ComponentTextEditor.flatten(line).size());
    }

    @Test
    void emotesOffBuildNoEmotesRunNoEmoteCodeAndMakeNoRequests() throws Exception {
        install();
        DiscordEmotes.text("before :steamhappy:", new EmoteTokens.Walk("before :steamhappy:", List.of(HAPPY)), CYAN);
        runGameThread();
        DiscordEmotes.setting().setValue(false);
        DiscordEmotes.clear();
        int loadsBefore = loads.get();
        assertEquals(1, loadsBefore);

        var line = DiscordEmotes.text("gg :steamhappy:", new EmoteTokens.Walk("gg :steamhappy:", List.of(HAPPY)), CYAN);
        assertEquals("gg :steamhappy:", line.getString());
        assertEquals(1, ComponentTextEditor.flatten(line).size(), "no emote parts");
        assertSame(TEXT, DiscordEmotes.glyphs(DiscordEmotes.fontId(HAPPY, true), TEXT),
                "the earlier line's tokens get Minecraft's own font, not emote glyphs");
        assertSame(TEXT, DiscordEmotes.glyphs(DiscordEmotes.fontId(HAPPY, false), TEXT));
        workers.shutdown();
        assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS));
        assertEquals(loadsBefore, loads.get(), "nothing new requested");
    }

    @Test
    void aFailureInsideTextLayoutTurnsEmotesIntoTextInsteadOfThrowing() throws Exception {
        install();
        DiscordEmotes.text(":steamhappy:", new EmoteTokens.Walk(":steamhappy:", List.of(HAPPY)), CYAN);
        runGameThread();
        var throwing = new GlyphSource() {
            @Override
            public BakedGlyph getGlyph(int codepoint) {
                if (codepoint == ':') return COLON;
                throw new IllegalStateException("not this glyph");
            }

            @Override
            public BakedGlyph getRandomGlyph(RandomSource random, int width) {
                return LETTER;
            }
        };
        var head = assertInstanceOf(EmoteGlyphs.class,
                DiscordEmotes.glyphs(DiscordEmotes.fontId(HAPPY, true), throwing));
        assertSame(COLON, head.getGlyph(':'), "the token's own text");
        assertSame(TEXT, DiscordEmotes.glyphs(DiscordEmotes.fontId(HAPPY, true), TEXT), "emotes are text from now on");
        assertEquals(1, ComponentTextEditor.flatten(
                DiscordEmotes.text(":steamhappy:", new EmoteTokens.Walk(":steamhappy:", List.of(HAPPY)), CYAN)).size());
    }

    @Test
    void withoutTheGameLoadedTokensStayText() {
        DiscordEmotes.text("gg :steamhappy:", new EmoteTokens.Walk("gg :steamhappy:", List.of(HAPPY)), CYAN);
        assertSame(COLON, font(HAPPY, true).getGlyph(':'));
    }

    @Test
    void aTokenIsTextUntilItsImageArrivesThenTheImageAndNothing() throws Exception {
        install();
        DiscordEmotes.text("gg :steamhappy:", new EmoteTokens.Walk("gg :steamhappy:", List.of(HAPPY)), CYAN);
        var head = font(HAPPY, true);
        var tail = font(HAPPY, false);
        assertEquals(2, advance(head, ':'), "text while it loads");
        assertEquals(6, advance(tail, 's'));

        runGameThread();
        assertEquals(1, loads.get(), "building the line started the download");
        assertEquals(9, advance(head, ':'), "an 8 wide image and a pixel after it");
        assertEquals(0, advance(tail, 's'));
        assertEquals(0, advance(tail, ':'));
        var quad = assertInstanceOf(EmoteGlyphs.Quad.class,
                head.getGlyph(':').createGlyph(10, 20, 0x80123456, 0, CYAN, 0, 1));
        assertEquals(10, quad.left());
        assertEquals(19, quad.top());
        assertEquals(18, quad.right());
        assertEquals(27, quad.bottom());
        assertEquals(0x80FFFFFF, quad.color(), "its own colours, at the line's opacity");
        assertSame(CYAN, quad.style(), "hovering it shows the token's hover");
        assertNull(tail.getGlyph('s').createGlyph(10, 20, 0xFFFFFFFF, 0, CYAN, 0, 1));
    }

    @Test
    void anEvictedEmoteKeepsItsRoomWhileItLoadsAgain() throws Exception {
        textureBytes = EmoteCache.MAX_BYTES - EmoteCacheTest.stillBytes();
        install();
        DiscordEmotes.text(":steamhappy:", new EmoteTokens.Walk(":steamhappy:", List.of(HAPPY)), CYAN);
        runGameThread();
        clock.addAndGet(10 * SECOND);
        DiscordEmotes.text(":cat_pleading:", new EmoteTokens.Walk(":cat_pleading:", List.of(PLEADING)), CYAN);
        runGameThread();
        var head = font(HAPPY, true);
        assertEquals(9, advance(head, ':'), "the line keeps its layout");
        assertNull(head.getGlyph(':').createGlyph(0, 0, 0xFFFFFFFF, 0, CYAN, 0, 1), "nothing drawn meanwhile");
        runGameThread();
        assertEquals(3, loads.get(), "showing it asked for it again");
        assertNotNull(head.getGlyph(':').createGlyph(0, 0, 0xFFFFFFFF, 0, CYAN, 0, 1));
    }

    @Test
    void aFontOfTheSameShapeThatThisDidNotBuildDrawsAsText() throws Exception {
        install();
        Identifier forged = Identifier.fromNamespaceAndPath("seq", "discord_emote/42/s/6869/head");
        assertTrue(DiscordEmotes.claims(forged));
        assertSame(TEXT, DiscordEmotes.glyphs(forged, TEXT));
        assertEquals(0, loads.get());
        assertEquals(false, DiscordEmotes.claims(Identifier.fromNamespaceAndPath("seq", "pills")));
        assertEquals(false, DiscordEmotes.claims(Identifier.withDefaultNamespace("discord_emote/42")));
    }

    @Test
    void anEmoteDoesNotKeepReplacedDefaultGlyphsAlive() throws Exception {
        install();
        DiscordEmotes.text(":steamhappy:", new EmoteTokens.Walk(":steamhappy:", List.of(HAPPY)), CYAN);
        runGameThread();
        var reloaded = new GlyphSource() {
            @Override
            public BakedGlyph getGlyph(int codepoint) {
                return LETTER;
            }

            @Override
            public BakedGlyph getRandomGlyph(RandomSource random, int width) {
                return LETTER;
            }
        };
        var head = assertInstanceOf(EmoteGlyphs.class, DiscordEmotes.glyphs(DiscordEmotes.fontId(HAPPY, true), reloaded));
        assertEquals(9, advance(head, ':'), "measured its text in these glyphs, then drew the image");
        WeakReference<GlyphSource> retired = new WeakReference<>(reloaded);
        reloaded = null;
        for (int i = 0; i < 100 && retired.get() != null; i++) {
            System.gc();
            Thread.sleep(10);
        }
        assertNull(retired.get(), "the emote's font still held the replaced glyphs");
        assertEquals(9, advance(DiscordEmotes.glyphs(DiscordEmotes.fontId(HAPPY, true), TEXT), ':'),
                "and it draws with the new ones");
    }

    @Test
    void emotesAreAGlyphTallAtTheirOwnAspectAndNeverWiderThanTheirText() {
        assertEquals(new EmoteGlyphs.Size(8, 8, 9), size(48, 48, 64));
        assertEquals(new EmoteGlyphs.Size(9, 8, 10), size(48, 44, 64), "a little wide");
        assertEquals(new EmoteGlyphs.Size(1, 8, 2), size(8, 48, 64), "very narrow");
        assertEquals(new EmoteGlyphs.Size(24, 6, 25), size(96, 24, 64), "wide ones stop at three heights");
        assertEquals(new EmoteGlyphs.Size(7, 7, 8), size(48, 48, 8), ":ii: is narrower than the image");
        assertEquals(new EmoteGlyphs.Size(15, 4, 16), size(96, 24, 16), "and a wide one with a short name");
    }

    private static EmoteGlyphs.Size size(int width, int height, float textWidth) {
        return EmoteGlyphs.size(width, height, textWidth);
    }
}
