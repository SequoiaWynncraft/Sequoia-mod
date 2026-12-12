package com.seqwawa.seq.images;

import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.model.ChatEmoji;
import com.seqwawa.seq.model.DiscordEmoji;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * Discord custom emotes drawn inline in bridged chat.
 *
 * <p>A matched {@code :name:} token keeps its text and gets fonts of its own, which {@link EmoteGlyphs} draws as
 * the emote once its image is ready and as the text until then, or for good if it can't load. Only tokens this
 * class built get those fonts: a font id of the same shape from anywhere else, such as a server's chat
 * component, draws as plain text and makes no request.
 */
public final class DiscordEmotes {
    private static final Setting.BooleanSetting ENABLED = new Setting.BooleanSetting("show_discord_emotes", "chat", true);
    private static final String NAMESPACE = "seq";
    private static final String FONT_PREFIX = "discord_emote/";
    /**
     * Longest side asked of Discord: the widest emote, {@link EmoteGlyphs#MAX_WIDTH} GUI pixels, is 144 screen
     * pixels at GUI scale 6, and 160 is the smallest size above that Discord's CDN serves. It never enlarges
     * an emote past its upload, usually 128 pixels square.
     */
    static final int REQUEST_SIZE = 160;
    /** Token fonts remembered; past this the oldest draw as text again. */
    private static final int MAX_FONTS = 4096;
    private static final Map<Identifier, EmoteGlyphs> FONTS = new LinkedHashMap<>();
    /** Two at a time, like previews, with room for a busy chat's worth of new emotes. */
    private static final ThreadPoolExecutor DOWNLOADS =
            new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64), r -> {
                var thread = new Thread(r, "Sequoia emote download");
                thread.setDaemon(true);
                return thread;
            });
    private static EmoteCache cache;
    private static boolean wasEnabled = true;
    /**
     * Lay every message holding emotes out again at the end of this tick, in place: emotes were cleared,
     * turned off, or turned into text after a failure, all at once.
     */
    private static boolean relayout;
    /** Emotes whose width changed, handed to the chats once a burst of arrivals is over. */
    private static final EmoteRelayout RELAYOUT = new EmoteRelayout();
    /** Every chat's emote lines, Wynntils' tabs included; a chat that is gone drops out. */
    private static final Set<EmoteLineView> VIEWS = Collections.newSetFromMap(new WeakHashMap<>());
    /** Client ticks since the game started, for {@link #RELAYOUT}. */
    private static long ticks;
    /** Set when emote code failed where it must not: the rest of the game shows tokens as text. */
    private static volatile boolean broken;

    static {
        ENABLED.setPresentation(
                "Show Discord emotes",
                "Standard emoji are bundled. Custom emotes load from Discord's CDN, which can see your IP address.",
                "Discord chat");
    }

    private DiscordEmotes() {}

    public static Setting.BooleanSetting setting() {
        return ENABLED;
    }

    static boolean enabled() {
        return !broken && ENABLED.getValue() && ENABLED.isEnabled();
    }

    /**
     * Turns emotes into text for the rest of the game after {@code failure} in code that runs inside Minecraft's
     * text layout or rendering, so a surprise there, such as another mod replacing what this expects, costs the
     * emotes and never the chat.
     */
    static void broke(String where, Throwable failure) {
        if (broken) return;
        broken = true;
        relayout = true;
        SeqClient.LOGGER.error("[Emotes] {} failed; Discord emotes show as text until the game restarts", where, failure);
    }

    /** Loads emotes in the game, from Discord's CDN. Before this, and in tests, every emote stays text. */
    public static void initialize() {
        install(new EmoteCache(
                DOWNLOADS,
                ClientThread.executor(),
                DiscordEmotes::load,
                (key, image) -> EmoteTexture.upload(image, key),
                System::nanoTime,
                DiscordEmotes::chatDensity,
                DiscordEmotes::widthChanged));
        ClientTickEvents.END_CLIENT_TICK.register(client -> maintain());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            clear();
            DOWNLOADS.shutdownNow();
        });
    }

    /** Screen pixels per GUI pixel in chat now. "Auto" GUI scale follows the window, so this changes too. */
    private static double chatDensity() {
        var mc = Minecraft.getInstance();
        return EmoteGlyphs.density(mc.getWindow().getGuiScale(), mc.options.chatScale().get());
    }

    /** Uses {@code emotes} from now on; tests pass a cache with their own loader. */
    static void install(EmoteCache emotes) {
        if (cache != null) cache.clear();
        cache = emotes;
        broken = false;
        relayout = false;
        RELAYOUT.clear();
    }

    /** Notes that {@code key}'s drawn width changed, for the chats to lay out again once the burst is over. */
    static void widthChanged(EmoteCache.Key key) {
        RELAYOUT.changed(key, ticks);
    }

    /** Tells {@code view} of emotes whose width changed, from now on. */
    static void listen(EmoteLineView view) {
        VIEWS.add(view);
    }

    /**
     * The emotes {@code message} draws, by id: those of tokens this class built. None while emotes are off, so
     * no chat keeps track of lines then.
     */
    static Set<EmoteCache.Key> keysIn(Component message) {
        if (message == null || !enabled()) return Set.of();
        Set<EmoteCache.Key> keys = new HashSet<>();
        message.visit((style, text) -> {
            if (style.getFont() instanceof FontDescription.Resource font && claims(font.id())) {
                EmoteGlyphs glyphs;
                synchronized (FONTS) {
                    glyphs = FONTS.get(font.id());
                }
                if (glyphs != null && glyphs.head) keys.add(EmoteCache.Key.of(glyphs.emoji));
            }
            return Optional.empty();
        }, Style.EMPTY);
        return keys.isEmpty() ? Set.of() : keys;
    }

    /**
     * Ends a client tick: once a burst of arrivals is over, tells each chat which emotes changed width, so the
     * messages holding them are laid out again. Returns how many emotes it told of.
     */
    static int relayoutChats() {
        Set<EmoteCache.Key> due = RELAYOUT.due(ticks++);
        if (relayout) {
            relayout = false;
            RELAYOUT.clear();
            for (EmoteLineView view : List.copyOf(VIEWS)) view.changedAll();
            return 0;
        }
        if (due.isEmpty() || !enabled()) return 0;
        for (EmoteLineView view : List.copyOf(VIEWS)) view.changed(due);
        return due.size();
    }

    /**
     * {@code text} in {@code style}, with every {@code :name:} token {@code walk} matches drawn as its emote.
     * The result reads as {@code text} however it is shown. With emotes off it is plain text: no emote parts.
     */
    public static MutableComponent text(String text, EmoteTokens.Walk walk, Style style) {
        if (!enabled()) return Component.literal(text == null ? "" : text).withStyle(style);
        List<EmoteTokens.Part> parts = walk.line(text);
        if (parts.size() == 1 && parts.getFirst() instanceof EmoteTokens.Text only)
            return Component.literal(only.text()).withStyle(style);
        MutableComponent line = Component.empty();
        for (var part : parts) {
            switch (part) {
                case EmoteTokens.Text plain -> line.append(Component.literal(plain.text()).withStyle(style));
                case EmoteTokens.Emote emote -> line.append(emote(emote.emoji(), style));
            }
        }
        return line;
    }

    /** Draw one sprite on the first code point and retain the whole token for copy and narration. */
    private static MutableComponent emote(ChatEmoji emoji, Style style) {
        Style token = emoji instanceof DiscordEmoji
                ? style.withHoverEvent(new HoverEvent.ShowText(Component.literal(emoji.token()))) : style;
        String text = emoji.token();
        int head = text.offsetByCodePoints(0, 1);
        MutableComponent component = Component.empty()
                .append(Component.literal(text.substring(0, head)).withStyle(token.withFont(register(emoji, true))));
        if (head < text.length()) {
            component.append(Component.literal(text.substring(head)).withStyle(token.withFont(register(emoji, false))));
        }
        if (cache != null) cache.request(cache.entry(emoji));
        return component;
    }

    private static FontDescription register(ChatEmoji emoji, boolean head) {
        Identifier id = fontId(emoji, head);
        synchronized (FONTS) {
            if (!FONTS.containsKey(id)) {
                FONTS.put(id, new EmoteGlyphs(emoji, head));
                var eldest = FONTS.keySet().iterator();
                while (FONTS.size() > MAX_FONTS) {
                    eldest.next();
                    eldest.remove();
                }
            }
        }
        return new FontDescription.Resource(id);
    }

    /** The font id of an emote's head or tail; its name is hex, since ids are lower case. */
    static Identifier fontId(ChatEmoji emoji, boolean head) {
        String key = emoji.assetId();
        if (emoji instanceof DiscordEmoji custom) {
            key += (custom.animated() ? "/a/" : "/s/")
                    + HexFormat.of().formatHex(custom.name().getBytes(StandardCharsets.US_ASCII));
        }
        return Identifier.fromNamespaceAndPath(NAMESPACE, FONT_PREFIX + key + (head ? "/head" : "/tail"));
    }

    /** Whether {@code font} has the shape of an emote token's font; only those this class built draw emotes. */
    public static boolean claims(Identifier font) {
        return font.getNamespace().equals(NAMESPACE) && font.getPath().startsWith(FONT_PREFIX);
    }

    /**
     * The glyphs of a claimed font: an emote token's, or {@code text} for one this class didn't build.
     *
     * @param text Minecraft's default font, which tokens draw in while they are text
     */
    public static GlyphSource glyphs(Identifier font, GlyphSource text) {
        // Off, every token is plain text and none of the emote code runs.
        if (!enabled()) return text;
        EmoteGlyphs glyphs;
        synchronized (FONTS) {
            glyphs = FONTS.get(font);
        }
        if (glyphs == null || text == null) return text;
        glyphs.fallback(text);
        return glyphs;
    }

    /**
     * The entry a token shows now, asking for its download when it has none, or null while emotes are off,
     * not loaded in this game, or off the game thread (where the cache can't be read).
     */
    static EmoteCache.Entry shown(EmoteGlyphs glyphs) {
        if (cache == null || !enabled() || !ClientThread.isCurrent()) return null;
        var entry = glyphs.entry(cache);
        if (entry.texture() == null) cache.request(entry);
        return entry;
    }

    /** Whether any emote is still downloading or decoding, for the development preview tour. */
    public static boolean loading() {
        return cache != null && cache.loading();
    }

    /** Whether every emote has loaded or failed and chat is laid out around them, for the preview tour. */
    public static boolean settled() {
        return !loading() && !RELAYOUT.waiting() && !relayout;
    }

    static void drawn(EmoteCache.Entry entry, ChatEmoji emoji, EmoteGlyphs.Size size) {
        if (cache != null) cache.drawn(entry, emoji, size);
    }

    static URI uri(DiscordEmoji emoji) {
        return URI.create("https://cdn.discordapp.com/emojis/" + emoji.id() + (emoji.animated() ? ".gif" : ".png")
                + "?size=" + REQUEST_SIZE);
    }

    /** Downloads the emote and decodes it in this process; see {@link EmoteDecoder} for why no helper runs. */
    private static MediaFrames load(ChatEmoji emoji, MediaCancellation cancellation, ByteBudget.Lease lease)
            throws Exception {
        // Turning emotes off cancels queued loads on the next tick; one already running stops here, before it
        // asks Discord for anything.
        if (!enabled()) cancellation.cancel();
        cancellation.check();
        byte[] media = switch (emoji) {
            case ChatEmoji.Unicode glyph -> UnicodeEmojis.read(glyph);
            case DiscordEmoji custom -> MediaDownload.fetch(uri(custom), cancellation, lease);
        };
        cancellation.check();
        return EmoteDecoder.decode(media, lease, cancellation);
    }

    /** Client tick: frees what turning emotes off leaves, trims textures and lays chat out again when needed. */
    private static void maintain() {
        boolean on = enabled();
        if (on != wasEnabled) {
            wasEnabled = on;
            if (!on) clear();
        }
        if (cache != null) cache.maintain();
        relayoutChats();
    }

    /**
     * Cancels downloads, frees every emote texture and forgets failures, as {@code /seqimages clear} and turning
     * emotes off do. Its emotes are text until they load again, so at the end of the tick every message holding
     * them is laid out again in place, keeping the reader's place.
     */
    public static void clear() {
        if (cache == null) return;
        boolean hadEmotes = cache.size() > 0;
        cache.clear();
        RELAYOUT.clear();
        if (hadEmotes) relayout = true;
        SeqClient.LOGGER.debug("[Emotes] Cleared");
    }
}
