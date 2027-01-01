package com.seqwawa.seq.images;

import com.seqwawa.seq.client.ClientThread;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.model.ChatEmoji;
import com.seqwawa.seq.model.DiscordEmoji;
import com.seqwawa.seq.model.DiscordSticker;
import com.seqwawa.seq.utils.TextRuns;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
    private static final int MAX_FONTS = 4096;
    private static final Map<Identifier, EmoteGlyphs> FONTS = new LinkedHashMap<>();
    private static final ThreadPoolExecutor DOWNLOADS =
            new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64), r -> {
                var thread = new Thread(r, "Sequoia emote download");
                thread.setDaemon(true);
                return thread;
            });
    private static EmoteCache cache;
    private static boolean wasEnabled = true;
    private static boolean stickersWereEnabled = true;
    private static boolean relayout;
    private static final EmoteRelayout RELAYOUT = new EmoteRelayout();
    private static final Set<EmoteLineView> VIEWS = Collections.newSetFromMap(new WeakHashMap<>());
    private static long ticks;
    private static volatile boolean broken;

    static {
        ENABLED.setPresentation(
                "Show Discord emotes",
                "Standard emoji are bundled. Custom emotes and stickers load from Discord, which can see your IP address.",
                "Discord chat");
    }

    private DiscordEmotes() {}

    public static Setting.BooleanSetting setting() {
        return ENABLED;
    }

    static boolean enabled() {
        return !broken && ENABLED.getValue() && ENABLED.isEnabled();
    }

    static boolean stickersEnabled() {
        return enabled() && ImagePreviewSettings.enabled() && !ImagePreviewSettings.hidden();
    }

    public static Component sticker(DiscordSticker sticker, boolean quoted) {
        if (sticker.picture() == null || !stickersEnabled())
            return Component.literal(sticker.token()).withColor(0xABB4C8);
        Style style = ImagePreviews.stickerStyle(sticker.picture(), sticker.name());
        if (!quoted) style = style.withFont(register(sticker, true));
        return Component.literal(sticker.token()).withStyle(style);
    }

    public static Component stickerLayout(Component message, int width) {
        if (!stickersEnabled() || cache == null || width < StickerRows.SIDE + 16
                || !message.getString().contains("[Sticker: ")) return message;
        var layout = Component.empty();
        TextRuns.forEach(message, (style, text) -> {
            EmoteGlyphs glyphs = null;
            if (style.getFont() instanceof FontDescription.Resource font && claims(font.id())) {
                synchronized (FONTS) {
                    glyphs = FONTS.get(font.id());
                }
            }
            if (glyphs != null && glyphs.emoji instanceof DiscordSticker sticker && glyphs.head
                    && glyphs.entry(cache).state() != EmoteCache.State.FAILED) {
                style = style.withFont(register(sticker, false));
                text = StickerRows.lines(text);
            }
            layout.append(Component.literal(text).withStyle(style));
        });
        return layout;
    }

    static void broke(String where, Throwable failure) {
        if (broken) return;
        broken = true;
        relayout = true;
        SeqClient.LOGGER.error("[Emotes] {} failed; Discord emotes show as text until the game restarts", where, failure);
    }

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

    private static double chatDensity() {
        var mc = Minecraft.getInstance();
        return EmoteGlyphs.density(mc.getWindow().getGuiScale(), mc.options.chatScale().get());
    }

    static void install(EmoteCache emotes) {
        if (cache != null) cache.clear();
        cache = emotes;
        broken = false;
        relayout = false;
        RELAYOUT.clear();
    }

    static void widthChanged(EmoteCache.Key key) {
        RELAYOUT.changed(key, ticks);
    }

    static void listen(EmoteLineView view) {
        VIEWS.add(view);
    }

    static Set<EmoteCache.Key> keysIn(Component message) {
        if (message == null || !enabled()) return Set.of();
        Set<EmoteCache.Key> keys = new HashSet<>();
        TextRuns.forEach(message, (style, text) -> {
            if (style.getFont() instanceof FontDescription.Resource font && claims(font.id())) {
                EmoteGlyphs glyphs;
                synchronized (FONTS) {
                    glyphs = FONTS.get(font.id());
                }
                if (glyphs != null && glyphs.head) keys.add(EmoteCache.Key.of(glyphs.emoji));
            }
        });
        return keys.isEmpty() ? Set.of() : keys;
    }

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
                FONTS.put(id, emoji instanceof DiscordSticker sticker
                        ? new StickerRows(sticker, head) : new EmoteGlyphs(emoji, head));
                var eldest = FONTS.keySet().iterator();
                while (FONTS.size() > MAX_FONTS) {
                    eldest.next();
                    eldest.remove();
                }
            }
        }
        return new FontDescription.Resource(id);
    }

    static Identifier fontId(ChatEmoji emoji, boolean head) {
        String key = emoji.assetId();
        if (emoji instanceof DiscordEmoji custom) {
            key += (custom.animated() ? "/a/" : "/s/")
                    + HexFormat.of().formatHex(custom.name().getBytes(StandardCharsets.US_ASCII));
        }
        return Identifier.fromNamespaceAndPath(NAMESPACE, FONT_PREFIX + key + (head ? "/head" : "/tail"));
    }

    public static boolean claims(Identifier font) {
        return font.getNamespace().equals(NAMESPACE) && font.getPath().startsWith(FONT_PREFIX);
    }

    public static GlyphSource glyphs(Identifier font, GlyphSource text) {
        if (!enabled()) return text;
        EmoteGlyphs glyphs;
        synchronized (FONTS) {
            glyphs = FONTS.get(font);
        }
        if (glyphs == null || text == null) return text;
        glyphs.fallback(text);
        return glyphs;
    }

    static EmoteCache.Entry shown(EmoteGlyphs glyphs) {
        if (cache == null || !enabled() || !ClientThread.isCurrent()) return null;
        var entry = glyphs.entry(cache);
        if (entry.texture() == null) cache.request(entry);
        return entry;
    }

    public static boolean loading() {
        return cache != null && cache.loading();
    }

    public static boolean settled() {
        return !loading() && !RELAYOUT.waiting() && !relayout;
    }

    static void drawn(EmoteCache.Entry entry) {
        if (cache != null) cache.drawn(entry);
    }

    static void drawn(EmoteCache.Entry entry, ChatEmoji emoji, EmoteGlyphs.Size size) {
        if (cache != null) cache.drawn(entry, emoji, size);
    }

    static URI uri(DiscordEmoji emoji) {
        return URI.create("https://cdn.discordapp.com/emojis/" + emoji.id() + (emoji.animated() ? ".gif" : ".png")
                + "?size=" + REQUEST_SIZE);
    }

    private static MediaFrames load(ChatEmoji emoji, MediaCancellation cancellation, ByteBudget.Lease lease)
            throws Exception {
        if (!enabled() || emoji instanceof DiscordSticker && !stickersEnabled()) cancellation.cancel();
        cancellation.check();
        byte[] media = switch (emoji) {
            case DiscordSticker sticker -> MediaDownload.fetch(sticker.animated()
                    ? sticker.webp(StickerRows.PIXELS) : sticker.picture(), cancellation, lease);
            case ChatEmoji.Unicode glyph -> UnicodeEmojis.read(glyph);
            case DiscordEmoji custom -> MediaDownload.fetch(uri(custom), cancellation, lease);
        };
        cancellation.check();
        if (emoji instanceof DiscordSticker && emoji.animated())
            return IsolatedDecoder.decode(media, cancellation, lease, frames -> {});
        return EmoteDecoder.decode(media, lease, cancellation);
    }

    private static void maintain() {
        boolean on = enabled();
        if (on != wasEnabled) {
            wasEnabled = on;
            if (!on) clear();
        }
        boolean stickers = stickersEnabled();
        if (stickersWereEnabled != stickers) {
            stickersWereEnabled = stickers;
            if (!stickers && cache != null) cache.clearStickers();
            relayout = true;
        }
        if (cache != null) cache.maintain();
        relayoutChats();
    }

    public static void clear() {
        if (cache == null) return;
        boolean hadEmotes = cache.size() > 0;
        cache.clear();
        RELAYOUT.clear();
        if (hadEmotes) relayout = true;
        SeqClient.LOGGER.debug("[Emotes] Cleared");
    }
}
