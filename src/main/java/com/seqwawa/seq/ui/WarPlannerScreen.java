package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.WarMapGeometry.*;
import static com.seqwawa.seq.ui.WarMapSettings.*;
import static com.seqwawa.seq.ui.WarPingPicker.pingCandidates;
import static com.seqwawa.seq.ui.WarPlannerDialogUi.*;
import static com.seqwawa.seq.ui.WarQueueMapOverlay.*;
import static com.seqwawa.seq.ui.WarZonesTab.*;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.WarPlannerManager;
import com.seqwawa.seq.managers.WarTerritoryQueueManager;
import com.seqwawa.seq.model.war.WarCompositionRole;
import com.seqwawa.seq.model.war.WarPlannerSnapshot.RosterMember;
import com.seqwawa.seq.model.war.WarPlannerSnapshot.Team;
import com.seqwawa.seq.model.war.WarPlannerSnapshot.Zone;
import com.seqwawa.seq.model.war.WarPlannerSnapshot.ZoneCategory;
import com.seqwawa.seq.model.war.WarPlannerSnapshot;
import com.seqwawa.seq.network.ConnectionManager;
import com.seqwawa.seq.ui.widget.SliderWidget;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public final class WarPlannerScreen extends SequoiaScreen {
    private static final float PADDING = 12;
    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    private static final float AVAILABILITY_HEIGHT = 48;
    private static final float ROW_HEIGHT = 38;

    private static final float BUTTON_HEIGHT = UiKit.CONTROL_HEIGHT;

    static final int RESOURCE_FILL_ALPHA = 96;

    private final WarTeamsTab teamsTab;
    private final WarZonesTab zones;
    private final Screen parent;
    private final WarPlannerManager manager;
    private final WarTeamEditor teamEditor;
    private final WarSupportEditor supportEditor;
    private final WarRoleEditor roleEditor;
    private final WarPingPicker warPingPicker;
    private Tab tab = Tab.ZONES;
    private float uiMouseX;
    private float uiMouseY;
    private int scrollRows;
    private String flashMessage;
    private String displayedMessage;
    private long displayedMessageAt;

    private java.util.concurrent.CompletableFuture<WarPlannerManager.ActionResult> availabilityUpdate;
    private boolean sectionDropdownOpen;
    private SliderWidget opacitySlider;
    private boolean closed;
    private UiBounds connectButton;

    public WarPlannerScreen(Screen parent) {
        super(Component.literal("War Planner"));
        this.parent = parent;
        this.manager = SeqClient.getWarPlannerManager();
        closed = manager.closedBecause() != null;
        java.util.concurrent.Executor clientExecutor = task -> SeqClient.mc.execute(task);
        java.util.function.Consumer<String> feedback = message -> flashMessage = message;
        teamEditor = new WarTeamEditor(manager, clientExecutor, feedback);
        supportEditor = new WarSupportEditor(manager, clientExecutor, feedback);
        roleEditor = new WarRoleEditor(manager, clientExecutor, feedback);
        warPingPicker = new WarPingPicker(manager, clientExecutor, feedback);
        teamsTab = new WarTeamsTab(manager, new WarTeamsTab.Actions() {
            public void openTeam(Team team) { teamEditor.open(team); }
            public void openSupport(int slot) { supportEditor.open(slot); }
            public void result(java.util.concurrent.CompletableFuture<WarPlannerManager.ActionResult> result) { showResult(result); }
            public void feedback(String message) { flashMessage = message; }
            public boolean busy() { return showBusyControls(); }
        });
        zones = new WarZonesTab(manager, new WarZonesTab.Actions() {
            public void openZone(Zone zone, boolean inspect) { SeqClient.mc.setScreen(new WarTerritoryPickerScreen(WarPlannerScreen.this, zone, inspect)); }
            public void openCategory(ZoneCategory category) { SeqClient.mc.setScreen(new WarZoneCategoryEditorScreen(WarPlannerScreen.this, category)); }
            public void result(java.util.concurrent.CompletableFuture<WarPlannerManager.ActionResult> result) { showResult(result); }
            public void queueResult(java.util.concurrent.CompletableFuture<WarTerritoryQueueManager.ActionResult> result) { showQueueResult(result); }
            public boolean busy() { return showBusyControls(); }
            public String stateLabel() { return WarPlannerScreen.this.stateLabel(); }
            public Color stateColor() { return WarPlannerScreen.this.stateColor(); }
            public void feedback(String message) { flashMessage = message; }
        });
    }

    @Override
    public void tick() {
        if (tab == Tab.ZONES) zones.tick();
        if (manager == null || manager.state() == WarPlannerManager.State.FORBIDDEN
                || manager != SeqClient.getWarPlannerManager()) {
            SeqClient.mc.setScreen(parent);
            return;
        }
        if (warPingPicker.isOpen() && !manager.canManage()) {
            warPingPicker.close();
        }
        boolean wasClosed = closed;
        closed = manager.closedBecause() != null;
        if (closed && !wasClosed) {
            closeDialogs();
        } else if (wasClosed && !closed) {
            refreshPlanner();
        }
    }

    public void refreshPlanner() {
        if (!closed) {
            showResult(manager.refreshNow());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        UiPointer pointer = UiPointer.at(mouseX, mouseY);
        uiMouseX = pointer.x();
        uiMouseY = pointer.y();
        UiRenderer.renderScreen(this, this::renderPlanner);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (shouldBlurBackground(backgroundOpacityPercent())) {
            super.renderBackground(graphics, mouseX, mouseY, partialTick);
        }
    }

    void renderBehindDialog(UiCanvas canvas) {
        float savedX = uiMouseX;
        float savedY = uiMouseY;
        uiMouseX = Float.NEGATIVE_INFINITY;
        uiMouseY = Float.NEGATIVE_INFINITY;
        try {
            renderPlanner(canvas);
        } finally {
            uiMouseX = savedX;
            uiMouseY = savedY;
        }
    }

    private void renderPlanner(UiCanvas canvas) {
        float screenWidth = canvas.metrics().width();
        float height = canvas.metrics().height();
        PlannerViewport viewport = plannerViewport(screenWidth);
        SequoiaSidebarNavigation.render(canvas, SequoiaSidebarNavigation.Destination.WAR,
                new UiPointer(uiMouseX, uiMouseY), headerHeight(viewport.width()), false);
        float screenMouseX = uiMouseX;
        uiMouseX -= viewport.x();
        canvas.save();
        canvas.translate(viewport.x(), 0);
        try {
            float width = viewport.width();
            String closedBecause = manager.closedBecause();
            connectButton = null;
            if (closedBecause != null) {
                renderClosed(canvas, closedBecause, width, height);
                return;
            }
            HeaderControls header = headerControls(width);
            var last = tab == Tab.ZONES && header.opacity().y() == header.refresh().y()
                    ? header.opacity() : header.refresh();
            float titleWidth = width - PADDING - last.right() - 6;
            float titleSize = width < 420 ? 10 : 18;
            UiKit.title(canvas, UiKit.fit("War Planner", titleWidth, titleSize, true), width - PADDING,
                    HEADER_HEIGHT / 2, titleSize, UiCanvas.HorizontalAlign.RIGHT);
            WarPlannerSnapshot current = manager.snapshot();
            RosterMember caller = current == null ? null : current.caller();
            boolean rolesEditable = caller != null;
            renderDropdown(canvas, header.section(), tab.label, sectionDropdownOpen);
            button(canvas, uiMouseX, uiMouseY, header.roles(), "My roles", UiKit.Tone.SECONDARY,
                    showBusyControls() || !rolesEditable);
            button(canvas, uiMouseX, uiMouseY, header.refresh(), "Refresh", UiKit.Tone.SECONDARY,
                    manager.isRequestInFlight() && !availabilityUpdatePending());

            if (tab == Tab.ZONES) {
                var slider = prepareOpacitySlider(width);
                if (slider != null) slider.render(canvas, uiMouseX, uiMouseY);
            }
            renderAvailability(canvas, width);
            renderSectionAction(canvas, width);
            renderContent(canvas, width, height);
            if (tab == Tab.ZONES) {
                zones.renderActions(canvas, uiMouseX, uiMouseY);
            }
            renderDropdownMenus(canvas, width, height);
            renderFeedback(canvas, width, height);

            if (warPingPicker.isOpen()) {
                warPingPicker.render(canvas, width, height, uiMouseX, uiMouseY);
            } else if (roleEditor.isOpen()) {
                roleEditor.render(canvas, width, height, uiMouseX, uiMouseY);
            } else if (teamEditor.isOpen()) {
                teamEditor.render(canvas, width, height, uiMouseX, uiMouseY);
            } else if (supportEditor.isOpen()) {
                supportEditor.render(canvas, width, height, uiMouseX, uiMouseY);
            }
        } finally {
            canvas.restore();
            uiMouseX = screenMouseX;
        }
    }

    private void renderClosed(UiCanvas canvas, String because, float width, float height) {
        UiKit.title(canvas, "War Planner", width - PADDING, HEADER_HEIGHT / 2, 18, UiCanvas.HorizontalAlign.RIGHT);
        float y = height / 2 - 24;
        for (String line : WorldMapUi.wrapText(because, width - PADDING * 2, 14)) {
            text(canvas, line, width / 2, y, 14, color(TEXT_SECONDARY), true);
            y += 18;
        }
        if (manager.state() == WarPlannerManager.State.UNKNOWN) {
            connectButton = new UiBounds(width / 2 - 47, y + 4, 94, BUTTON_HEIGHT);
            button(canvas, uiMouseX, uiMouseY, connectButton, "Connect", UiKit.Tone.PRIMARY, false);
        }
    }

    private void renderFeedback(UiCanvas canvas, float width, float height) {
        String message = manager.lastError() != null ? manager.lastError() : flashMessage;
        if (!java.util.Objects.equals(message, displayedMessage)) {
            displayedMessage = message;
            displayedMessageAt = monotonicMillis();
        }
        if (message == null || message.isBlank()
                || (manager.lastError() == null && monotonicMillis() - displayedMessageAt > 4_000)) return;
        float messageWidth = Math.min(width - PADDING * 2,
                UiRenderer.measureText(message, UiRenderer.FONT, 10).width() + 16);
        UiKit.surface(canvas, new UiBounds(PADDING, height - 32, messageWidth, 24), color(BACKGROUND_POPUP));
        text(canvas, UiKit.fit(message, messageWidth - 16, 10, false),
                PADDING + 8, height - 20, 10, color(TEXT_SECONDARY), false);
    }

    private void renderAvailability(UiCanvas canvas, float width) {
        float y = headerHeight(width);
        UiKit.surface(canvas, new UiBounds(PADDING, y, width - 2 * PADDING, AVAILABILITY_HEIGHT),
                plannerBackground(color(BACKGROUND_CONTENT)));
        WarPlannerSnapshot snapshot = manager.snapshot();
        RosterMember caller = snapshot == null ? null : snapshot.caller();
        Duration remaining = manager.ownAvailabilityRemaining();
        String status = caller != null && caller.available() && !remaining.isZero()
                ? "Available for " + formatDuration(remaining)
                : "Unavailable";
        String roleLabel = caller == null ? "No role" : compositionLabel(caller.compositionRoles());
        AvailabilityLayout layout = availabilityLayout(width);
        if (layout.compact()) {
            text(canvas, UiKit.fit(status + " · " + roleLabel, width - 2 * PADDING, 10, false),
                    PADDING, y + 9, 10, color(remaining.isZero() ? TEXT_SECONDARY : CONTROL_SUCCESS), false);
        } else {
            text(canvas, "Your status", PADDING, y + 13, 10, color(TEXT_MUTED), false);
            UiKit.label(canvas, UiKit.fit(status + " · " + roleLabel, layout.x() - PADDING - 10, 14, true),
                    PADDING, y + 31, 14, color(remaining.isZero() ? TEXT_SECONDARY : CONTROL_SUCCESS),
                    UiCanvas.HorizontalAlign.LEFT, true);
        }

        String[] labels = layout.compact()
                ? new String[] {"30m", "1h", "2h", "Custom", "Off"}
                : new String[] {"30 min", "1 hour", "2 hours", "Custom", "Unavailable"};
        for (int index = 0; index < labels.length; index++) {
            var bounds = layout.buttonBounds(index, y);
            button(canvas, uiMouseX, uiMouseY, bounds, labels[index],
                    index == 4 ? UiKit.Tone.DANGER : UiKit.Tone.SECONDARY, showBusyControls());
        }
    }

    private void renderSectionAction(UiCanvas canvas, float width) {
        if (tab == Tab.ZONES) return;
        text(canvas, stateLabel(), width - PADDING, contentTop(width) + 12, 10, stateColor(), UiCanvas.HorizontalAlign.RIGHT);
        if (!manager.canManage()) return;
        button(canvas, uiMouseX, uiMouseY, new UiBounds(PADDING, contentTop(width), 80, BUTTON_HEIGHT),
                tab == Tab.ROSTER ? "War ping" : "New team", UiKit.Tone.PRIMARY,
                showBusyControls() || (tab == Tab.ROSTER && pingCandidates(manager.snapshot(), "").isEmpty()));
    }

    private void renderContent(UiCanvas canvas, float width, float height) {
        WarPlannerSnapshot snapshot = manager.snapshot();
        if (snapshot == null) {
            text(canvas, manager.state() == WarPlannerManager.State.LOADING ? "Loading…" : "No planner data",
                    width / 2, 160, 14, color(TEXT_MUTED), true);
            return;
        }
        float top = contentTop(width) + (tab == Tab.ZONES ? 0 : 28);
        float bottom = height - PADDING;
        canvas.scissor(0, top, width, Math.max(0, bottom - top));
        switch (tab) {
            case ROSTER -> renderRoster(canvas, snapshot, width, top, bottom);
            case TEAMS -> teamsTab.render(canvas, snapshot, width, top, bottom, uiMouseX, uiMouseY);
            case ZONES -> zones.render(canvas, snapshot, width, top, bottom, uiMouseX, uiMouseY, sectionDropdownOpen);
        }
        canvas.resetScissor();
    }

    private void renderRoster(UiCanvas canvas, WarPlannerSnapshot snapshot, float width, float top, float bottom) {
        List<RosterMember> roster = sortedWarRoster(snapshot);
        if (roster.isEmpty()) {
            text(canvas, "No Sequoia members are online.", PADDING, top + 22, 13, color(TEXT_MUTED), false);
            return;
        }
        int start = Math.min(scrollRows, Math.max(0, roster.size() - 1));
        float y = top;
        for (int index = start; index < roster.size() && y + ROW_HEIGHT <= bottom; index++, y += ROW_HEIGHT) {
            RosterMember member = roster.get(index);
            boolean caller = snapshot.self() != null
                    && snapshot.self().playerUuid() != null
                    && snapshot.self().playerUuid().equalsIgnoreCase(member.playerUuid());
            UiKit.surface(canvas, new UiBounds(PADDING, y + 2, width - PADDING * 2, ROW_HEIGHT - 4),
                    plannerBackground(color(
                            caller
                                    ? ACCENT_PRIMARY_DARK
                                    : index % 2 == 0 ? BACKGROUND_CONTENT : BACKGROUND_CONTENT_FOCUSED)));
            float statusX = width - 128;
            String name = member.displayName() + (caller ? " · You" : "");
            UiKit.label(canvas, UiKit.fit(name, statusX - PADDING - 14, 13, true),
                    PADDING + 8, y + 13, 13, color(TEXT_PRIMARY), UiCanvas.HorizontalAlign.LEFT, true);
            float detailX = renderCompositionIcons(canvas, member.compositionRoles(), PADDING + 8, y + 20)
                    + iconTextGap(member.compositionRoles());
            text(canvas, UiKit.fit(compositionLabel(member.compositionRoles()), statusX - detailX - 6, 10, false),
                    detailX, y + 28, 10, color(TEXT_MUTED), false);
            String assignment = member.teamId() == null ? "No team" : teamName(snapshot, member.teamId());
            text(canvas, UiKit.fit(assignment, width - PADDING - statusX - 8, 11, false),
                    statusX, y + 13, 11, color(TEXT_SECONDARY), false);
            Duration remaining = member.available()
                    ? WarPlannerManager.remainingUntil(member.availableUntil(), manager.serverNow())
                    : Duration.ZERO;
            text(canvas, remaining.isZero() ? "Unavailable" : formatDuration(remaining), statusX, y + 28, 10,
                    color(remaining.isZero() ? TEXT_MUTED : CONTROL_SUCCESS), false);
        }
    }

    private SliderWidget prepareOpacitySlider(float width) {
        if (opacitySlider == null && SeqClient.warPlannerBackgroundOpacitySetting != null) {
            opacitySlider = new SliderWidget(SeqClient.warPlannerBackgroundOpacitySetting, "Opacity %");
        }
        if (opacitySlider != null) {
            var bounds = headerControls(width).opacity();
            opacitySlider.setPosition(bounds.x(), bounds.y(), bounds.width(), bounds.height());
        }
        return opacitySlider;
    }

    private void renderDropdown(UiCanvas canvas, UiBounds bounds, String label, boolean open) {
        DropdownMenu.trigger(canvas, bounds.x(), bounds.y(), bounds.width(), bounds.height(), label, open, true,
                uiMouseX, uiMouseY);
    }

    private void renderDropdownMenus(UiCanvas canvas, float width, float height) {
        if (sectionDropdownOpen) renderDropdownOptions(canvas, headerControls(width).section(),
                java.util.Arrays.stream(Tab.values()).map(candidate -> candidate.label).toList(), tab.ordinal());
        if (tab == Tab.ZONES) zones.renderDropdown(canvas, width, height, uiMouseX, uiMouseY);
    }

    private void renderDropdownOptions(UiCanvas canvas, UiBounds trigger, List<String> labels, int selected) {
        DropdownMenu.list(canvas, trigger.x(), trigger.y() + trigger.height(), trigger.width(), DropdownMenu.ROW_HEIGHT,
                labels, i -> i == selected, 0, labels.size(), uiMouseX, uiMouseY);
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (!plannerModalOpen() && click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            float mx = UiPointer.at(click).x() - plannerViewport(MinecraftUiRenderer.screenWidth()).x();
            float my = UiPointer.at(click).y();
            if (sectionDropdownOpen || zones.dropdownOpen()) return true;
            if (tab == Tab.ZONES) {
                float width = plannerViewport(MinecraftUiRenderer.screenWidth()).width();
                var layout = warMapLayout(width, contentTop(width), MinecraftUiRenderer.screenHeight() - PADDING);
                var controls = warMapControls(layout, manager.canManage());
                if (controls.panel().contains(mx, my) || controls.fit().contains(mx, my) || controls.coloring().contains(mx, my)) return true;
            }
        }
        if ((warPingPicker.isOpen() || zones.actionsOpen()) && click.button() != InputConstants.MOUSE_BUTTON_LEFT) return true;
        if (click.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            PlannerViewport viewport = plannerViewport(MinecraftUiRenderer.screenWidth());
            float mx = UiPointer.at(click).x() - viewport.x();
            float my = UiPointer.at(click).y();
            WarPlannerSnapshot snapshot = manager == null ? null : manager.snapshot();
            if (!warPingPicker.isOpen()
                    && !roleEditor.isOpen()
                    && !teamEditor.isOpen()
                    && !supportEditor.isOpen()
                    && tab == Tab.ZONES
                    && manager != null
                    && manager.canManage()
                    && snapshot != null) {
                float height = MinecraftUiRenderer.screenHeight();
                if (zones.rightClickZoneName(snapshot, mx, my, viewport.width(), height)) {
                    return true;
                }
            }
            return super.mouseClicked(click, outsideScreen);
        }
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(click, outsideScreen);
        }
        PlannerViewport viewport = plannerViewport(MinecraftUiRenderer.screenWidth());
        float mx = UiPointer.at(click).x() - viewport.x();
        float my = UiPointer.at(click).y();
        float width = viewport.width();
        float height = MinecraftUiRenderer.screenHeight();

        if (closed) {
            if (connectButton != null && connectButton.contains(mx, my)) {
                ConnectionManager.getInstance().connectManually();
                return true;
            }
            return SequoiaSidebarNavigation.click(new UiPointer(mx + viewport.x(), my), height,
                    SequoiaSidebarNavigation.Destination.WAR, parent) || super.mouseClicked(click, outsideScreen);
        }
        if (warPingPicker.isOpen()) {
            return warPingPicker.click(mx, my, width, height);
        }
        if (roleEditor.isOpen()) {
            return roleEditor.click(mx, my, width, height);
        }
        if (teamEditor.isOpen()) {
            return teamEditor.click(mx, my, width, height);
        }
        if (supportEditor.isOpen()) {
            return supportEditor.click(mx, my, width, height);
        }
        if (clickPlannerDropdown(mx, my, width, height)) return true;
        if (zones.clickActions(mx, my)) return true;
        if (SequoiaSidebarNavigation.click(new UiPointer(mx + viewport.x(), my), height,
                SequoiaSidebarNavigation.Destination.WAR, parent)) return true;
        HeaderControls header = headerControls(width);
        if (tab == Tab.ZONES) {
            var slider = prepareOpacitySlider(width);
            int opacityBefore = backgroundOpacityPercent();
            boolean sliderClicked = slider != null && slider.mouseClicked(mx, my, 0);
            if (opacityBefore != backgroundOpacityPercent()) SeqClient.configManager.save();
            if (sliderClicked) return true;
        }
        if (header.refresh().contains(mx, my)) {
            if (!manager.isRequestInFlight()) showResult(manager.refreshNow());
            return true;
        }
        if (header.roles().contains(mx, my)) {
            roleEditor.open();
            return true;
        }
        AvailabilityLayout availability = availabilityLayout(width);
        float availabilityY = headerHeight(width);
        if (availability.buttonBounds(0, availabilityY).contains(mx, my)) {
            return setAvailability(30);
        }
        if (availability.buttonBounds(1, availabilityY).contains(mx, my)) {
            return setAvailability(60);
        }
        if (availability.buttonBounds(2, availabilityY).contains(mx, my)) {
            return setAvailability(120);
        }
        if (availability.buttonBounds(3, availabilityY).contains(mx, my)) {
            SeqClient.mc.setScreen(new WarAvailabilityEditorScreen(this));
            return true;
        }
        if (availability.buttonBounds(4, availabilityY).contains(mx, my)) {
            return setAvailability(0);
        }

        if (manager.canManage() && tab != Tab.ZONES && new UiBounds(PADDING, contentTop(width), 80, BUTTON_HEIGHT)
                .contains(mx, my)) {
            if (tab == Tab.ROSTER && !manager.isMutating() && !pingCandidates(manager.snapshot(), "").isEmpty()) {
                if (opacitySlider != null) opacitySlider.onHidden();
                zones.cancelMapDrag();
                teamsTab.cancelDrag();
                zones.cancelZoneDrag();
                warPingPicker.open();
            } else if (tab == Tab.TEAMS && !manager.isMutating()) {
                teamEditor.open(null);
            }
            return true;
        }
        return clickContent(mx, my, width, height) || super.mouseClicked(click, outsideScreen);
    }

    private boolean plannerModalOpen() {
        return warPingPicker.isOpen() || roleEditor.isOpen() || teamEditor.isOpen() || supportEditor.isOpen();
    }

    private boolean clickPlannerDropdown(float mx, float my, float width, float height) {
        var section = headerControls(width).section();
        if (sectionDropdownOpen) {
            sectionDropdownOpen = false;
            int index = DropdownMenu.optionAt(mx, my, section.x(), section.y() + section.height(), section.width(),
                    DropdownMenu.ROW_HEIGHT, Tab.values().length, 0);
            if (index >= 0) {
                tab = Tab.values()[index];
                zones.reset();
                scrollRows = 0;
                teamsTab.reset();
                if (opacitySlider != null) opacitySlider.onHidden();
            }
            return true;
        }
        if (tab == Tab.ZONES && zones.clickDropdown(mx, my, width, height)) {
            if (opacitySlider != null) opacitySlider.onHidden();
            return true;
        }
        if (section.contains(mx, my)) {
            sectionDropdownOpen = true;

        } else {
            return false;
        }
        zones.cancelMapDrag();
        zones.clearQueueClick();
        zones.clearActionMenu();
        if (opacitySlider != null) opacitySlider.onHidden();
        return true;
    }

    private boolean clickContent(float mx, float my, float width, float height) {
        WarPlannerSnapshot snapshot = manager.snapshot();
        if (snapshot == null || my < contentTop(width) + (tab == Tab.ZONES ? 0 : 28) || my > height - PADDING) return false;
        if (tab == Tab.TEAMS) return teamsTab.click(mx, my, width, height);
        if (tab == Tab.ZONES) return zones.click(snapshot, mx, my, width, height);
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (warPingPicker.isOpen()) return true;
        if (tab == Tab.ZONES && opacitySlider != null && click.button() == InputConstants.MOUSE_BUTTON_LEFT && !plannerModalOpen()
                && opacitySlider.mouseDragged(UiPointer.at(click).x()
                        - plannerViewport(MinecraftUiRenderer.screenWidth()).x(), UiPointer.at(click).y())) {
            return true;
        }
        if (tab == Tab.ZONES && click.button() == InputConstants.MOUSE_BUTTON_LEFT && zones.drag(
                UiPointer.at(click).x() - plannerViewport(MinecraftUiRenderer.screenWidth()).x(),
                UiPointer.at(click).y(), plannerViewport(MinecraftUiRenderer.screenWidth()).width(),
                MinecraftUiRenderer.screenHeight(), MinecraftUiRenderer.mouseDelta(deltaX), MinecraftUiRenderer.mouseDelta(deltaY))) return true;
        if (tab == Tab.TEAMS && click.button() == InputConstants.MOUSE_BUTTON_LEFT && teamsTab.drag(
                UiPointer.at(click).x() - plannerViewport(MinecraftUiRenderer.screenWidth()).x(),
                UiPointer.at(click).y())) return true;
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent click) {
        if (warPingPicker.isOpen()) return true;
        if (opacitySlider != null && opacitySlider.mouseReleased(
                UiPointer.at(click).x() - plannerViewport(MinecraftUiRenderer.screenWidth()).x(),
                UiPointer.at(click).y(), UiPointer.button(click))) {
            SeqClient.configManager.save();
            return true;
        }
        if (tab == Tab.ZONES && click.button() == InputConstants.MOUSE_BUTTON_LEFT && zones.release(
                UiPointer.at(click).x() - plannerViewport(MinecraftUiRenderer.screenWidth()).x(),
                UiPointer.at(click).y(), plannerViewport(MinecraftUiRenderer.screenWidth()).width(), MinecraftUiRenderer.screenHeight())) return true;
        if (tab == Tab.TEAMS && click.button() == InputConstants.MOUSE_BUTTON_LEFT && teamsTab.release(
                UiPointer.at(click).x() - plannerViewport(MinecraftUiRenderer.screenWidth()).x(),
                UiPointer.at(click).y(), plannerViewport(MinecraftUiRenderer.screenWidth()).width(), MinecraftUiRenderer.screenHeight())) return true;
        return super.mouseReleased(click);
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent keyEvent) {
        if (teamEditor.keyPressed(keyEvent.key())) return true;

        if (!plannerModalOpen() && (sectionDropdownOpen || zones.dropdownOpen())) {
            if (keyEvent.key() == InputConstants.KEY_ESCAPE) {
                sectionDropdownOpen = false;
                zones.closeDropdown();
            }
            return true;
        }
        if (!plannerModalOpen() && tab == Tab.ZONES && opacitySlider != null && opacitySlider.keyPressed(keyEvent)) {
            SeqClient.configManager.save();
            return true;
        }
        if (keyEvent.key() == InputConstants.KEY_ESCAPE && zones.closeActions()) return true;
        if (warPingPicker.keyPressed(keyEvent.key())) return true;
        return super.keyPressed(keyEvent);
    }

    @Override
    public boolean charTyped(@NotNull CharacterEvent characterEvent) {
        if (!plannerModalOpen() && tab == Tab.ZONES && opacitySlider != null && opacitySlider.charTyped(characterEvent)) return true;
        String typedText = TextInputHelper.getTypedText(characterEvent);
        if (warPingPicker.charTyped(typedText) || teamEditor.charTyped(typedText)) return true;
        return super.charTyped(characterEvent);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (!plannerModalOpen() && (sectionDropdownOpen || zones.dropdownOpen())) return true;
        zones.closeActions();
        if (scrollY == 0) return true;
        int delta = scrollY > 0 ? -1 : 1;
        WarPlannerSnapshot snapshot = manager.snapshot();
        if (snapshot == null) return true;
        if (warPingPicker.isOpen()) {
            warPingPicker.scroll(delta);
        } else if (roleEditor.isOpen()) {
            return true;
        } else if (teamEditor.isOpen()) {
            teamEditor.scroll(delta);
        } else if (supportEditor.isOpen()) {
            supportEditor.scroll(delta);
        } else {
            PlannerViewport viewport = plannerViewport(MinecraftUiRenderer.screenWidth());
            UiPointer at = UiPointer.at(mouseX, mouseY);
            float localMouseX = at.x() - viewport.x();
            float localMouseY = at.y();
            float scrollTop = contentTop(viewport.width()) + (tab == Tab.ZONES ? 0 : 28);
            if (!new UiBounds(PADDING, scrollTop,
                    viewport.width() - PADDING * 2, MinecraftUiRenderer.screenHeight() - scrollTop - PADDING)
                    .contains(localMouseX, localMouseY)) {
                return true;
            }
            if (tab == Tab.TEAMS) { teamsTab.scroll(snapshot, localMouseX, localMouseY, viewport.width(), MinecraftUiRenderer.screenHeight(), delta); return true; }
            if (tab == Tab.ZONES) return zones.scroll(snapshot, localMouseX, localMouseY, viewport.width(), MinecraftUiRenderer.screenHeight(), scrollY);
            scrollRows = clampRows(scrollRows + delta, snapshot.visibleRoster().size());
        }
        return true;
    }

    @Override
    public void onClose() {
        SeqClient.mc.setScreen(parent);
    }

    @Override
    public void removed() {
        if (opacitySlider != null) {
            opacitySlider.onHidden();
            SeqClient.configManager.save();
        }
        closeDialogs();
        zones.closeResources();
        super.removed();
    }

    private void closeDialogs() {
        teamEditor.close();
        supportEditor.close();
        roleEditor.close();
        warPingPicker.close();
    }

    private boolean availabilityUpdatePending() {
        return availabilityUpdate != null && !availabilityUpdate.isDone();
    }

    private boolean showBusyControls() {
        return manager.isMutating() && !availabilityUpdatePending();
    }

    private boolean setAvailability(int minutes) {
        if (manager.isRequestInFlight()) return true;
        availabilityUpdate = minutes == 0 ? manager.clearAvailability() : manager.setAvailability(minutes);
        showResult(availabilityUpdate);
        return true;
    }

    private void showResult(java.util.concurrent.CompletableFuture<WarPlannerManager.ActionResult> future) {
        future.whenComplete((result, error) -> SeqClient.mc.execute(() -> flashMessage = error != null
                ? "War planner request failed."
                : result == null || result.success() ? null : result.message()));
    }

    private void showQueueResult(
            java.util.concurrent.CompletableFuture<WarTerritoryQueueManager.ActionResult> future) {
        future.whenComplete((result, error) -> SeqClient.mc.execute(() -> flashMessage = error != null
                ? "War queue request failed."
                : result == null ? "No response from the war queue." : result.success() ? null : result.message()));
    }

    private String stateLabel() {
        WarPlannerSnapshot current = manager.snapshot();
        if (manager.state() == WarPlannerManager.State.READY
                && current != null
                && !current.discordRolesAvailable()) {
            return "Live · Discord unavailable";
        }
        return switch (manager.state()) {
            case UNKNOWN -> "Waiting";
            case LOADING -> "Loading…";
            case READY -> manager.isMutating() ? "Saving…" : manager.canManage() ? "Live" : "Live · view only";
            case FORBIDDEN -> "Unavailable";
            case OFFLINE -> manager.canManage() ? "Offline · cached" : "Offline · view only";
        };
    }

    private Color stateColor() {
        WarPlannerSnapshot current = manager.snapshot();
        if (manager.state() == WarPlannerManager.State.READY
                && current != null
                && !current.discordRolesAvailable()) {
            return color(CONTROL_WARNING);
        }
        return switch (manager.state()) {
            case READY -> color(CONTROL_SUCCESS);
            case OFFLINE -> color(CONTROL_WARNING);
            default -> color(TEXT_MUTED);
        };
    }

    private static float iconTextGap(List<WarCompositionRole> roles) {
        return roles == null || roles.isEmpty() ? 0 : 2;
    }

    private static String compositionLabel(List<WarCompositionRole> roles) {
        return WarCompositionRole.ordered(roles).stream()
                .map(WarCompositionRole::label)
                .reduce((left, right) -> left + "/" + right)
                .orElse("No role");
    }

    static List<RosterMember> sortedWarRoster(WarPlannerSnapshot snapshot) {
        return snapshot.visibleRoster().stream()
                .sorted(Comparator.comparing(RosterMember::available)
                        .reversed()
                        .thenComparing(
                                Comparator.comparingInt((RosterMember member) -> member.compositionRoles().size())
                                        .reversed())
                        .thenComparing(RosterMember::displayName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    static PlannerViewport plannerViewport(float screenWidth) {
        return new PlannerViewport(SequoiaSidebarNavigation.WIDTH,
                Math.max(1, screenWidth - SequoiaSidebarNavigation.WIDTH));
    }

    static AvailabilityLayout availabilityLayout(float width) {
        if (width >= 520) return new AvailabilityLayout(Math.max(155, width - 360), 13, 58, 76, 6, false);
        float gap = 4;
        float buttonWidth = Math.max(1, (width - PADDING * 2 - gap * 4) / 5);
        return new AvailabilityLayout(PADDING, 23, buttonWidth, buttonWidth, gap, true);
    }

    static HeaderControls headerControls(float width) {
        float sectionWidth = width < 420 ? 68 : 116;
        float actionWidth = width < 420 ? 56 : 64;
        float y = (HEADER_HEIGHT - BUTTON_HEIGHT) / 2;
        var section = new UiBounds(PADDING, y, sectionWidth, BUTTON_HEIGHT);
        var roles = new UiBounds(section.right() + UiKit.GAP, y, actionWidth, BUTTON_HEIGHT);
        var refresh = new UiBounds(roles.right() + UiKit.GAP, y, actionWidth, BUTTON_HEIGHT);
        var opacity = width >= 660
                ? new UiBounds(refresh.right() + 12, y, 240, BUTTON_HEIGHT)
                : new UiBounds(PADDING, section.bottom() + UiKit.GAP, Math.min(240, width - 2 * PADDING), BUTTON_HEIGHT);
        return new HeaderControls(section, roles, refresh, opacity);
    }

    static String formatDuration(Duration duration) {
        long seconds = Math.max(0, duration.getSeconds());
        long totalMinutes = Math.max(1, (seconds + 59) / 60);
        long hours = totalMinutes / 60;
        long minutes = totalMinutes % 60;
        if (hours == 0) return minutes + "m";
        return minutes == 0 ? hours + "h" : hours + "h " + minutes + "m";
    }

    private enum Tab {
        ROSTER("Roster"),
        TEAMS("Teams"),
        ZONES("War Map");

        private final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    record PlannerViewport(float x, float width) {}

    record AvailabilityLayout(
            float x, float y, float regularButtonWidth, float actionButtonWidth, float gap, boolean compact) {
        UiBounds buttonBounds(int index, float top) {
            return new UiBounds(buttonX(index), top + y, buttonWidth(index), BUTTON_HEIGHT);
        }

        float buttonX(int index) {
            int regularButtonsBefore = Math.min(index, 3);
            int actionButtonsBefore = Math.max(0, index - 3);
            return x
                    + regularButtonsBefore * regularButtonWidth
                    + actionButtonsBefore * actionButtonWidth
                    + index * gap;
        }

        float buttonWidth(int index) {
            return index >= 3 ? actionButtonWidth : regularButtonWidth;
        }
    }

    record HeaderControls(UiBounds section, UiBounds roles, UiBounds refresh, UiBounds opacity) {}

}
