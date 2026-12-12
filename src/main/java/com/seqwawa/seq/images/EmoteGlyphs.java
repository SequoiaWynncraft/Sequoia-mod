package com.seqwawa.seq.images;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.model.ChatEmoji;
import java.lang.ref.WeakReference;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.Style;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import org.joml.Matrix4f;

/**
 * The font of one emote token, {@code :name:}. The token's first colon is the head and the rest is the tail,
 * each in its own font, so the line's text stays {@code :name:} for copying, the narrator and anything that
 * reads it. Until the image is ready both draw as ordinary text; once it is, the head draws the image and the
 * tail draws nothing.
 *
 * <p>The image is never wider than the token's text, so a line laid out while the emote was text only gets
 * shorter when the image arrives: the rest of that line moves left once, and no line rewraps.
 */
final class EmoteGlyphs implements GlyphSource {
    /** Height of an emote, as Minecraft draws its own inline sprites. */
    static final int HEIGHT = 8;
    /** Widest an emote draws, three heights; wider ones shrink to fit. */
    static final int MAX_WIDTH = 3 * HEIGHT;
    /**
     * Screen pixels per GUI pixel the download is sharp up to: GUI scale 6 at full chat text size. Past it an
     * emote's texels are made larger than the download's.
     */
    static final int MAX_DENSITY = 6;

    private static final GlyphInfo NO_WIDTH = new GlyphInfo() {
        @Override
        public float getAdvance() {
            return 0;
        }

        @Override
        public float getBoldOffset() {
            return 0;
        }
    };
    private static final BakedGlyph NOTHING = new BakedGlyph() {
        @Override
        public GlyphInfo info() {
            return NO_WIDTH;
        }

        @Override
        public TextRenderable.Styled createGlyph(
                float x, float y, int color, int shadowColor, Style style, float boldOffset, float shadowOffset) {
            return null;
        }
    };

    final ChatEmoji emoji;
    final boolean head;
    private final Image image;
    /**
     * Minecraft's default glyphs, held weakly: a reload of resources, which Wynncraft causes on joining and on
     * switching servers, replaces them, and the font set they belong to must not stay alive through a token
     * that hasn't been drawn since. The next lookup of this font after a reload passes the new ones.
     */
    private WeakReference<GlyphSource> text = new WeakReference<>(null);
    private EmoteCache.Entry entry;
    /** The glyphs {@link #textWidth} was measured in, held weakly for the same reason. */
    private WeakReference<GlyphSource> measured = new WeakReference<>(null);
    private float textWidth;

    EmoteGlyphs(ChatEmoji emoji, boolean head) {
        this.emoji = emoji;
        this.head = head;
        this.image = new Image(emoji);
    }

    /** Sets the font the token falls back to, Minecraft's default; it changes when resources reload. */
    void fallback(GlyphSource text) {
        if (this.text.get() != text) this.text = new WeakReference<>(text);
    }

    /** The cache entry this token shows, found again if the cache dropped it. */
    EmoteCache.Entry entry(EmoteCache cache) {
        if (entry == null || entry.removed()) entry = cache.entry(emoji);
        return entry;
    }

    /**
     * The token's glyph for {@code codepoint}. Minecraft only asks right after looking this font up, which
     * passes the current default glyphs; were they gone anyway, the token draws as nothing rather than throw.
     */
    @Override
    public BakedGlyph getGlyph(int codepoint) {
        GlyphSource text = this.text.get();
        if (text == null) return NOTHING;
        try {
            var shown = DiscordEmotes.shown(this);
            if (shown == null || shown.layout() == null) return text.getGlyph(codepoint);
            if (!head) return NOTHING;
            image.update(shown, textWidth(text));
            return image;
        } catch (RuntimeException | LinkageError failure) {
            DiscordEmotes.broke("Laying out an emote", failure);
            return text.getGlyph(codepoint);
        }
    }

    @Override
    public BakedGlyph getRandomGlyph(RandomSource random, int width) {
        GlyphSource text = this.text.get();
        if (text == null) return NOTHING;
        var shown = DiscordEmotes.shown(this);
        return shown == null || shown.layout() == null ? text.getRandomGlyph(random, width) : getGlyph(':');
    }

    /** Width of the token in {@code text}, which the image never exceeds. */
    private float textWidth(GlyphSource text) {
        // The default missing-glyph box can be narrower than a face. A Unicode image
        // always takes one square, even if the fallback is missing or several glyphs wide.
        if (emoji instanceof ChatEmoji.Unicode) return HEIGHT + 1;
        if (measured.get() != text) {
            float width = 0;
            String token = emoji.token();
            for (int i = 0; i < token.length(); i++) width += text.getGlyph(token.charAt(i)).info().getAdvance(false);
            textWidth = width;
            measured = new WeakReference<>(text);
        }
        return textWidth;
    }

