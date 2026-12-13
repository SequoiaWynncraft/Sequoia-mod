package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import static com.seqwawa.seq.ui.WorldMapUi.*;

import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.map.GatheringMapImageService;
import com.seqwawa.seq.map.IngredientFarmSpot;
import com.seqwawa.seq.map.MapCalibration;
import com.seqwawa.seq.map.MapBounds;
import com.seqwawa.seq.map.MapDisplayMode;
import com.seqwawa.seq.map.MapFocus;
import com.seqwawa.seq.map.MapViewport;
import com.seqwawa.seq.map.MapPlayerHeadRenderer;
import com.seqwawa.seq.map.WorldEventService;
import com.seqwawa.seq.map.WorldMapSettings;
import com.seqwawa.seq.map.WorldMapBackgroundRenderer;
import com.seqwawa.seq.managers.IngredientGuideManager;
import com.seqwawa.seq.render.MinecraftGuiOverlay;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import net.minecraft.world.item.ItemStack;

public class WorldMapScreen extends Screen implements MinecraftGuiOverlay {
    private static final long CENTER_PLAYER_WARNING_DURATION_MS = 6_767;

    private static final float WORLD_EVENT_DETAIL_HEIGHT = 122;

    private static final double MIN_PIXELS_PER_BLOCK = MapViewport.MIN_PIXELS_PER_BLOCK;
    private static final double MAX_PIXELS_PER_BLOCK = MapViewport.MAX_PIXELS_PER_BLOCK;

    private static final double CONTEXT_FOCUS_MAX_PIXELS_PER_BLOCK = 0.75;

    private final GatheringMapImageService mapImageService = GatheringMapImageService.getInstance();
    private final WorldMapBackgroundRenderer mapBackground = new WorldMapBackgroundRenderer(mapImageService);
    private final MapPlayerHeadRenderer playerHeads = new MapPlayerHeadRenderer();
    private final WorldMapSettings mapSettings = WorldMapSettings.getInstance();
    private final WorldEventService worldEventService = WorldEventService.getInstance();
    private final WorldEventMapMode eventMode = new WorldEventMapMode(worldEventService::snapshot,
            worldEventService::status, mapSettings, new WorldEventMapMode.Tracking() {
                public Set<String> ids() { return SeqClient.configManager.trackedWorldEventIds(); }
                public void setTracked(String id, boolean tracked) { SeqClient.configManager.setWorldEventTracked(id, tracked); }
            });

    private double centerX = (MapCalibration.MIN_WORLD_X + MapCalibration.MAX_WORLD_X) / 2.0;
    private double centerZ = (MapCalibration.MIN_WORLD_Z + MapCalibration.MAX_WORLD_Z) / 2.0;
    private double pixelsPerBlock = 0.08;
    private boolean initializedViewport;
    private boolean draggingMap;
    private boolean mapDragMoved;
    private boolean clearIngredientSelectionOnRelease;
    private boolean wideInsights;
    private boolean compactInsights;
    private final TimedBanner centerPlayerWarning = new TimedBanner(Clocks::monotonicMillis);

    private MapDisplayMode displayMode = MapDisplayMode.GATHERING;
    private boolean mapModeDropdownOpen;
    private final GatheringMapMode gatheringMode = new GatheringMapMode(mapSettings, new GatheringMapMode.Actions() {
        public void center(double x, double z, double scale) { centerX = x; centerZ = z; pixelsPerBlock = scale; }
        public void startDragging() { draggingMap = true; }
        public void copy(String coordinates) { copyToClipboard(coordinates); }
        public void renderPlayer(UiCanvas canvas, MapViewport viewport) { WorldMapScreen.this.renderPlayer(canvas, viewport); }
    });
    private final IngredientMapMode ingredientMode;
    private final Screen parent;
    private UiPointer pointer = UiPointer.ORIGIN;

    public WorldMapScreen(Screen parent) {
        this(parent, null, ItemStack.EMPTY, null);
    }

    public WorldMapScreen(Screen parent, MapFocus mapFocus) {
        this(parent, mapFocus, ItemStack.EMPTY, null);
    }

    public WorldMapScreen(Screen parent, MapFocus mapFocus, ItemStack mapFocusIcon) {
        this(parent, mapFocus, mapFocusIcon, null);
    }

