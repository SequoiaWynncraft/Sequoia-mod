package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.LEFT;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.managers.TreasuryOutManager;
import com.seqwawa.seq.network.auth.StoredAuthSession;
import com.seqwawa.seq.session.EndReason;
import com.seqwawa.seq.session.SessionManager;
import com.seqwawa.seq.utils.rendering.UiCanvas;

public class ConnectionScreen extends SequoiaPanelScreen {
    private static final float PADDING = SequoiaUiStyle.CONTENT_PADDING;
    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    private UiBounds connectionButton;
    private UiBounds authButton;

    public ConnectionScreen(Screen parent) {
        super(Component.literal("Connection"), parent, SequoiaSidebarNavigation.Destination.CONNECTION);
    }

    @Override
    protected Screen sidebarParent() {
        return this;
    }

    @Override
    protected void draw(UiCanvas canvas) {
        SequoiaUiStyle.drawPanelFrame(canvas, HEADER_HEIGHT);
        drawSidebar(canvas);
        float x = SequoiaSidebarNavigation.WIDTH + PADDING;
        float width = Math.max(0, canvas.metrics().width() - x - PADDING);
        UiKit.icon(canvas, UiKit.Icon.CONNECTION, x + 9, HEADER_HEIGHT / 2, 17, color(ACCENT_PRIMARY));
        UiKit.label(canvas, UiKit.fit("Connection", width - 24, 17, true), x + 24,
                HEADER_HEIGHT / 2, 17, color(TEXT_PRIMARY), LEFT, true);

        ConnectionManager connectionManager = ConnectionManager.getInstance();
        boolean treasuryAccount = isTreasuryAccount();
        boolean connected = showsConnected(
                treasuryAccount, ConnectionManager.isTreasuryOutConnected(), ConnectionManager.isConnected());
        StoredAuthSession signedIn = SeqClient.authService.getCurrentSession();
        boolean authenticated = signedIn != null && signedIn.hasToken();
        String minecraftUsername = signedIn == null ? null : signedIn.minecraftUsername();
        String uptime = connectionManager.getUptimeString();

        float available = canvas.metrics().height() - HEADER_HEIGHT - PADDING * 3;
        boolean stacked = width < 236;
        float cardHeight = Math.clamp((available - 32) / 2, stacked ? 78 : 54, 86);
        cardHeight = Math.min(cardHeight, Math.max(52, available / 2));
        UiBounds connection = new UiBounds(x, HEADER_HEIGHT + PADDING, width, cardHeight);
        UiBounds session = new UiBounds(x, connection.bottom() + PADDING, width, cardHeight);
        connectionButton = drawStatus(canvas, connection, stacked, "Server connection",
                connected ? "Connected" : "Disconnected", connected,
                connected && uptime != null ? "Uptime  ·  " + uptime : "",
                connected ? "Disconnect" : "Connect", connected ? UiKit.Tone.DANGER : UiKit.Tone.PRIMARY);
        String account = minecraftUsername == null || minecraftUsername.isBlank() ? "Unknown" : minecraftUsername;
        authButton = drawStatus(canvas, session, stacked, "Backend session",
                treasuryAccount ? "Not required" : authenticated ? "Ready" : "Not ready",
                treasuryAccount || authenticated,
                treasuryAccount ? "Treasury uses cinfrascitizen" : authenticated ? account : "Select Connect to sign in",
                showsClearSession(authenticated, treasuryAccount) ? "Clear session" : null, UiKit.Tone.DANGER);

        if (session.bottom() + 24 <= canvas.metrics().height()) {
            String note = treasuryAccount ? "Only Treasury OUT is available in this mode."
                    : "Connect checks your Minecraft session and Discord link.";
            UiKit.label(canvas, UiKit.fit(note, width - 8, 10, false), x + 4, session.bottom() + 16,
                    10, color(TEXT_MUTED), LEFT, false);
        }
    }

    private UiBounds drawStatus(UiCanvas canvas, UiBounds card, boolean stacked, String title, String status,
            boolean ready, String detail, String action, UiKit.Tone tone) {
        UiKit.surface(canvas, card, color(BACKGROUND_CONTENT));
        float inset = stacked ? 8 : 12;
        float x = card.x() + inset;
        float buttonWidth = stacked ? card.width() - 2 * inset : 94;
        UiBounds button = new UiBounds(card.right() - inset - buttonWidth,
                stacked ? card.bottom() - 22 : card.centerY() - 11, buttonWidth, stacked ? 18 : 22);
        float room = card.width() - inset * 2 - (stacked || action == null ? 0 : buttonWidth + 8);
        boolean compact = stacked && action != null && card.height() < 72;
        boolean withDetail = !detail.isEmpty() && !compact;
        float center = stacked && action != null ? (card.y() + button.y()) / 2 : card.centerY();
        float line = compact ? 12 : card.height() < 64 || stacked ? 14 : 18;
        float statusY = center + (withDetail ? 0 : line / 2);
        UiKit.label(canvas, UiKit.fit(title, room, 10, true), x, statusY - line, 10, color(TEXT_MUTED), LEFT, true);
        var statusColor = color(ready ? CONTROL_SUCCESS : STATUS_DANGER_BORDER);
        canvas.fillCircle(x + 3, statusY, 3, statusColor);
        float statusSize = compact ? 11 : 13;
        UiKit.label(canvas, UiKit.fit(status, room - 12, statusSize, true),
                x + 12, statusY, statusSize, statusColor, LEFT, true);
        if (withDetail) {
            UiKit.label(canvas, UiKit.fit(detail, room, 10, false), x, statusY + line, 10, color(TEXT_SECONDARY), LEFT, false);
        }
        if (action == null) return null;
        UiKit.action(canvas, button, action, button.contains(pointer), tone, 11);
        return button;
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() != 0) {
            return super.mouseClicked(click, outsideScreen);
        }

        UiPointer at = UiPointer.at(click);
        if (clickSidebar(at)) return true;

        ConnectionManager connectionManager = ConnectionManager.getInstance();
        if (connectionButton != null && connectionButton.contains(at)) {
            if (showsConnected(
                    isTreasuryAccount(), ConnectionManager.isTreasuryOutConnected(), ConnectionManager.isConnected())) {
                connectionManager.disconnectManually();
            } else {
                connectionManager.connectManually();
            }
            return true;
        }

        StoredAuthSession signedIn = SeqClient.authService.getCurrentSession();
        if (authButton != null && authButton.contains(at)
                && showsClearSession(signedIn != null && signedIn.hasToken(), isTreasuryAccount())) {
            SessionManager.getInstance().end(EndReason.CLEAR_SESSION);
            return true;
        }

        return super.mouseClicked(click, outsideScreen);
    }

    static boolean showsConnected(boolean treasuryAccount, boolean treasuryConnected, boolean connected) {
        return treasuryAccount ? treasuryConnected : connected;
    }

    static boolean showsClearSession(boolean authenticated, boolean treasuryAccount) {
        return authenticated && !treasuryAccount;
    }

    private static boolean isTreasuryAccount() {
        return SeqClient.mc.getUser() != null
                && TreasuryOutManager.isTreasuryMinecraftAccount(SeqClient.mc.getUser().getName());
    }
}
