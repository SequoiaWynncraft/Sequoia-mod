package com.seqwawa.seq.images;

import com.mojang.blaze3d.font.GlyphInfo;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.model.DiscordSticker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GlyphSource;
import net.minecraft.client.gui.font.TextRenderable;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.network.chat.Style;
import net.minecraft.util.ARGB;

final class StickerRows extends EmoteGlyphs {
    static final int SIDE = 45;
    static final int PIXELS = 128;
    private static final char FIRST = '\uE000';
    private static final int ROWS = SIDE / 9;
    private final Slice[] slices = new Slice[ROWS];
    private EmoteCache.Entry entry;
    private int frame;
    private int lastRow = ROWS;

    StickerRows(DiscordSticker sticker, boolean head) {
        super(sticker, head);
    }

    static EmoteGlyphs.Texels texels(MediaFrames frames) {
        int side = Math.min(PIXELS, (int) Math.sqrt(1_000_000.0 / frames.frameCount()) - 1);
        double scale = (double) side / Math.max(frames.width(), frames.height());
        return new EmoteGlyphs.Texels(Math.max(1, (int) Math.round(frames.width() * scale)),
                Math.max(1, (int) Math.round(frames.height() * scale)));
    }

    private static int step() {
        return (int) (9 * (1 + Minecraft.getInstance().options.chatLineSpacing().get()));
    }

    static String lines(String label) {
        var rows = new StringBuilder().append(FIRST).append(label);
        int step = step();
        for (int i = 1; i * step < SIDE; i++) rows.append('\n').append((char) (FIRST + i));
        return rows.toString();
    }

    @Override
    BakedGlyph glyph(int codepoint, GlyphSource text) {
        if (head) return text.getGlyph(codepoint);
        var shown = DiscordEmotes.stickersEnabled() ? DiscordEmotes.shown(this) : null;
        int row = codepoint - FIRST;
        boolean marker = row >= 0 && row < ROWS;
        if (shown == null || shown.texture() == null) return marker ? NOTHING : text.getGlyph(codepoint);
        if (!marker) return NOTHING;
        entry = shown;
        if (slices[row] == null) slices[row] = new Slice(row);
        return slices[row];
    }

    private final class Slice implements BakedGlyph {
        private final int row;
        private static final GlyphInfo WIDTH = GlyphInfo.simple(SIDE);

        Slice(int row) {
            this.row = row;
        }

        @Override public GlyphInfo info() {
            return WIDTH;
        }

        @Override public TextRenderable.Styled createGlyph(
                float x, float y, int color, int shadow, Style style, float bold, float offset) {
            var texture = entry.texture();
            if (texture == null) return null;
            DiscordEmotes.drawn(entry);
            var layout = entry.layout();
            if (row <= lastRow) frame = layout.frameAt(Clocks.monotonicMillis());
            lastRow = row;
            int step = step();
            float scale = (float) SIDE / Math.max(layout.width(), layout.height());
            float width = layout.width() * scale, height = layout.height() * scale;
            float start = (Math.ceilDiv(SIDE, step) * step - height) / 2f - row * step;
            float top = Math.max(0, start), bottom = Math.min(step, start + height);
            if (bottom <= top) return null;
            float left = x + (SIDE - width) / 2;
            float origin = y + Math.round(8 + 4 * Minecraft.getInstance().options.chatLineSpacing().get()) - step;
            float v = layout.v0(frame), dv = (layout.v1(frame) - v) / height;
            return new EmoteGlyphs.Quad(texture, left, origin + top, left + width, origin + bottom,
                    layout.u0(frame), v + (top - start) * dv, layout.u1(frame), v + (bottom - start) * dv,
                    ARGB.color(ARGB.alpha(color), 0xFFFFFF), style);
        }
    }
}
