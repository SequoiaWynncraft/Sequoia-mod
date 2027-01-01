package com.seqwawa.seq.images;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.model.ChatEmoji;
import com.seqwawa.seq.model.DiscordSticker;
import java.lang.ref.WeakReference;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.Style;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import org.joml.Matrix4f;

final class EmoteGlyphs implements GlyphSource {
    static final int HEIGHT = 8;
    static final int MAX_WIDTH = 3 * HEIGHT;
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
    private final StickerRows rows;
    /**
     * Minecraft's default glyphs, held weakly: a reload of resources, which Wynncraft causes on joining and on
     * switching servers, replaces them, and the font set they belong to must not stay alive through a token
     * that hasn't been drawn since. The next lookup of this font after a reload passes the new ones.
     */
    private WeakReference<GlyphSource> text = new WeakReference<>(null);
    private EmoteCache.Entry entry;
    private WeakReference<GlyphSource> measured = new WeakReference<>(null);
    private float textWidth;

    EmoteGlyphs(ChatEmoji emoji, boolean head) {
        this.emoji = emoji;
        this.head = head;
        this.image = new Image(emoji);
        this.rows = !head && emoji instanceof DiscordSticker ? new StickerRows() : null;
    }

    void fallback(GlyphSource text) {
        if (this.text.get() != text) this.text = new WeakReference<>(text);
    }

    EmoteCache.Entry entry(EmoteCache cache) {
        if (entry == null || entry.removed()) entry = cache.entry(emoji);
        return entry;
    }

    @Override
    public BakedGlyph getGlyph(int codepoint) {
        GlyphSource text = this.text.get();
        if (text == null) return NOTHING;
        try {
            if (head && emoji instanceof DiscordSticker) return text.getGlyph(codepoint);
            var shown = DiscordEmotes.shown(this);
            if (rows != null) return rows.glyph(codepoint, shown, text, NOTHING);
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

    private float textWidth(GlyphSource text) {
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

    record Size(int width, int height, int advance) {}

    record Texels(int width, int height) {}

    static double density(int guiScale, double chatScale) {
        return guiScale * chatScale;
    }

    static Texels texels(Size size, double density) {
        return new Texels(Math.max(1, (int) Math.round(size.width() * density)),
                Math.max(1, (int) Math.round(size.height() * density)));
    }

    private static final class Image implements BakedGlyph, GlyphInfo {
        private final ChatEmoji emoji;
        private EmoteCache.Entry entry;
        private EmoteImage.Layout sized;
        private float textWidth = -1;
        private Size size;

        Image(ChatEmoji emoji) {
            this.emoji = emoji;
        }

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
            if (texture == null) return null;
            DiscordEmotes.drawn(entry, emoji, size);
            var layout = entry.layout();
            int frame = layout.frameAt(Clocks.monotonicMillis());
            float top = y - 1 + (HEIGHT - size.height()) / 2f;
            return new Quad(texture, x, top, x + size.width(), top + size.height(),
                    layout.u0(frame), layout.v0(frame), layout.u1(frame), layout.v1(frame),
                    ARGB.color(ARGB.alpha(color), 0xFFFFFF), style);
        }
    }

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
            return texture.renderTypes().guiPipeline();
        }
    }
}