    public WorldMapScreen(
            Screen parent,
            MapFocus mapFocus,
            ItemStack mapFocusIcon,
            GameProfile mapFocusSkinProfile) {
        this(parent, mapFocus, mapFocusIcon, mapFocusSkinProfile, null);
    }

    public WorldMapScreen(Screen parent, IngredientFarmSpot farmSpot) {
        this(parent, null, ItemStack.EMPTY, null, farmSpot);
    }

    private WorldMapScreen(
            Screen parent,
            MapFocus mapFocus,
            ItemStack mapFocusIcon,
            GameProfile mapFocusSkinProfile,
            IngredientFarmSpot farmSpot) {
        super(Component.literal("Sequoia Map"));
        this.parent = parent;
        ingredientMode = new IngredientMapMode(mapFocus, mapFocusIcon, mapFocusSkinProfile, farmSpot,
                mapSettings, new IngredientMapMode.Actions() {
                    public void center(IngredientFarmSpot spot) { centerOnIngredientFarmSpot(spot); }
                    public void openGuide() { SeqClient.mc.setScreen(new IngredientGuideScreen(WorldMapScreen.this)); }
                    public void copy(String coordinates) { copyToClipboard(coordinates); }
                });
        displayMode = (mapFocus == null || mapFocus.markers().isEmpty()) && farmSpot == null
                ? mapSettings.displayMode()
                : MapDisplayMode.INGREDIENTS;
        wideInsights = mapSettings.insightsSidebarOpen();
        mapImageService.requestLoad();
        IngredientGuideManager.getInstance().requestRefresh();
        SeqClient.worldEventManager.requestMapRefresh();
    }

    @Override
    public void removed() {
        gatheringMode.close();
        UiRenderer.renderResource(canvas -> {
            mapBackground.close();
            playerHeads.close();
        });
        super.removed();
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        pointer = UiPointer.at(mouseX, mouseY);

        float screenWidth = uiScreenWidth();
        float screenHeight = uiScreenHeight();
        var map = layout().map();
        float mapW = map.width();
        float mapH = map.height();

        if (!initializedViewport) {
            initializedViewport = true;
            if (ingredientMode.selectedSpot() != null) {
                centerOnIngredientFarmSpot(ingredientMode.selectedSpot());
            } else if (ingredientMode.hasMapFocus()) {
                fitMapFocus(mapW, mapH);
            } else {
                fitFullMap(mapW, mapH);
            }
        }

        if (displayMode == MapDisplayMode.GATHERING) {
            gatheringMode.refresh(mapFrame(pointer.x(), pointer.y()));
        } else if (displayMode == MapDisplayMode.WORLD_EVENTS) {
            eventMode.refresh();
        } else if (displayMode == MapDisplayMode.INGREDIENTS) {
            IngredientGuideManager.getInstance().requestRefresh();
        }
        MapViewport viewport = mapViewport(screenWidth, screenHeight);
        UiRenderer.renderScreen(this, canvas -> {
            renderNvg(canvas, viewport);
            drawMapModeControl(canvas);
        });
    }

    private void renderNvg(UiCanvas canvas, MapViewport viewport) {
        ingredientMode.beginFrame(mapFrame(pointer.x(), pointer.y()));
        renderMapBackground(canvas, viewport);
        var frame = mapFrame(pointer.x(), pointer.y());
        switch (displayMode) {
            case GATHERING -> gatheringMode.renderMap(canvas, frame);
            case WORLD_EVENTS -> eventMode.renderMap(canvas, frame);
            case INGREDIENTS -> ingredientMode.renderMap(canvas, viewport);
        }
        if (displayMode != MapDisplayMode.GATHERING) renderPlayer(canvas, viewport);
        var layout = layout();
        if (layout.showFilters()) renderSidebar(canvas);
        if (layout.showInsights()) renderInsightsSidebar(canvas, layout);
    }

    @Override
    public void renderMinecraftGuiOverlay(GuiGraphics graphics, UiRenderMetrics metrics) {
        if (displayMode == MapDisplayMode.INGREDIENTS) ingredientMode.renderMinecraftGuiOverlay(graphics, metrics);
    }

