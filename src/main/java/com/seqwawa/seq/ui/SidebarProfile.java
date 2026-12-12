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
import net.minecraft.client.gui.screens.Screen;

public final class SidebarProfile {

    static final float P = 2;
    static final int WIDTH = 60;
    static final int HEIGHT = 38;
    static final int HEAD = 18;
    static final int PAD = 3;
    static final float MARGIN = 8;
    static final float INSET = 10;
    static final String STALE_MARK = "!";

    private static final MapPlayerHeadRenderer HEADS = new MapPlayerHeadRenderer();

    private SidebarProfile() {}

    static boolean shown(float screenHeight) {
        return SeqClient.mc != null && SeqClient.mc.getUser() != null
                && fits(screenHeight, SequoiaSidebarNavigation.destinations().size());
    }

    static boolean fits(float screenHeight, int rows) {
        float top = top(screenHeight);
        var layout = SequoiaSidebarNavigation.sidebarLayout(screenHeight, rows, 22, 6, screenHeight - top);
        return layout.bottom() + MARGIN / 2 <= top;
    }

    public static float reserved(float screenHeight) {
        return shown(screenHeight) ? screenHeight - top(screenHeight) : 0;
    }

    static float top(float screenHeight) {
        return PixelArt.snap(screenHeight - MARGIN - HEIGHT * P, P);
    }

    static UiBounds bounds(float screenHeight) {
        return new UiBounds(INSET, top(screenHeight), WIDTH * P, HEIGHT * P);
    }

    static boolean contains(float mouseX, float mouseY, float screenHeight) {
        return shown(screenHeight) && bounds(screenHeight).contains(mouseX, mouseY);
    }

    public static boolean click(float mouseX, float mouseY, float screenHeight, Screen parent) {
        if (!contains(mouseX, mouseY, screenHeight)) return false;
        if (!(SeqClient.mc.screen instanceof QuestBoardScreen)) SeqClient.mc.setScreen(new QuestBoardScreen(parent));
        return true;
    }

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

    public static void render(UiCanvas canvas, float screenHeight, float mouseX, float mouseY) {
        LeafQuestService service = LeafQuestService.getInstance();
        boolean connected = ConnectionManager.isConnected();
        if (connected) service.requestRefresh();
        if (!shown(screenHeight)) return;
        String username = SeqClient.mc.getUser().getName();
        UUID uuid = SeqClient.mc.getUser().getProfileId();
        DiscordRankService ranks = DiscordRankService.getInstance();
        RankPresentation rank = ranks.presentationForMinecraftAccount(uuid, username);
        SeqBadgeTier insignia = ranks.insigniaForMinecraftUsername(username);

        float p = P;
        float x = INSET;
        float y = top(screenHeight);
        float w = WIDTH * p;
        float h = HEIGHT * p;
        boolean hovered = contains(mouseX, mouseY, screenHeight);
        Color green = color(CONTROL_SUCCESS);
        UiKit.surface(canvas, bounds(screenHeight), color(hovered ? BACKGROUND_CONTENT_FOCUSED : BACKGROUND_CONTENT));

        Color rankColour = rank == null || rank.colors().isEmpty() ? color(TEXT_MUTED) : new Color(rank.colors().first());
        float headX = x + PAD * p;
        float headY = y + PAD * p;
        canvas.fillRect(headX + p, headY + p, (HEAD - 2) * p, (HEAD - 2) * p, color(CONTROL_INPUT));
        HEADS.retain(Set.of(username));
        HEADS.render(canvas, username, headX + HEAD * p / 2, headY + HEAD * p / 2, (HEAD - 2) * p);
        PixelArt.pixelBorder(canvas, headX, headY, HEAD * p, HEAD * p, p, rankColour);

        float textX = headX + (HEAD + PAD) * p;
        float right = x + w - PAD * p;
        float badge = 10 * p;
        var badgeImage = insignia == null ? null : PixelArt.asset(insigniaKey(insignia));
        if (badgeImage != null) {
            canvas.drawImage(badgeImage, right - badge, headY - p, badge, badge, 1f);
        }
        float nameRoom = right - textX - (badgeImage != null ? badge + p : 0);
        UiKit.label(canvas, UiKit.fit(username, nameRoom, 11, true), textX, headY + 9, 11,
                color(TEXT_PRIMARY), HorizontalAlign.LEFT, true);
        boolean stale = service.state() == LeafQuestService.State.READY && service.refreshFailed();
        if (stale) {
            PixelArt.outlinedText(canvas, STALE_MARK, right, headY + 12 * p, 10, color(CONTROL_WARNING), 1f,
                    HorizontalAlign.RIGHT);
        }
        float rankRoom = rankRoom(right - textX, stale ? PixelArt.outlinedInkWidth(STALE_MARK, 10) : 0, p);
        if (rank != null) {
            gradientText(canvas, PixelArt.fit(rank.label(), rankRoom, 10), textX, headY + 12 * p, rank.colors());
        } else {
            PixelArt.fitted(canvas, "Guest", textX, headY + 12 * p, rankRoom, 10, color(TEXT_MUTED), 1f);
        }

        float rowY = y + 26 * p;
        float barY = y + 30 * p;
        float left = x + PAD * p;
        if (service.state() != LeafQuestService.State.READY) {
            UiKit.icon(canvas, UiKit.Icon.LEAF, left + 6, rowY + 5, 11, color(ACCENT_PRIMARY));
            UiKit.label(canvas, UiKit.fit(leafStatus(service.state(), connected), right - left - 15, 9.5f, false),
                    left + 15, rowY + 5, 9.5f, color(TEXT_MUTED), HorizontalAlign.LEFT, false);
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
        PixelArt.progressBar(canvas, left, barY, right - left, 4 * p, p, LeafHeader.xpRatio(level), green, 1f, 10);
    }

    static String insigniaKey(SeqBadgeTier tier) {
        return "badge:insignia_" + tier.name().toLowerCase(Locale.ROOT);
    }

    private static void gradientText(UiCanvas canvas, String value, float x, float y, ColorRamp colours) {
        if (colours == null || colours.isEmpty()) {
            PixelArt.text(canvas, value, x, y, 10, color(TEXT_SECONDARY), HorizontalAlign.LEFT);
            return;
        }
        float cursor = x;
        int count = value.length();
        for (int i = 0; i < count; i++) {
            String letter = value.substring(i, i + 1);
            double position = count <= 1 ? 0 : (double) i / (count - 1);
            PixelArt.text(canvas, letter, cursor, y, 10, new Color(colours.sample(position)), HorizontalAlign.LEFT);
            cursor += PixelArt.measure(letter, 10);
        }
    }
}