    /**
     * Drawn size and advance of an emote {@code imageWidth} by {@code imageHeight} as downloaded: {@link #HEIGHT}
     * tall at its own aspect, at most {@link #MAX_WIDTH} wide and, with a pixel after it, never wider than
     * {@code textWidth}. Sizes are whole GUI pixels.
     */
    static Size size(int imageWidth, int imageHeight, float textWidth) {
        float aspect = (float) imageWidth / imageHeight;
        int width = Math.max(1, Math.round(HEIGHT * aspect));
        float height = HEIGHT;
        if (width > MAX_WIDTH) {
            width = MAX_WIDTH;
            height = MAX_WIDTH / aspect;
        }
        int room = (int) Math.floor(textWidth) - 1;
        if (width > room && room >= 1) {
            height = height * room / width;
            width = room;
        }
        return new Size(width, Math.max(1, Math.round(height)), width + 1);
    }

    /** Drawn size of an emote in GUI pixels, and its advance. */
    record Size(int width, int height, int advance) {}

    /** Size of an emote's frames in its texture. */
    record Texels(int width, int height) {}

    /** Screen pixels per GUI pixel in chat: Minecraft's GUI scale times its "Chat Text Size". */
    static double density(int guiScale, double chatScale) {
        return guiScale * chatScale;
    }

    /**
     * The texels an emote drawn at {@code size} needs at {@code density}: one per screen pixel it covers, rounded
     * to whole pixels and at least one.
     */
    static Texels texels(Size size, double density) {
        return new Texels(Math.max(1, (int) Math.round(size.width() * density)),
                Math.max(1, (int) Math.round(size.height() * density)));
    }

    /** The head's glyph: the image at its size, and the frame due now. */
    private static final class Image implements BakedGlyph, GlyphInfo {
        private final ChatEmoji emoji;
        private EmoteCache.Entry entry;
        private EmoteImage.Layout sized;
        private float textWidth = -1;
        private Size size;

        Image(ChatEmoji emoji) {
            this.emoji = emoji;
        }

        /** Shows {@code shown}, sizing it again only when its layout or the token's text width changed. */
        void update(EmoteCache.Entry shown, float tokenWidth) {
            entry = shown;
            if (shown.layout() != sized || tokenWidth != textWidth) {
                sized = shown.layout();
                textWidth = tokenWidth;
                size = size(sized.width(), sized.height(), tokenWidth);
            }
        }

        @Override
        public GlyphInfo info() {
            return this;
        }

        @Override
        public float getAdvance() {
            return size.advance();
        }

        @Override
        public float getBoldOffset() {
            return 0;
        }

        @Override
        public float getShadowOffset() {
            return 0;
        }

        @Override
        public TextRenderable.Styled createGlyph(
                float x, float y, int color, int shadowColor, Style style, float boldOffset, float shadowOffset) {
            try {
                return quad(x, y, color, style);
            } catch (RuntimeException | LinkageError failure) {
                DiscordEmotes.broke("Drawing an emote", failure);
                return null;
            }
        }

        private TextRenderable.Styled quad(float x, float y, int color, Style style) {
            var texture = entry.texture();
            if (texture == null) return null; // Evicted and loading again: keep the room.
            DiscordEmotes.drawn(entry, emoji, size);
            var layout = entry.layout();
            int frame = layout.frameAt(Clocks.monotonicMillis());
            // Inline sprites sit from a pixel above the letters down to their baseline; a short one is centred.
            float top = y - 1 + (HEIGHT - size.height()) / 2f;
            return new Quad(texture, x, top, x + size.width(), top + size.height(),
                    layout.u0(frame), layout.v0(frame), layout.u1(frame), layout.v1(frame),
                    ARGB.color(ARGB.alpha(color), 0xFFFFFF), style);
        }
    }

    /** One emote frame on a chat line, in its own colours and the line's opacity, without a shadow. */
    record Quad(EmoteCache.Texture texture, float left, float top, float right, float bottom,
                float u0, float v0, float u1, float v1, int color, Style style) implements TextRenderable.Styled {
        @Override
        public void render(Matrix4f pose, VertexConsumer consumer, int light, boolean noDepth) {
            consumer.addVertex(pose, left, top, 0).setUv(u0, v0).setColor(color).setLight(light);
            consumer.addVertex(pose, left, bottom, 0).setUv(u0, v1).setColor(color).setLight(light);
            consumer.addVertex(pose, right, bottom, 0).setUv(u1, v1).setColor(color).setLight(light);
            consumer.addVertex(pose, right, top, 0).setUv(u1, v0).setColor(color).setLight(light);
        }

        @Override
        public RenderType renderType(Font.DisplayMode mode) {
            return texture.renderTypes().select(mode);
        }

        @Override
        public GpuTextureView textureView() {
            return texture.view();
        }

        @Override
        public RenderPipeline guiPipeline() {
            return RenderPipelines.GUI_TEXT;
        }
    }
}