    private void renderMapBackground(UiCanvas canvas, MapViewport viewport) {
        mapBackground.render(canvas, viewport);
        mapImageService.unavailableMessage()
                .ifPresent(message -> renderMapUnavailable(canvas, viewport, message));
    }

    private void renderMapUnavailable(UiCanvas canvas, MapViewport viewport, String message) {
        float panelWidth = Math.min(430, Math.max(220, viewport.screenWidth() - 64));
        float contentWidth = panelWidth - 32;
        List<String> lines = wrapText(message, contentWidth, 11);
        float panelHeight = 48 + lines.size() * 16;
        float x = viewport.screenX() + (viewport.screenWidth() - panelWidth) / 2;
        float y = viewport.screenY() + (viewport.screenHeight() - panelHeight) / 2;

        canvas.fillRoundedRect(x, y, panelWidth, panelHeight, 6, color(STATUS_DANGER_BACKGROUND));
        canvas.strokeRect(x, y, panelWidth, panelHeight, 1, color(STATUS_DANGER_BORDER));
        UiKit.label(canvas, "Map unavailable", x + panelWidth / 2, y + 18, 14, color(TEXT_PRIMARY),
                UiCanvas.HorizontalAlign.CENTER, true);
        for (int index = 0; index < lines.size(); index++) {
            drawText(
                    canvas,
                    x + 16,
                    y + 42 + index * 16,
                    11,
                    lines.get(index),
                    color(TEXT_SECONDARY),
                    TextAlignment.LEFT);
        }
    }

    private void renderPlayer(UiCanvas canvas, MapViewport viewport) {
        playerHeads.renderLocalPlayer(canvas, viewport);
    }

    private void renderSidebar(UiCanvas canvas) {
        WorldMapFrame frame = mapFrame(pointer.x(), pointer.y());
        if (displayMode == MapDisplayMode.INGREDIENTS) ingredientMode.renderSidebar(canvas, frame, centerPlayerButtonLabel());
        else if (displayMode == MapDisplayMode.WORLD_EVENTS) eventMode.renderSidebar(canvas, frame, centerPlayerButtonLabel());
        else gatheringMode.renderSidebar(canvas, frame, centerPlayerButtonLabel());
    }

    private void renderInsightsSidebar(UiCanvas canvas, WorldMapLayout layout) {
        var panel = layout.insights();
        float x = panel.x();
        panel.fill(canvas, color(MAP_SIDEBAR));
        MapSidebar.header(canvas, panel.x(), panel.width());
        if (!layout.compact()) {
            UiKit.label(canvas, "Insights", x + PADDING, 22, 14, color(MAP_TITLE), UiCanvas.HorizontalAlign.LEFT, true);
        }
        canvas.scissor(x, MapSidebar.HEADER_HEIGHT, panel.width(), Math.max(0, panel.height() - MapSidebar.HEADER_HEIGHT));
        if (displayMode == MapDisplayMode.WORLD_EVENTS) {
            eventMode.renderInsights(canvas, mapFrame(pointer.x(), pointer.y()), x, 60, 142);
        } else if (displayMode == MapDisplayMode.INGREDIENTS) {
            ingredientMode.renderInsights(canvas, mapFrame(pointer.x(), pointer.y()), x);
        } else {
            gatheringMode.renderInsights(canvas, mapFrame(pointer.x(), pointer.y()), x);
        }
        canvas.resetScissor();
    }

    private void drawMapModeControl(UiCanvas canvas) {
        var layout = layout();
        var mode = WorldMapLayout.MODE;
        var close = layout.close();
        UiKit.action(canvas, close, "", close.contains(pointer), UiKit.Tone.SECONDARY, 12);
        UiKit.icon(canvas, UiKit.Icon.CLOSE, close.centerX(), close.centerY(), 13, color(TEXT_PRIMARY));
        UiKit.action(canvas, layout.toggle(), layout.toggleLabel(), layout.toggle().contains(pointer), UiKit.Tone.SECONDARY, 11);
        DropdownMenu.trigger(canvas, mode.x(), mode.y(), mode.width(), mode.height(),
                displayMode.label(), mapModeDropdownOpen, true, pointer.x(), pointer.y());
        if (mapModeDropdownOpen) {
            DropdownMenu.list(canvas, mode.x(), mode.bottom(), mode.width(), mode.height(),
                    java.util.Arrays.stream(MapDisplayMode.values()).map(MapDisplayMode::label).toList(),
                    i -> MapDisplayMode.values()[i] == displayMode, 0, MapDisplayMode.values().length, pointer.x(), pointer.y());
        }
    }

