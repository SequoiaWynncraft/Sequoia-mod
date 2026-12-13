package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.DiscordRankService;
import com.seqwawa.seq.managers.LeafQuestService;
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
        boolean hovered = box.contains(pointer);
        if (hovered) UiKit.surface(canvas, box, color(BACKGROUND_CONTENT_FOCUSED));
        UiKit.rule(canvas, box.x(), box.y(), box.width());
        ColorRamp colors = rank == null ? ColorRamp.empty()
                : SeqClient.usePerUserColorsSetting == null || SeqClient.usePerUserColorsSetting.getValue()
                        ? rank.colors() : rank.roleColors();
        if (colors.isEmpty()) {
            canvas.fillRect(left, headY, head, head, color(ACCENT_SECONDARY));
        } else {
            canvas.fillVerticalGradient(left, headY, head, head, new Color(colors.first()), new Color(colors.sample(1)));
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
                color(TEXT_PRIMARY), HorizontalAlign.LEFT, true);
        boolean stale = service.state() == LeafQuestService.State.READY && service.refreshFailed();
        if (stale) {
            PixelArt.outlinedText(canvas, STALE_MARK, right, headY + 20, 10, color(CONTROL_WARNING), 1f,
                    HorizontalAlign.RIGHT);
        }
        float rankRoom = rankRoom(right - textX, stale ? PixelArt.outlinedInkWidth(STALE_MARK, 10) : 0, p);
        if (rank != null) {
            gradientText(canvas, PixelArt.fit(rank.label(), rankRoom, 10), textX, headY + 20, colors);
        } else {
            PixelArt.fitted(canvas, "Guest", textX, headY + 20, rankRoom, 10, color(TEXT_MUTED), 1f);
        }

        float rowY = box.y() + 41;
        float barY = box.bottom() - 6;
        if (service.state() != LeafQuestService.State.READY) {
            UiKit.label(canvas, UiKit.fit(leafStatus(service.state(), connected), right - left, 9.5f, false),
                    left, rowY + 2, 9.5f, color(TEXT_MUTED), HorizontalAlign.LEFT, false);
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

    private static void gradientText(UiCanvas canvas, String value, float x, float y, ColorRamp colours) {
        if (colours.isEmpty()) {
            PixelArt.text(canvas, value, x, y, 10, color(TEXT_SECONDARY), HorizontalAlign.LEFT);
            return;
        }
        Color outline = UiKit.contrast(new Color(colours.sample(.5)));
        if (!colours.isGradient()) {
            rankOutline(canvas, value, x, y, outline);
            PixelArt.text(canvas, value, x, y, 10, new Color(colours.first()), HorizontalAlign.LEFT);
            return;
        }
        record Glyph(String text, float x, Color ink) {}
        Glyph[] glyphs = new Glyph[value.codePointCount(0, value.length())];
        int last = Math.max(1, glyphs.length - 1);
        for (int i = 0, index = 0; i < value.length(); index++) {
            int end = value.offsetByCodePoints(i, 1);
            String letter = value.substring(i, end);
            glyphs[index] = new Glyph(letter, x, new Color(colours.sample((double) index / last)));
            rankOutline(canvas, letter, x, y, outline);
            if (end < value.length()) x += PixelArt.measure(letter, 10);
            i = end;
        }
        for (Glyph glyph : glyphs) {
            PixelArt.text(canvas, glyph.text(), glyph.x(), y, 10, glyph.ink(), HorizontalAlign.LEFT);
        }
    }

    private static void rankOutline(UiCanvas canvas, String text, float x, float y, Color outline) {
        PixelArt.text(canvas, text, x - 1, y, 10, outline, HorizontalAlign.LEFT);
        PixelArt.text(canvas, text, x + 1, y, 10, outline, HorizontalAlign.LEFT);
        PixelArt.text(canvas, text, x, y - 1, 10, outline, HorizontalAlign.LEFT);
        PixelArt.text(canvas, text, x, y + 1, 10, outline, HorizontalAlign.LEFT);
    }
}
