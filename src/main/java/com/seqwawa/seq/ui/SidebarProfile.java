package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.ui.theme.RowInk;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.DiscordRankService;
import com.seqwawa.seq.managers.LeafQuestService;
import com.seqwawa.seq.managers.ThemeManager;
import com.seqwawa.seq.map.MapPlayerHeadRenderer;
import com.seqwawa.seq.model.LeafAccount;
import com.seqwawa.seq.model.RankPresentation;
import com.seqwawa.seq.model.SeqBadgeTier;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.utils.ColorRamp;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign;
import java.awt.Color;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

final class SidebarProfile {
    private static final String STALE_MARK = "!";
    private static final MapPlayerHeadRenderer HEADS = new MapPlayerHeadRenderer();

    private SidebarProfile() {}

    static float rankRoom(float row, float markWidth, float p) {
        return markWidth > 0 ? row - markWidth - p : row;
    }

    static String balanceText(long leaf, float room, java.util.function.Function<String, Float> width) {
        String full = QuestBoardScreen.formatCount(leaf);
        return width.apply(full) <= room ? full : QuestBoardScreen.shortCount(leaf);
    }

    static String leafStatus(LeafQuestService.State state, boolean connected) {
        return switch (state) {
            case NOT_MEMBER -> "Leaf is for members";
            case SIGNED_OUT -> "Connect for Leaf";
            case UNAVAILABLE -> "Leaf is unavailable";
            default -> connected ? "Loading Leaf..." : "Connect for Leaf";
        };
    }

    static void render(UiCanvas canvas, UiBounds box, UiPointer pointer) {
        if (box.height() <= 0 || SeqClient.mc == null || SeqClient.mc.getUser() == null) return;
        LeafQuestService service = LeafQuestService.getInstance();
        boolean connected = ConnectionManager.isConnected();
        if (connected) service.requestRefresh();
        String username = SeqClient.mc.getUser().getName();
        UUID uuid = SeqClient.mc.getUser().getProfileId();
        DiscordRankService ranks = DiscordRankService.getInstance();
        RankPresentation rank = ranks.presentationForMinecraftAccount(uuid, username);
        SeqBadgeTier insignia = ranks.insigniaForMinecraftUsername(username);

        float p = 1;
        float left = box.x() + 4;
        float right = box.right() - 4;
        float headY = box.y() + 6;
        float head = 26;
        UiKit.hover(canvas, box.inset(0, canvas.metrics().uiPixel() * 2), box.contains(pointer));
        var row = ThemeManager.currentTheme().rowInk(BACKGROUND_SIDEBAR, box.contains(pointer));
        UiKit.rule(canvas, box.x(), box.y(), box.width());
        ColorRamp colors = rank == null ? ColorRamp.empty()
                : SeqClient.usePerUserColorsSetting == null || SeqClient.usePerUserColorsSetting.getValue()
                        ? rank.colors() : rank.roleColors();
        if (colors.isGradient()) {
            var stops = colors.stops();
            float span = head / (stops.size() - 1);
            for (int i = 1; i < stops.size(); i++) {
                canvas.fillHorizontalGradient(left + (i - 1) * span, headY, span, head,
                        new Color(stops.get(i - 1)), new Color(stops.get(i)));
            }
        } else {
            canvas.fillRect(left, headY, head, head, colors.isEmpty() ? color(ACCENT_SECONDARY) : new Color(colors.first()));
        }
        HEADS.retain(Set.of(username));
        HEADS.render(canvas, username, left + head / 2, headY + head / 2, head - 2);
        float textX = left + head + 6;
        float badge = 13;
        var badgeImage = insignia == null ? null : PixelArt.asset(insigniaKey(insignia));
        if (badgeImage != null) {
            canvas.drawImage(badgeImage, right - badge, headY - p, badge, badge, 1f);
        }
        float nameRoom = right - textX - (badgeImage != null ? badge + p : 0);
        UiKit.label(canvas, UiKit.fit(username, nameRoom, 11, true), textX, headY + 6, 11,
                row.get(TEXT_PRIMARY), HorizontalAlign.LEFT, true);
        boolean stale = service.state() == LeafQuestService.State.READY && service.refreshFailed();
        if (stale) {
            PixelArt.outlinedText(canvas, STALE_MARK, right, headY + 20, 10, row.get(CONTROL_WARNING), 1f,
                    HorizontalAlign.RIGHT);
        }
        float rankRoom = rankRoom(right - textX, stale ? PixelArt.outlinedInkWidth(STALE_MARK, 10) : 0, p);
        if (rank != null) {
            drawRank(canvas, rank.label(), textX, headY + 20, rankRoom, colors, row);
        } else {
            PixelArt.fitted(canvas, "Guest", textX, headY + 20, rankRoom, 10, row.get(TEXT_MUTED), 1f);
        }

        float rowY = box.y() + 41;
        float barY = box.bottom() - 6;
        if (service.state() != LeafQuestService.State.READY) {
            UiKit.label(canvas, UiKit.fit(leafStatus(service.state(), connected), right - left, 9.5f, false),
                    left, rowY + 2, 9.5f, row.get(TEXT_MUTED), HorizontalAlign.LEFT, false);
            return;
        }
        LeafAccount account = service.snapshot().account();
        LeafAccount.Level level = account.levelOrFirst();
        String lv = "Lv " + level.number();
        PixelArt.levelText(canvas, lv, left, rowY, 10, 1f, HorizontalAlign.LEFT);
        float room = right - left - PixelArt.outlinedInkWidth(lv, 10) - 3 * p;
        String amount = balanceText(account.leaf(), room, text -> PixelArt.leafAmountWidth(text, 10, p));
        float amountWidth = PixelArt.leafAmountWidth(amount, 10, p);
        PixelArt.leafAmount(canvas, amount, right - amountWidth, rowY, 10, 1f, p);
        PixelArt.progressBar(canvas, left, barY, right - left, 4 * p, p, LeafHeader.xpRatio(level), color(ACCENT_PRIMARY), 1f, 10);
    }

    static String insigniaKey(SeqBadgeTier tier) {
        return "badge:insignia_" + tier.name().toLowerCase(Locale.ROOT);
    }

    private static void drawRank(UiCanvas canvas, String label, float x, float y, float room, ColorRamp colors, RowInk row) {
        float size = 12;
        float width = PixelArt.measure(label, size);
        if (width > room) {
            size = 10;
            label = PixelArt.fit(label, room, size);
            if (label.isEmpty()) return;
            width = PixelArt.measure(label, size);
        }
        if (!colors.isGradient()) {
            Color ink = colors.isEmpty() ? row.get(TEXT_SECONDARY) : row.rank(colors.first());
            PixelArt.text(canvas, label, x, y, size, ink, HorizontalAlign.LEFT);
            return;
        }
        var metrics = canvas.metrics();
        float inkWidth = width - 2 / metrics.renderPixelRatio();
        int last = Math.max(1, Math.round(inkWidth) - 1);
        canvas.save();
        try {
            float left = metrics.snap(x);
            for (int column = 0; column <= last; column++) {
                float right = metrics.snap(x + (column == last ? width : column + 1));
                if (right <= left) continue;
                Color ink = row.rank(colors.sample((double) column / last));
                canvas.scissor(left, y - size, right - left, 2 * size);
                left = right;
                PixelArt.text(canvas, label, x, y, size, ink, HorizontalAlign.LEFT);
            }
        } finally {
            canvas.restore();
        }
    }
}