    private boolean clickMapModeDropdown(float mx, float my) {
        if (WorldMapLayout.MODE.contains(mx, my)) {
            mapModeDropdownOpen = !mapModeDropdownOpen;
            closeSearchDropdowns();
            draggingMap = false;
            return true;
        }
        if (mapModeDropdownOpen) {
            int option = WorldMapLayout.optionAt(mx, my);
            mapModeDropdownOpen = false;
            if (option >= 0) {
                setDisplayMode(MapDisplayMode.values()[option]);
                compactInsights = false;
            }
            return true;
        }
        return false;
    }

    private String centerPlayerButtonLabel() {
        String warning = centerPlayerWarning.message();
        return warning != null ? warning : "Center on me";
    }

    private boolean copyHoveredCoordinates(float mx, float my, float screenWidth, float screenHeight) {
        MapViewport viewport = mapViewport(screenWidth, screenHeight);
        if (displayMode == MapDisplayMode.INGREDIENTS) return ingredientMode.copyHovered(mapFrame(mx, my));
        var layout = layout();
        float insightsX = layout.insights().x();
        if (displayMode == MapDisplayMode.WORLD_EVENTS) {
            if (layout.showInsights()
                    && eventMode.selected() != null
                    && new UiBounds(insightsX + PADDING, 142 + 4,
                            layout.insights().width() - PADDING * 2, WORLD_EVENT_DETAIL_HEIGHT).contains(mx, my)) {
                copyToClipboard(WorldEventMapMode.worldEventCoordinates(eventMode.selected().locations().getFirst()));
                return true;
            }
            if (viewport.isInsideScreen(mx, my)
                    && eventMode.hovered() != null
                    && eventMode.hoveredLocationIndex() >= 0) {
                copyToClipboard(WorldEventMapMode.worldEventCoordinates(
                        eventMode.hovered().locations().get(eventMode.hoveredLocationIndex())));
                return true;
            }
            return false;
        }
        return gatheringMode.copyHoveredCoordinates(mapFrame(mx, my), layout.showInsights(), insightsX);
    }

    private void copyToClipboard(String text) {
        SeqClient.mc.keyboardHandler.setClipboard(text);
    }

    private void fitFullMap(float mapW, float mapH) {
        pixelsPerBlock = MapViewport.fitPixelsPerBlock(
                MapCalibration.fullBounds(), mapW, mapH, MapViewport.FULL_MAP_FIT_SCALE);
    }

    private void fitMapFocus(float mapW, float mapH) {
        MapBounds bounds = ingredientMode.focusBounds();
        centerX = (bounds.minX() + bounds.maxX()) / 2.0;
        centerZ = (bounds.minZ() + bounds.maxZ()) / 2.0;
        double spanX = Math.max(80, bounds.maxX() - bounds.minX());
        double spanZ = Math.max(80, bounds.maxZ() - bounds.minZ());
        double xScale = Math.max(1, mapW - 80) / spanX;
        double zScale = Math.max(1, mapH - 100) / spanZ;
        pixelsPerBlock = clamp(
                Math.min(Math.min(xScale, zScale) * 0.9, CONTEXT_FOCUS_MAX_PIXELS_PER_BLOCK),
                MIN_PIXELS_PER_BLOCK,
                MAX_PIXELS_PER_BLOCK);
    }

    private void centerOnIngredientFarmSpot(IngredientFarmSpot spot) {
        centerX = spot.x();
        centerZ = spot.z();
        pixelsPerBlock = Math.max(pixelsPerBlock, 0.35);
    }

    private boolean centerOnPlayer() {
        if (SeqClient.mc.player == null) {
            return false;
        }
        double playerX = SeqClient.mc.player.getX();
        double playerZ = SeqClient.mc.player.getZ();
        if (!MapCalibration.fullBounds().contains(playerX, playerZ)) {
            return false;
        }
        centerX = playerX;
        centerZ = playerZ;
        pixelsPerBlock = Math.max(pixelsPerBlock, 0.18);
        return true;
    }

