package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.model.LeafAccount;
import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign;
import java.awt.Color;

final class LeafHeader {

    static final float P = 2;
    static final int HEIGHT = 46;
    static final int STRIP = 17;
    static final float MIN_LEVEL_COLUMN = 124;

    static final String STALE_NOTE = "Couldn't reach Leaf";

    private LeafHeader() {}

    record Layout(float height, boolean balanceBeside, float levelX, float levelWidth, float balanceSize) {}

    static int medalInset() {
        return (HEIGHT - 32) / 2;
    }

    static Layout layout(float width, float largeBalance, float smallBalance) {
        float levelX = (medalInset() + 32 + 6) * P;
        float right = 7 * P;
        for (float[] option : new float[][] {{largeBalance, 30}, {smallBalance, 20}}) {
            float levelWidth = width - levelX - right - option[0] - 13 * P;
            if (levelWidth >= MIN_LEVEL_COLUMN) {
                return new Layout(HEIGHT * P, true, levelX, PixelArt.snap(levelWidth, P), option[1]);
            }
        }
        return new Layout((HEIGHT + STRIP) * P, false, levelX, PixelArt.snap(Math.max(0, width - levelX - right), P), 20);
    }

    static String xpLine(LeafAccount.Level level) {
        return QuestBoardScreen.formatCount(level.xpIntoLevel()) + " / " + QuestBoardScreen.formatCount(level.xpForNextLevel())
                + " XP";
    }

    static String toNextLine(LeafAccount.Level level) {
        long left = Math.max(0, level.xpForNextLevel() - level.xpIntoLevel());
        return QuestBoardScreen.formatCount(left) + " XP to level " + (level.number() + 1);
    }

    static float xpRatio(LeafAccount.Level level) {
        if (level.xpForNextLevel() <= 0) return 0;
        return Math.max(0, Math.min(1, (float) level.xpIntoLevel() / level.xpForNextLevel()));
    }

    static void render(UiCanvas canvas, LeafAccount account, boolean stale, float x, float y, float width) {
        float p = P;
        LeafAccount.Level level = account.levelOrFirst();
        String amount = QuestBoardScreen.formatCount(account.leaf());
        Layout layout = layout(width, PixelArt.leafAmountWidth(amount, 30, p), PixelArt.leafAmountWidth(amount, 20, p));
        float h = layout.height();
        Color green = color(CONTROL_SUCCESS);
        PixelArt.pixelPanel(canvas, x, y, width, h, p, PixelArt.mix(green, color(BACKGROUND_POPUP), 0.35f), 1f,
                PixelArt.SEE_THROUGH);

        float medalX = x + medalInset() * p;
        float medalY = y + (HEIGHT - 32) / 2f * p;
        PixelArt.halo(canvas, "level", medalX, medalY, p, 1f);
        PixelArt.levelMedal(canvas, level.number(), medalX, medalY, p, 1f);

        float tx = x + layout.levelX();
        float tw = layout.levelWidth();
        float barWidth = tw;
        PixelArt.outlinedText(canvas, "SEQUOIA LEVEL", tx, y + 13 * p, 10, green, 1f, HorizontalAlign.LEFT);
        PixelArt.progressBar(canvas, tx, y + 19 * p, barWidth, 8 * p, p, xpRatio(level), green, 1f, 10);
        PixelArt.text(canvas, xpLine(level), tx, y + 33 * p, 10, color(TEXT_SECONDARY), HorizontalAlign.LEFT);
        String toNext = toNextLine(level);
        if (PixelArt.measure(xpLine(level), 10) + PixelArt.measure(toNext, 10) + 6 * p <= barWidth) {
            PixelArt.text(canvas, toNext, tx + barWidth, y + 33 * p, 10, color(TEXT_MUTED), HorizontalAlign.RIGHT);
        }

        if (layout.balanceBeside()) {
            float rx = x + width - 7 * p;
            float divider = tx + tw + 6 * p;
            canvas.fillRect(divider, y + 8 * p, p, (HEIGHT - 16) * p, PixelArt.withAlpha(color(ACCENT_DIVIDER), 0.8f));
            PixelArt.outlinedText(canvas, "BALANCE", rx, y + 13 * p, 10, green, 1f, HorizontalAlign.RIGHT);
            float size = layout.balanceSize();
            float amountWidth = PixelArt.leafAmountWidth(amount, size, p);
            PixelArt.leafAmount(canvas, amount, PixelArt.snap(rx - amountWidth, p), y + (size >= 30 ? 26 : 24) * p, size,
                    1f, p);
            if (stale) {
                PixelArt.text(canvas, STALE_NOTE, rx, y + 35 * p, 10, color(CONTROL_WARNING), HorizontalAlign.RIGHT);
            }
            return;
        }
        float stripTop = y + HEIGHT * p;
        canvas.fillRect(x + 4 * p, stripTop - p, width - 8 * p, p, PixelArt.withAlpha(color(ACCENT_DIVIDER), 0.8f));
        float mid = stripTop + (STRIP - 2) / 2f * p;
        PixelArt.outlinedText(canvas, stale ? STALE_NOTE : "BALANCE", x + 7 * p, mid, 10,
                stale ? color(CONTROL_WARNING) : green, 1f, HorizontalAlign.LEFT);
        float amountWidth = PixelArt.leafAmountWidth(amount, 20, p);
        PixelArt.leafAmount(canvas, amount, PixelArt.snap(x + width - 7 * p - amountWidth, p), mid, 20, 1f, p);
    }
}
