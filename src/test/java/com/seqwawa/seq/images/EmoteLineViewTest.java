package com.seqwawa.seq.images;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.mojang.blaze3d.font.GlyphInfo;
import com.seqwawa.seq.model.DiscordEmoji;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Messages holding emotes are laid out again in place, once, after their emotes' images arrive. */
class EmoteLineViewTest {
    private static final DiscordEmoji HAPPY = new DiscordEmoji("steamhappy", 1221539839619633363L, false);
    private static final DiscordEmoji PLEADING = new DiscordEmoji("cat_pleading", 1221552852917424199L, false);
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private static final BakedGlyph LETTER = new BakedGlyph() {
        @Override
        public GlyphInfo info() {
            return GlyphInfo.simple(6);
        }

        @Override
        public TextRenderable.Styled createGlyph(
                float x, float y, int color, int shadow, Style style, float bold, float shadowOffset) {
            return null;
        }
    };
    private static final GlyphSource TEXT = new GlyphSource() {
        @Override
        public BakedGlyph getGlyph(int codepoint) {
            return LETTER;
        }

        @Override
        public BakedGlyph getRandomGlyph(RandomSource random, int width) {
            return LETTER;
        }
    };

    private final LinkedBlockingQueue<Runnable> gameThread = new LinkedBlockingQueue<>();
    private final ThreadPoolExecutor workers =
            new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16));
    private final AtomicLong clock = new AtomicLong(1_000 * SECOND);
    private final AtomicInteger refreshes = new AtomicInteger();
    private long textureBytes = 1_000;
    /** The chat's retained lines, newest first, and its scroll position, as ChatComponent keeps them. */
    private final List<GuiMessage.Line> displayed = new ArrayList<>();
    private int scroll;
    private final EmoteLineView view = new EmoteLineView(this::refresh);

    @AfterEach
    void reset() {
        DiscordEmotes.install(null);
        DiscordEmotes.setting().setValue(true);
        workers.shutdownNow();
    }

    /** Emotes load from {@code loader}; their arrivals reach the chats through the real debounce. */
    private void install(EmoteCache.Loader loader) {
        DiscordEmotes.install(new EmoteCache(workers, gameThread::add, loader,
                (key, image) -> new EmoteCacheTest.FakeTexture(textureBytes), clock::get, () -> 2,
                DiscordEmotes::widthChanged));
    }

    private void install() {
        install((emoji, cancellation, lease) -> EmoteCacheTest.still());
    }

    private void refresh() {
        refreshes.incrementAndGet();
        // One line per page, so the reader's place is never clamped and every move shows.
        scroll = view.refresh(displayed, scroll, 1, 100, (message, line) -> {});
    }

    private void runGameThread() throws InterruptedException {
        Runnable task = gameThread.poll(30, TimeUnit.SECONDS);
        assertNotNull(task, "no load finished");
        task.run();
    }

    /** Two client ticks end: the one the arrivals came in, then the next, when the burst is over. */
    private void twoTicks() {
        DiscordEmotes.relayoutChats();
        DiscordEmotes.relayoutChats();
    }

    private static FormattedCharSequence text(String text) {
        return FormattedCharSequence.forward(text, Style.EMPTY);
    }

    /** Whether {@code emoji} draws as its image now, as its token's font says. */
    private static boolean image(DiscordEmoji emoji) {
        return DiscordEmotes.glyphs(DiscordEmotes.fontId(emoji, true), TEXT) instanceof EmoteGlyphs glyphs
                && DiscordEmotes.shown(glyphs) != null
                && DiscordEmotes.shown(glyphs).layout() != null;
    }

    /** A chat message holding one emote twice: two rows while the emote is text, one once its image shows. */
    private final class Shown {
        final DiscordEmoji emoji;
        final GuiMessage message;
        int layouts;

        Shown(DiscordEmoji emoji, int time) {
            this.emoji = emoji;
            String line = "gg " + emoji.token() + " " + emoji.token();
            message = new GuiMessage(time,
                    DiscordEmotes.text(line, new EmoteTokens.Walk(line, List.of(emoji, emoji)), Style.EMPTY),
                    null, GuiMessageTag.system());
        }

        List<FormattedCharSequence> layout() {
            layouts++;
            return image(emoji)
                    ? List.of(text(emoji.name() + " one row"))
                    : List.of(text(emoji.name() + " top"), text(emoji.name() + " bottom"));
        }

        /** Adds it as ChatComponent does: its lines at the bottom, newest first. */
        void add() {
            List<FormattedCharSequence> lines = view.track(message, layout(), this::layout);
            for (int i = 0; i < lines.size(); i++)
                displayed.addFirst(new GuiMessage.Line(message.addedTime(), lines.get(i), message.tag(), i == 0));
        }
    }

    private void addPlain(String line) {
        displayed.addFirst(new GuiMessage.Line(0, text(line), null, true));
    }

    @Test
    void aMessageIsLaidOutAgainOnceTheTickAfterItsImageArrives() throws Exception {
        install();
        var happy = new Shown(HAPPY, 1);
        happy.add();
        assertEquals(2, displayed.size());

        runGameThread(); // the image arrives during a tick
        assertEquals(0, DiscordEmotes.relayoutChats(), "not in the tick it arrived, when more may follow");
        assertEquals(0, refreshes.get());
        assertEquals(1, DiscordEmotes.relayoutChats());
        assertEquals(1, refreshes.get());
        assertEquals(1, displayed.size(), "both emotes now fit one row");
        assertEquals(0, DiscordEmotes.relayoutChats());
        assertEquals(1, refreshes.get(), "once");
        assertEquals(2, happy.layouts, "laid out when added, then once again");
    }

    @Test
    void onlyMessagesHoldingTheEmoteAreLaidOutAgainAndTheReaderKeepsTheirPlace() throws Exception {
        install((emoji, cancellation, lease) -> {
            if (emoji.equals(PLEADING)) throw new IOException("Image link unavailable");
            return EmoteCacheTest.still();
        });
        var happy = new Shown(HAPPY, 1);
        var pleading = new Shown(PLEADING, 2);
        happy.add();
        pleading.add();
        for (int i = 0; i < 5; i++) addPlain("newer " + i);
        // Scrolled up: the view's bottom line is PLEADING's top row; HAPPY sits above it.
        scroll = 6;
        GuiMessage.Line bottomOfView = displayed.get(scroll);
        GuiMessage.Line newest = displayed.getFirst();

        runGameThread();
        runGameThread(); // HAPPY's image arrives; PLEADING stays text
        twoTicks();
        assertEquals(1, refreshes.get());
        assertEquals(1, pleading.layouts, "PLEADING never changed width");
        assertEquals(2, happy.layouts);
        assertEquals(8, displayed.size(), "HAPPY went from two rows to one");
        assertSame(newest, displayed.getFirst(), "other lines keep their identity");
        assertEquals(6, scroll);
        assertSame(bottomOfView, displayed.get(scroll), "the view still ends on the same line");
    }

    @Test
    void scrolledUpPastTheMessageTheViewStaysOnItsLine() throws Exception {
        install();
        addPlain("older");
        var happy = new Shown(HAPPY, 1);
        happy.add();
        for (int i = 0; i < 3; i++) addPlain("newer " + i);
        scroll = 5; // the view's bottom line is "older", above HAPPY's two rows
        GuiMessage.Line older = displayed.get(scroll);

        runGameThread();
        twoTicks();
        assertEquals(5, displayed.size());
        assertEquals(4, scroll, "HAPPY lost a row below the view");
        assertSame(older, displayed.get(scroll), "and the view still ends on the same line");
    }

    @Test
    void anEmoteComingBackAtTheSameSizeLaysNothingOut() throws Exception {
        textureBytes = EmoteCache.MAX_BYTES - EmoteCacheTest.stillBytes();
        install();
        new Shown(HAPPY, 1).add();
        runGameThread();
        twoTicks();
        assertEquals(1, refreshes.get());

        // PLEADING's texture evicts HAPPY's, which keeps its size and loads again when a line draws it.
        clock.addAndGet(10 * SECOND);
        new Shown(PLEADING, 2);
        runGameThread();
        assertEquals(true, image(HAPPY), "evicted, but it keeps its size");
        runGameThread();
        twoTicks();
        assertEquals(1, refreshes.get(), "PLEADING is in no line here, and HAPPY came back the same size");
    }

    @Test
    void withEmotesOffNoLinesAreKeptAndNothingIsLaidOutAgain() {
        install();
        DiscordEmotes.setting().setValue(false);
        new Shown(HAPPY, 1).add();
        assertEquals(0, view.tracked());
        DiscordEmotes.widthChanged(EmoteCache.Key.of(HAPPY));
        assertEquals(0, DiscordEmotes.relayoutChats());
        assertEquals(0, DiscordEmotes.relayoutChats());
        assertEquals(0, refreshes.get());
    }

    @Test
    void messagesWithoutEmotesAreNotKept() {
        install();
        GuiMessage plain = new GuiMessage(1, Component.literal("gg :steamhappy:"), null, GuiMessageTag.system());
        List<FormattedCharSequence> lines = List.of(text("gg :steamhappy:"));
        assertSame(lines, view.track(plain, lines, () -> lines));
        assertEquals(0, view.tracked());
    }

    @Test
    void clearingTheEmotesLaysTheirMessagesOutAgainAsTextKeepingTheReadersPlace() throws Exception {
        install();
        addPlain("older");
        new Shown(HAPPY, 1).add();
        addPlain("newer");
        runGameThread();
        twoTicks();
        assertEquals(3, displayed.size());
        scroll = 2; // the view ends on "older"
        GuiMessage.Line older = displayed.get(scroll);

        DiscordEmotes.clear();
        DiscordEmotes.relayoutChats(); // the end of the tick /seqimages clear ran in
        assertEquals(2, refreshes.get());
        assertEquals(4, displayed.size(), "back to two rows of text, in place");
        assertEquals(3, scroll, "not sent to the bottom");
        assertSame(older, displayed.get(scroll), "the view still ends on the same line");
    }

    @Test
    void turningEmotesOffLaysTheirMessagesOutAgainAsTextInPlace() throws Exception {
        install();
        addPlain("older");
        new Shown(HAPPY, 1).add();
        addPlain("newer");
        runGameThread();
        twoTicks();
        assertEquals(3, displayed.size());
        scroll = 2; // the view ends on "older"
        GuiMessage.Line older = displayed.get(scroll);

        DiscordEmotes.setting().setValue(false);
        DiscordEmotes.clear(); // what the tick does when it sees emotes turned off
        DiscordEmotes.relayoutChats();
        assertEquals(4, displayed.size(), "the token is text again, two rows");
        assertSame(older, displayed.get(scroll), "and the view still ends on the same line");
        int refreshed = refreshes.get();
        DiscordEmotes.widthChanged(EmoteCache.Key.of(HAPPY));
        twoTicks();
        assertEquals(refreshed, refreshes.get(), "off, arrivals lay nothing out");
    }
}