    @Override
    public void onClose() {
        SeqClient.mc.setScreen(parent instanceof net.minecraft.client.gui.screens.ChatScreen ? null : parent);
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        UiPointer at = UiPointer.at(click);
        float mx = at.x();
        float my = at.y();
        float screenWidth = uiScreenWidth();
        float screenHeight = uiScreenHeight();

        if (layout().close().contains(mx, my)) {
            if (click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
                onClose();
            }
            return true;
        }
        if (click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && clickMapModeDropdown(mx, my)) {
            return true;
        }
        if (WorldMapLayout.overMode(mx, my, mapModeDropdownOpen)) {
            return true;
        }
        if (click.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (copyHoveredCoordinates(mx, my, screenWidth, screenHeight)) {
                return true;
            }
            return super.mouseClicked(click, outsideScreen);
        }
        if (click.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(click, outsideScreen);
        }
        mapDragMoved = false;
        clearIngredientSelectionOnRelease = false;

        var layout = layout();
        if (layout.toggle().contains(at)) {
            if (layout.compact()) compactInsights = !compactInsights;
            else {
                wideInsights = !wideInsights;
                mapSettings.setInsightsSidebarOpen(wideInsights);
            }
            closeSearchDropdowns();
            draggingMap = false;
            return true;
        }
        if (layout.insights().contains(at)) {
            float x = layout.insights().x();
            if (displayMode == MapDisplayMode.WORLD_EVENTS) eventMode.clickTrackingButton(mapFrame(mx, my), x, 142);
            if (displayMode == MapDisplayMode.GATHERING) gatheringMode.clickInsights(mapFrame(mx, my), x);
            return true;
        }
        if (mx < SIDEBAR_WIDTH && my < MapSidebar.HEADER_HEIGHT) return true;
        if (MapSidebar.CENTER_PLAYER.contains(mx, my)) {
            if (!centerOnPlayer()) centerPlayerWarning.show("Outside the world map", CENTER_PLAYER_WARNING_DURATION_MS);
            return true;
        }
        MapViewport focusedViewport = mapViewport(screenWidth, screenHeight);
        if (displayMode == MapDisplayMode.INGREDIENTS) {
            if (focusedViewport.isInsideScreen(mx, my)) {
                clearIngredientSelectionOnRelease = !ingredientMode.clickMap(mapFrame(mx, my));
                draggingMap = true;
                closeSearchDropdowns();
                return true;
            }
            if (ingredientMode.clickSidebar(mapFrame(mx, my))) return true;
            return super.mouseClicked(click, outsideScreen);
        }
        if (displayMode == MapDisplayMode.WORLD_EVENTS) {
            if (mouseClickedWorldEvents(mx, my)) {
                return true;
            }
            return super.mouseClicked(click, outsideScreen);
        }
        return gatheringMode.click(mapFrame(mx, my)) || super.mouseClicked(click, outsideScreen);
    }

    private boolean mouseClickedWorldEvents(float mx, float my) {
        WorldMapFrame frame = mapFrame(mx, my);
        if (eventMode.clickSidebar(frame)) return true;
        if (!frame.viewport().isInsideScreen(mx, my)) return false;
        eventMode.selectHovered();
        draggingMap = true;
        closeSearchDropdowns();
        return true;
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent click) {
        boolean clearIngredientSelection = click.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && draggingMap
                && clearIngredientSelectionOnRelease
                && !mapDragMoved;
        draggingMap = false;
        mapDragMoved = false;
        clearIngredientSelectionOnRelease = false;
        if (clearIngredientSelection) {
            ingredientMode.clearSelections();
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (draggingMap) {
            mapDragMoved = true;
            clearIngredientSelectionOnRelease = false;
            centerX -= MinecraftUiRenderer.mouseDelta(deltaX) / pixelsPerBlock;
            centerZ -= MinecraftUiRenderer.mouseDelta(deltaY) / pixelsPerBlock;
            gatheringMode.clearHover();
            eventMode.clearHover();
            ingredientMode.clearHover();
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        UiPointer at = UiPointer.at(mouseX, mouseY);
        float mx = at.x();
        float my = at.y();
        if (WorldMapLayout.overMode(mx, my, mapModeDropdownOpen)
                || layout().close().contains(mx, my)) {
            return true;
        }
        var layout = layout();
        if (layout.toggle().contains(at)) return true;
        if (layout.insights().contains(at)) {
            if (displayMode == MapDisplayMode.INGREDIENTS) ingredientMode.scrollInsights(mapFrame(mx, my), scrollY);
            return true;
        }
        if (layout.showFilters()) {
            var frame = mapFrame(mx, my);
            boolean consumed = switch (displayMode) {
                case WORLD_EVENTS -> eventMode.scroll(frame, scrollY);
                case INGREDIENTS -> ingredientMode.scroll(frame, scrollY);
                case GATHERING -> gatheringMode.scroll(frame, scrollY);
            };
            if (consumed) return true;
        }
        float screenWidth = uiScreenWidth();
        float screenHeight = uiScreenHeight();
        MapViewport viewport = mapViewport(screenWidth, screenHeight);
        if (!viewport.isInsideScreen(mx, my)) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        double factor = scrollY > 0 ? MapViewport.SCROLL_ZOOM_FACTOR : 1 / MapViewport.SCROLL_ZOOM_FACTOR;
        MapViewport zoomed = viewport.zoomAt(mx, my, factor);
        centerX = zoomed.centerX();
        centerZ = zoomed.centerZ();
        pixelsPerBlock = zoomed.pixelsPerBlock();
        return true;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent keyEvent) {
        int keyCode = keyEvent.key();
        if (mapModeDropdownOpen && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            mapModeDropdownOpen = false;
            return true;
        }
        if (displayMode == MapDisplayMode.WORLD_EVENTS && eventMode.keyPressed(keyCode)) return true;
        if (displayMode == MapDisplayMode.GATHERING && gatheringMode.keyPressed(keyCode)) return true;
        return super.keyPressed(keyEvent);
    }

    @Override
    public boolean charTyped(@NotNull CharacterEvent characterEvent) {
        String typedText = searchText(characterEvent);
        if (displayMode == MapDisplayMode.WORLD_EVENTS && eventMode.charTyped(typedText)) return true;
        if (displayMode == MapDisplayMode.GATHERING && gatheringMode.charTyped(typedText)) return true;
        return super.charTyped(characterEvent);
    }

    private static float uiScreenWidth() {
        return MinecraftUiRenderer.screenWidth();
    }

    private static float uiScreenHeight() {
        return MinecraftUiRenderer.screenHeight();
    }

    private static String searchText(CharacterEvent characterEvent) {
        String typedText = TextInputHelper.getTypedText(characterEvent);
        return typedText == null ? null : typedText.toUpperCase(Locale.ROOT);
    }

    private void setDisplayMode(MapDisplayMode mode) {
        if (mode == null || mode == displayMode) {
            return;
        }
        eventMode.deactivate();
        ingredientMode.deactivate();
        displayMode = mode;
        mapSettings.setDisplayMode(mode);
        draggingMap = false;
        gatheringMode.deactivate();
        closeSearchDropdowns();
        if (mode == MapDisplayMode.WORLD_EVENTS) {
            SeqClient.worldEventManager.requestMapRefresh();
            eventMode.refresh();
        }
    }

    private void closeSearchDropdowns() {
        gatheringMode.closeSearchDropdowns();
        eventMode.closeSearch();
    }

    private WorldMapLayout layout() {
        return WorldMapLayout.fit(uiScreenWidth(), uiScreenHeight(), wideInsights, compactInsights);
    }

    private MapViewport mapViewport(float screenWidth, float screenHeight) {
        var map = WorldMapLayout.fit(screenWidth, screenHeight, wideInsights, compactInsights).map();
        return new MapViewport(centerX, centerZ, pixelsPerBlock, map.x(), map.y(), map.width(), map.height());
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private WorldMapFrame mapFrame(float mouseX, float mouseY) {
        return new WorldMapFrame(uiScreenWidth(), uiScreenHeight(), mouseX, mouseY,
                mapViewport(uiScreenWidth(), uiScreenHeight()), draggingMap);
    }
}
