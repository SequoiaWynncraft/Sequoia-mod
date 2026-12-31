package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.WorldMapUi.*;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.map.ClusterScoreMode;
import com.seqwawa.seq.map.GatheringAnalysisScope;
import com.seqwawa.seq.map.GatheringClusterCache;
import com.seqwawa.seq.map.GatheringMapImageService;
import com.seqwawa.seq.map.GatheringNode;
import com.seqwawa.seq.map.GatheringNodeCluster;
import com.seqwawa.seq.map.GatheringNodeService;
import com.seqwawa.seq.map.GatheringNodeSource;
import com.seqwawa.seq.map.GatheringProfession;
import com.seqwawa.seq.map.GatheringTotemHitTester;
import com.seqwawa.seq.map.GatheringTotemSearchTarget;
import com.seqwawa.seq.map.GatheringTotemSolver.Placement;
import com.seqwawa.seq.map.GatheringTotemSolver.Position;
import com.seqwawa.seq.map.GatheringTotemSolver;
import com.seqwawa.seq.map.GuildTerritory;
import com.seqwawa.seq.map.GuildTerritoryIndex;
import com.seqwawa.seq.map.GuildTerritoryService;
import com.seqwawa.seq.map.MapBounds;
import com.seqwawa.seq.map.MapViewport;
import com.seqwawa.seq.map.WorldMapSettings;
import com.seqwawa.seq.map.WorldMapSidebarPanel;
import com.seqwawa.seq.ui.GatheringSearch.Field;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.awt.Color;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;

final class GatheringMapMode {
    private static final float INSIGHTS_SIDEBAR_WIDTH = WorldMapLayout.INSIGHTS_WIDTH;
    private static final float BUTTON_HEIGHT = UiKit.CONTROL_HEIGHT;
    private static final float PANEL_HEADER_HEIGHT = MapSidebar.PANEL_HEADER_HEIGHT;
    private static final float SPLIT_CONTROL_GAP = MapSidebar.GAP;
    private static final float CLUSTER_DETAIL_HEIGHT = 62;
    private static final float NODE_DETAIL_HEIGHT = 44;
    private static final float TERRITORY_DETAIL_HEIGHT = 62;
    private static final float SPOT_HEIGHT = 23;
    private static final List<GatheringProfession> PROFESSIONS = List.of(
            GatheringProfession.WOODCUTTING, GatheringProfession.MINING,
            GatheringProfession.FARMING, GatheringProfession.FISHING);

    private static final double MIN_PIXELS_PER_BLOCK = MapViewport.MIN_PIXELS_PER_BLOCK;
    private static final double MAX_PIXELS_PER_BLOCK = MapViewport.MAX_PIXELS_PER_BLOCK;
    private static final double TWO_PI = Math.PI * 2.0;
    private static final double NODE_DETAIL_PIXELS_PER_BLOCK = 0.42;
    private static final double CLUSTER_BADGE_PIXELS_PER_BLOCK = 0.65;
    private static final double TERRITORY_FOCUS_MAX_PIXELS_PER_BLOCK = 1.25;

    private static final int SIDEBAR_CLUSTER_LIMIT = 5;
    private final Function<GatheringNodeSource, List<GatheringNode>> nodes;
    private final Function<GatheringNodeSource, String> nodeStatus;
    private final Consumer<GatheringNodeSource> refreshNodes;
    private GatheringNodeSource cachedNodeSource;
    private final GuildTerritoryService territoryService = GuildTerritoryService.getInstance();
    private GatheringTotemSession.Request cachedTotemRequest;
    private final GatheringTotemPanel totemPanel;
    private final GatheringClusterCache clusterCache;
    private final EnumMap<GatheringProfession, Boolean> professionToggles = new EnumMap<>(GatheringProfession.class);
    private GatheringSearch search;
    private final Set<String> selectedResourceFilters = new TreeSet<>();
    private GatheringNode hoveredNode;
    private GatheringNode selectedNode;
    private GatheringNodeCluster hoveredCluster;
    private GatheringNodeCluster selectedCluster;
    private GuildTerritoryIndex territoryIndex = GuildTerritoryIndex.EMPTY;
    private GuildTerritory hoveredTerritory;
    private GuildTerritory selectedTerritory;
    private boolean showClusters = true;
    private boolean showTerritories;
    private boolean showTerritoryNames;
    private boolean showDebugInfo;
    private ClusterScoreMode clusterScoreMode = ClusterScoreMode.FOUR_TICK;
    private GatheringAnalysisScope gatheringAnalysisScope = GatheringAnalysisScope.ALL;
    private List<GatheringNode> cachedSourceNodes = List.of();
    private List<GatheringNode> cachedFilteredNodes = List.of();
    private List<GatheringNodeCluster> cachedClusters = List.of();
    private Placement hoveredGatheringTotemPlacement;
    private Map<String, Integer> cachedTerritoryNodeCounts = Map.of();
    private int selectedTerritoryMatchingNodeCount;
    private List<String> cachedResourceOptions = List.of();
    private String cachedClusterKey = "";
    private long cachedSettingsVersion = -1;
    private long gatheringAnalysisVersion;
    private CompletableFuture<GatheringClusterCache.Result> analysis;
    private boolean analysisFailed;

    interface Actions {
        void center(double x, double z, double scale);
        void startDragging(Runnable onClick);
        void copy(String coordinates);
        void renderPlayer(UiCanvas canvas, MapViewport viewport);
    }
    private final GatheringClusterLayer clusterLayer = new GatheringClusterLayer();
    private final Actions actions;
    private final WorldMapSettings mapSettings;
    private final MapSidebar sidebar = new MapSidebar();
    private WorldMapFrame frame;
    GatheringMapMode(WorldMapSettings settings, Actions actions) {
        this(settings, actions, GatheringNodeService.getInstance()::nodes,
                GatheringNodeService.getInstance()::status, GatheringNodeService.getInstance()::requestRefresh,
                GatheringClusterCache.getInstance());
    }

    GatheringMapMode(WorldMapSettings settings, Actions actions, Function<GatheringNodeSource, List<GatheringNode>> nodes,
            Function<GatheringNodeSource, String> nodeStatus, Consumer<GatheringNodeSource> refreshNodes,
            GatheringClusterCache clusterCache) {
        this.clusterCache = clusterCache;
        this.nodes = nodes;
        this.nodeStatus = nodeStatus;
        this.refreshNodes = refreshNodes;
        this.mapSettings = settings; this.actions = actions;
        this.cachedNodeSource = settings.gatheringNodeSource();
        this.totemPanel = new GatheringTotemPanel(mapSettings,
            new GatheringTotemSession(request -> CompletableFuture.supplyAsync(() -> GatheringTotemSolver.solveAll(
                    request.nodes(), request.resources(), request.territory(), request.clusterNodes())),
                    java.time.Clock.systemUTC(), exception -> SeqClient.LOGGER.warn(
                            "[GatheringMap] Gathering totem optimization failed.", exception)));

        professionToggles.putAll(mapSettings.professionToggles());
        selectedResourceFilters.addAll(mapSettings.resourceFilters());
        showClusters = mapSettings.showClusters();
        showTerritories = mapSettings.showTerritories();
        showTerritoryNames = mapSettings.showTerritoryNames();
        showDebugInfo = mapSettings.showDebugInfo();
        clusterScoreMode = mapSettings.clusterScoreMode();
        gatheringAnalysisScope = mapSettings.gatheringAnalysisScope();
        territoryService.loadBundledTerritories();
        territoryIndex = territoryService.index();
        restoreSelectedTerritory();

    }
    void refresh(WorldMapFrame frame) {
        this.frame = frame;
        GatheringNodeSource source = mapSettings.gatheringNodeSource();
        if (source != cachedNodeSource) {
            cachedNodeSource = source;
            selectedNode = null;
            selectedCluster = null;
            clearHover();
            hoveredGatheringTotemPlacement = null;
            cachedTotemRequest = null;
            totemPanel.reset();
            cachedClusterKey = "";
        }
        refreshNodes.accept(source);
        showDebugInfo = mapSettings.showDebugInfo();
        refreshClusterAnalysisIfNeeded();
        if (analysis == null && !analysisFailed) refreshGatheringTotemPlacement();
    }
    void clearHover() { hoveredNode = null; hoveredCluster = null; hoveredTerritory = null; }
    void deactivate() { sidebar.reset(); selectedNode = null; selectedCluster = null; clearHover(); closeSearchDropdowns(); }
    void close() {
        analysis = null;
        cachedClusterKey = "";
        totemPanel.reset();
        hoveredGatheringTotemPlacement = null;
    }
    void closeSearchDropdowns() { search = null; }
    void renderInsights(UiCanvas canvas, WorldMapFrame frame, float x) { this.frame = frame; renderGatheringInsights(canvas, x, insightsLayout()); }
    private void drawButton(UiCanvas canvas, float x, float y, float w, float h, String label, boolean active) { MapSidebar.button(canvas, x, y, w, h, label, active, frame); }
    private static double clamp(double value, double min, double max) { return Math.max(min, Math.min(value, max)); }
    private String displayMapImageSource() {
        return switch (GatheringMapImageService.getInstance().imageSource()) {
            case NONE -> "none";
            case CACHED_TILES -> "cached tiles";
            case CACHED_HQ -> "cached HQ";
        };
    }

    private void renderNodes(UiCanvas canvas, MapViewport viewport, List<GatheringNode> nodes) {
        hoveredNode = null;
        float bestHoverDistance = 10f;
        boolean allowHover = !frame.dragging() && viewport.isInsideScreen(frame.mouseX(), frame.mouseY());
        MapBounds visibleBounds = viewport.visibleBounds();
        canvas.scissor(viewport.screenX(), viewport.screenY(), viewport.screenWidth(), viewport.screenHeight());
        for (GatheringNode node : nodes) {
            if (!visibleBounds.contains(node.x(), node.z())) {
                continue;
            }
            float x = viewport.worldToScreenX(node.x());
            float y = viewport.worldToScreenZ(node.z());
            float radius = (float) Math.max(1.5, Math.min(4.0, frame.viewport().pixelsPerBlock() * 12.0));
            float distance = allowHover ? (float) markerDistance(frame.mouseX() - x, frame.mouseY() - y) : Float.MAX_VALUE;
            boolean hovered = allowHover && distance <= Math.max(8, radius + 3);
            if (hovered && distance < bestHoverDistance) {
                bestHoverDistance = distance;
                hoveredNode = node;
            }
            boolean selected = selectedNode == node || (selectedCluster != null && selectedCluster.nodes().contains(node));
            Color color = selected ? color(MAP_PLAYER) : node.profession().color();
            drawSquareMarker(canvas, x, y, selected || hovered ? Math.min(radius + 1.8f, 5.6f) : radius,
                    color(BACKGROUND_MODAL_OVERLAY));
            drawSquareMarker(canvas, x, y, radius, color);
        }
        canvas.resetScissor();

    }

    private void renderGatheringTotemPlacements(UiCanvas canvas, MapViewport viewport) {
        if (!totemPanel.enabled() || totemPanel.placements().isEmpty()) {
            hoveredGatheringTotemPlacement = null;
            return;
        }
        List<Placement> visiblePlacements = visibleGatheringTotemPlacements();
        hoveredGatheringTotemPlacement = !frame.dragging() && viewport.isInsideScreen(frame.mouseX(), frame.mouseY())
                ? gatheringTotemPlacementAt(
                        visiblePlacements,
                        viewport,
                        frame.mouseX(),
                        frame.mouseY())
                : null;
        for (Placement placement : visiblePlacements) {
            if (placement != totemPanel.selected()) {
                renderGatheringTotemPlacement(
                        canvas,
                        viewport,
                        placement,
                        false,
                        placement == hoveredGatheringTotemPlacement);
            }
        }
        if (totemPanel.selected() != null) {
            renderGatheringTotemPlacement(
                    canvas,
                    viewport,
                    totemPanel.selected(),
                    true,
                    totemPanel.selected() == hoveredGatheringTotemPlacement);
        }
    }

    private void renderGatheringTotemPlacement(
            UiCanvas canvas,
            MapViewport viewport,
            Placement placement,
            boolean selected,
            boolean hovered) {
        List<Position> hull = placement.validCenterHull();
        if (hull.isEmpty()) {
            return;
        }
        List<UiCanvas.Point> screenHull = hull.stream()
                .map(position -> new UiCanvas.Point(
                        viewport.worldToScreenX(position.x()),
                        viewport.worldToScreenZ(position.z())))
                .toList();

        canvas.scissor(viewport.screenX(), viewport.screenY(), viewport.screenWidth(), viewport.screenHeight());
        float x = viewport.worldToScreenX(placement.x());
        float z = viewport.worldToScreenZ(placement.z());
        if (selected && totemPanel.layerEnabled(1)) {
            drawCircleOutline(
                    canvas,
                    x,
                    z,
                    (float) (GatheringTotemSolver.TOTEM_RADIUS * viewport.pixelsPerBlock()),
                    hovered ? 2.4f : 1.8f,
                    color(MAP_TOTEM_RANGE));
        }
        if (selected && totemPanel.layerEnabled(2)) {
            drawDashedCircle(
                    canvas,
                    x,
                    z,
                    (float) (GatheringTotemSolver.EFFECTIVE_NODE_RADIUS * viewport.pixelsPerBlock()),
                    color(MAP_TOTEM_REACH));
        }

        if (totemPanel.layerEnabled(0)) {
            Color hullColor = selected ? color(MAP_TOTEM) : color(MAP_TOTEM_MUTED);
            if (screenHull.size() == 1) {
                drawSquareMarker(canvas, screenHull.getFirst().x(), screenHull.getFirst().y(), hovered ? 7 : 5, hullColor);
            } else {
                boolean closed = screenHull.size() > 2;
                Color fill = selected && closed
                        ? color(MAP_TOTEM)
                        : null;
                canvas.fillAndStrokePolygon(
                        screenHull,
                        fill,
                        hullColor,
                        selected ? (hovered ? 2.8f : 2) : (hovered ? 2 : 1.2f),
                        closed);
            }
        }

        if (selected && totemPanel.layerEnabled(3)) {
            for (GatheringNode node : placement.coveredNodes()) {
                if (!viewport.visibleBounds().contains(node.x(), node.z())) {
                    continue;
                }
                drawSquareMarker(
                        canvas,
                        viewport.worldToScreenX(node.x()),
                        viewport.worldToScreenZ(node.z()),
                        2.5f,
                        color(MAP_TOTEM));
            }
        }
        drawTotemMarker(canvas, x, z, selected || hovered ? 22 : 18,
                selected ? color(MAP_PLAYER) : color(MAP_TOTEM_MUTED), selected || hovered);
        canvas.resetScissor();
    }

    private static void drawDashedCircle(UiCanvas canvas, float x, float y, float radius, Color color) {
        int segments = 48;
        canvas.beginPath();
        for (int segment = 0; segment < segments; segment += 2) {
            double startAngle = TWO_PI * segment / segments;
            double endAngle = TWO_PI * (segment + 1) / segments;
            canvas.moveTo(
                    x + (float) Math.cos(startAngle) * radius,
                    y + (float) Math.sin(startAngle) * radius);
            canvas.lineTo(
                    x + (float) Math.cos(endAngle) * radius,
                    y + (float) Math.sin(endAngle) * radius);
        }
        canvas.strokePath(1.5f, color);
    }

    private List<Placement> visibleGatheringTotemPlacements() {
        if (totemPanel.layerEnabled(4) || totemPanel.selected() == null) {
            return totemPanel.placements();
        }
        return List.of(totemPanel.selected());
    }

    void renderSidebar(UiCanvas canvas, WorldMapFrame frame, String centerLabel) {
        this.frame = frame;
        SidebarLayout layout = sidebarLayout();
        int spots = sidebarSpots();
        float end = layout.endY() + (spots > 0 ? 30 + spots * SPOT_HEIGHT : 0);
        UiBounds pin = pinBounds();
        sidebar.contentHeight(end + (pin == null ? 0 : pin.height()) + PADDING, frame.height());
        sidebar.beginPanel(canvas, frame, centerLabel);
        if (pin != null) canvas.scissor(PADDING, MapSidebar.PANEL_TOP, pin.width(), pin.y() - MapSidebar.PANEL_TOP);
        sidebar.panelHeader(canvas, sidebar.y(layout.filtersPanelY()), "Filters",
                layout.resourceInputY() < 0 ? selectedResourceLabel() : "Ctrl+F",
                WorldMapSidebarPanel.RESOURCE_FILTERS, frame, mapSettings);
        if (layout.resourceInputY() >= 0) {
            renderSearch(canvas, Field.RESOURCE, sidebar.y(layout.resourceInputY()), selectedResourceLabel());
            for (int i = 0; i < PROFESSIONS.size(); i++) {
                GatheringProfession profession = PROFESSIONS.get(i);
                boolean active = professionToggles.getOrDefault(profession, true);
                UiBounds box = professionBox(i, sidebar.y(layout.professionStartY()));
                if (box.contains(frame.mouseX(), frame.mouseY())) UiKit.surface(canvas, box, color(BACKGROUND_HIGHLIGHT));
                float x = box.x() + 9;
                drawSquareMarker(canvas, x, box.centerY(), 5, active ? profession.color() : color(MAP_BORDER));
                if (active) UiKit.icon(canvas, UiKit.Icon.CHECK, x, box.centerY(), 8, UiKit.contrast(profession.color()));
                else drawSquareMarker(canvas, x, box.centerY(), 4, color(MAP_HEADER));
                drawFittedText(canvas, x + 11, box.centerY(), 11, displayProfession(profession),
                        color(active ? MAP_TEXT : MAP_SUBTEXT), box.width() - 21, TextAlignment.LEFT);
            }
        }
        renderSearch(canvas, Field.TERRITORY, sidebar.y(layout.territoryInputY()),
                selectedTerritory == null ? "Find a territory" : selectedTerritory.name());
        sidebar.panelHeader(canvas, sidebar.y(layout.analysisPanelY()), "Map options",
                gatheringAnalysisScope == GatheringAnalysisScope.ALL ? "" : gatheringAnalysisScope.label(),
                WorldMapSidebarPanel.GATHERING_ANALYSIS, frame, mapSettings);
        if (layout.sourceY() >= 0) {
            drawScopeControl(canvas, sidebar.y(layout.scopeY()));
            renderTerritoryToggles(canvas, sidebar.y(layout.territoryToggleY()));
            renderGatheringAnalysisToggles(canvas, sidebar.y(layout.clustersY()));
            float sourceY = sidebar.y(layout.sourceY());
            drawInsightRow(canvas, PADDING, sourceY - 13, SIDEBAR_WIDTH - 2 * PADDING, "Node source", nodeStatus.apply(cachedNodeSource));
            drawButton(canvas, PADDING, sourceY, MapSidebar.COLUMN_WIDTH, BUTTON_HEIGHT,
                    GatheringNodeSource.STATIC.label(), cachedNodeSource == GatheringNodeSource.STATIC);
            drawButton(canvas, MapSidebar.SECOND_COLUMN, sourceY, MapSidebar.COLUMN_WIDTH, BUTTON_HEIGHT,
                    GatheringNodeSource.WYNN_API.label(), cachedNodeSource == GatheringNodeSource.WYNN_API);
        }
        sidebar.panelHeader(canvas, sidebar.y(layout.totemPanelY()), "Totem solver", "",
                WorldMapSidebarPanel.TOTEM_SOLVER, frame, mapSettings);
        if (totemPanel.enabled()) {
            totemPanel.render(canvas, totemSolverLayout(layout.totemPanelY()).shifted(-sidebar.scroll()),
                    frame.mouseX(), frame.mouseY(), gatheringTotemScopeSummary(), selectedResourceLabel(), selectedCluster != null);
        }
        renderSpots(canvas, PADDING, sidebar.y(layout.endY()), SIDEBAR_WIDTH - 2 * PADDING, spots);
        if (search != null) search.render(canvas, popup(layout), frame, this::selected);
        canvas.resetScissor();
        sidebar.renderScrollbar(canvas, frame.height());
        if (pin != null) {
            UiKit.surface(canvas, pin, color(pin.contains(frame.mouseX(), frame.mouseY()) ? BACKGROUND_HIGHLIGHT : MAP_HEADER));
            String name = selectedNode != null ? selectedNode.resource() : selectedCluster.resource();
            String coords = selectedNode != null ? nodeCoords(selectedNode) : clusterCoords(selectedCluster);
            drawFittedText(canvas, pin.x() + 6, pin.centerY(), 11, displayEnumValue(name), color(MAP_TITLE), 84, TextAlignment.LEFT);
            drawFittedText(canvas, pin.right() - 6, pin.centerY(), 11, coords, color(MAP_TEXT), pin.width() - 102, TextAlignment.RIGHT);
        }
    }

    private static UiBounds professionBox(int index, float y) {
        return new UiBounds(PADDING + (index % 2) * (MapSidebar.COLUMN_WIDTH + MapSidebar.GAP),
                y + (index / 2) * BUTTON_HEIGHT, MapSidebar.COLUMN_WIDTH, BUTTON_HEIGHT);
    }

    private boolean canClear(Field field) {
        return field == Field.TERRITORY ? selectedTerritory != null
                : !selectedResourceFilters.isEmpty() || professionToggles.containsValue(false);
    }

    private static UiBounds clearBox(float y) {
        return new UiBounds(SIDEBAR_WIDTH - PADDING - BUTTON_HEIGHT, y, BUTTON_HEIGHT, BUTTON_HEIGHT);
    }

    private void renderSearch(UiCanvas canvas, Field field, float y, String value) {
        boolean open = search != null && search.field == field;
        UiBounds box = MapSidebar.searchBounds(y);
        if (canClear(field)) {
            UiBounds clear = clearBox(y);
            boolean hovered = clear.contains(frame.mouseX(), frame.mouseY());
            if (hovered) UiKit.surface(canvas, clear, color(BACKGROUND_HIGHLIGHT));
            UiKit.icon(canvas, UiKit.Icon.CLOSE, clear.centerX(), clear.centerY(), 10, color(hovered ? MAP_TITLE : MAP_TEXT));
            box = new UiBounds(box.x(), y, clear.x() - MapSidebar.GAP - box.x(), box.height());
        }
        MapSidebar.searchInput(canvas, box, open, open, open ? search.query() : "", value, frame);
    }

    private void renderGatheringInsights(UiCanvas canvas, float x, InsightsLayout layout) {
        float contentX = x + PADDING;
        float contentWidth = INSIGHTS_SIDEBAR_WIDTH - PADDING * 2;
        if (layout.node() != null) {
            var node = layout.node();
            renderTarget(canvas, contentX, layout.entityY(), contentWidth, node.resource(), node.profession(), nodeCoords(node));
        } else if (layout.cluster() != null) {
            renderClusterDetail(canvas, contentX, layout.entityY(), contentWidth, layout.cluster());
        }
        if (selectedTerritory != null) {
            renderSelectedTerritoryDetail(canvas, contentX, layout.territoryY(), contentWidth, selectedTerritory);
        }
        drawInsightRow(canvas, contentX, layout.overviewY(), contentWidth, cachedFilteredNodes.size() + " nodes",
                cachedClusters.size() + " clusters");
        float overviewRowY = layout.overviewY() + 16;
        if (showDebugInfo) {
            drawInsightRow(canvas, contentX, overviewRowY, contentWidth, "Map source", displayMapImageSource());
            drawInsightRow(canvas, contentX, overviewRowY + 16, contentWidth, "HQ status", GatheringMapImageService.getInstance().hqStatus());
            overviewRowY += 32;
        }
        if (totemPanel.enabled()) {
            String coverage = totemPanel.pending()
                    ? "Optimizing..."
                    : totemPanel.selected() == null
                            ? "No eligible nodes"
                            : totemPanel.selected().nodeCount()
                                    + (totemPanel.selected().clusterFocused() ? " nodes (cluster)" : " nodes")
                                    + (totemPanel.placements().size() > 1
                                            ? " · " + totemPanel.placements().size() + " spots"
                                            : "");
            String expectedYield = totemPanel.selected() == null
                    ? "-"
                    : String.format(Locale.ROOT, "%.1f items", totemPanel.selected().expectedItemsPerGather());
            String placementCoordinates = totemPanel.selected() == null
                    ? "-"
                    : Math.round(totemPanel.selected().x()) + " " + Math.round(totemPanel.selected().z());
            drawInsightRow(canvas, contentX, overviewRowY, contentWidth, "Totem (52 reach)", coverage);
            drawInsightRow(canvas, contentX, overviewRowY + 16, contentWidth, "Expected (30% double)", expectedYield);
            drawInsightRow(canvas, contentX, overviewRowY + 32, contentWidth, "Placement X Z", placementCoordinates);
        }

        renderSpots(canvas, contentX, layout.topClustersY(), contentWidth, insightSpots(layout.topClustersY()));
    }

    private UiBounds pinBounds() {
        if (search != null || (selectedNode == null && selectedCluster == null) || frame.hasInsights()
                || frame.height() < MapSidebar.PANEL_TOP + PADDING + BUTTON_HEIGHT * 4) return null;
        return new UiBounds(PADDING, frame.height() - PADDING - BUTTON_HEIGHT, SIDEBAR_WIDTH - 2 * PADDING, BUTTON_HEIGHT);
    }

    private int sidebarSpots() {
        if (frame.hasInsights() || totemPanel.enabled()
                || panelExpanded(WorldMapSidebarPanel.GATHERING_ANALYSIS)) return 0;
        return showClusters ? Math.min(SIDEBAR_CLUSTER_LIMIT, cachedClusters.size()) : 0;
    }

    private int insightSpots(float top) {
        int fit = Math.max(0, (int) ((frame.height() - PADDING - top - 30) / SPOT_HEIGHT));
        return showClusters ? Math.min(fit, Math.min(SIDEBAR_CLUSTER_LIMIT, cachedClusters.size())) : 0;
    }

    private void renderSpots(UiCanvas canvas, float x, float y, float width, int count) {
        if (count == 0) return;
        UiKit.rule(canvas, x, y + 2, width);
        drawInsightsSectionTitle(canvas, x + 3, y + 18, "Top spots");
        drawText(canvas, x + width - 54, y + 18, 10, "Nodes", color(MAP_SUBTEXT), TextAlignment.RIGHT);
        drawText(canvas, x + width - 4, y + 18, 10, "Score", color(MAP_SUBTEXT), TextAlignment.RIGHT);
        for (int i = 0; i < count; i++) {
            var cluster = cachedClusters.get(i);
            var row = new UiBounds(x, y + 30 + i * SPOT_HEIGHT, width, SPOT_HEIGHT);
            boolean active = cluster == selectedCluster;
            boolean hovered = search == null && row.contains(frame.mouseX(), frame.mouseY());
            if (active || hovered) UiKit.surface(canvas, row, color(BACKGROUND_HIGHLIGHT));
            float cy = row.centerY();
            drawSquareMarker(canvas, x + 8, cy, 3, cluster.profession().color());
            drawFittedText(canvas, x + 18, cy, 11, selectedResourceFilters.size() == 1
                    ? clusterCoords(cluster) : displayEnumValue(cluster.resource()), color(active ? MAP_TITLE : MAP_TEXT),
                    width - 112, TextAlignment.LEFT);
            drawText(canvas, row.right() - 54, cy, 11, Integer.toString(cluster.nodeCount()), color(MAP_SUBTEXT), TextAlignment.RIGHT);
            drawText(canvas, row.right() - 4, cy, 11, cluster.score() + "%", color(MAP_TITLE), TextAlignment.RIGHT);
        }
    }

    private void renderClusterDetail(UiCanvas canvas, float x, float y, float width, GatheringNodeCluster cluster) {
        renderTarget(canvas, x, y, width, cluster.resource(), cluster.profession(), clusterCoords(cluster));
        drawFittedText(canvas, x, y + 49, 11, cluster.nodeCount() + " nodes   " + Math.round(cluster.averageSpacing())
                + "m apart   " + cluster.score() + "%", color(MAP_SUBTEXT), width, TextAlignment.LEFT);
    }

    private void renderTarget(UiCanvas canvas, float x, float y, float width, String resource, GatheringProfession profession, String coords) {
        drawSquareMarker(canvas, x + 5, y + 10, 4, profession.color());
        drawFittedText(canvas, x + 16, y + 10, 14, displayEnumValue(resource), color(MAP_TITLE), width - 16, TextAlignment.LEFT);
        drawFittedText(canvas, x, y + 30, 12, coords, color(MAP_TEXT), width, TextAlignment.LEFT);
        drawFittedText(canvas, x + width, y + 30, 10, displayProfession(profession), color(MAP_SUBTEXT), width * .4f, TextAlignment.RIGHT);
    }

    private boolean panelExpanded(WorldMapSidebarPanel panel) {
        return mapSettings.sidebarPanelExpanded(panel);
    }

    private void togglePanel(WorldMapSidebarPanel panel) {
        if (panel == WorldMapSidebarPanel.TOTEM_SOLVER) {
            totemPanel.setEnabled(!totemPanel.enabled());
            totemPanel.reset();
            hoveredGatheringTotemPlacement = null;
            return;
        }
        mapSettings.setSidebarPanelExpanded(panel, !panelExpanded(panel));
    }

    private void renderTerritoryToggles(UiCanvas canvas, float y) {
        float fullWidth = SIDEBAR_WIDTH - PADDING * 2;
        if (!showTerritories) {
            drawButton(canvas, PADDING, y, fullWidth, BUTTON_HEIGHT, "Show borders", false);
            return;
        }
        float splitWidth = (fullWidth - SPLIT_CONTROL_GAP) / 2f;
        drawButton(canvas, PADDING, y, splitWidth, BUTTON_HEIGHT, "Borders", true);
        drawButton(
                canvas,
                PADDING + splitWidth + SPLIT_CONTROL_GAP,
                y,
                splitWidth,
                BUTTON_HEIGHT,
                "Names",
                showTerritoryNames);
    }

    private void renderGatheringAnalysisToggles(UiCanvas canvas, float y) {
        float fullWidth = SIDEBAR_WIDTH - PADDING * 2;
        if (!showClusters) {
            drawButton(canvas, PADDING, y, fullWidth, BUTTON_HEIGHT, "Show clusters", false);
            return;
        }
        float splitWidth = (fullWidth - SPLIT_CONTROL_GAP) / 2f;
        drawButton(canvas, PADDING, y, splitWidth, BUTTON_HEIGHT, "Clusters", true);
        drawButton(
                canvas,
                PADDING + splitWidth + SPLIT_CONTROL_GAP,
                y,
                splitWidth,
                BUTTON_HEIGHT,
                clusterScoreMode.label(),
                true);
    }

    private String gatheringTotemScopeSummary() {
        if (gatheringAnalysisScope == GatheringAnalysisScope.SELECTED_TERRITORY && selectedTerritory != null) {
            return selectedTerritory.name();
        }
        return gatheringAnalysisScope.label();
    }

    private void centerOnGatheringTotemPlacement() {
        if (totemPanel.selected() == null) {
            return;
        }
        double minX = totemPanel.selected().x() - GatheringTotemSolver.EFFECTIVE_NODE_RADIUS;
        double maxX = totemPanel.selected().x() + GatheringTotemSolver.EFFECTIVE_NODE_RADIUS;
        double minZ = totemPanel.selected().z() - GatheringTotemSolver.EFFECTIVE_NODE_RADIUS;
        double maxZ = totemPanel.selected().z() + GatheringTotemSolver.EFFECTIVE_NODE_RADIUS;
        for (Position position : totemPanel.selected().validCenterHull()) {
            minX = Math.min(minX, position.x());
            maxX = Math.max(maxX, position.x());
            minZ = Math.min(minZ, position.z());
            maxZ = Math.max(maxZ, position.z());
        }

        double availableWidth = Math.max(1, frame.viewport().screenWidth() - 48);
        double availableHeight = Math.max(1, frame.height() - 48);
        actions.center((minX + maxX) / 2.0, (minZ + maxZ) / 2.0, clamp(Math.min(availableWidth / Math.max(1, maxX - minX), availableHeight / Math.max(1, maxZ - minZ)), MIN_PIXELS_PER_BLOCK, MAX_PIXELS_PER_BLOCK));
    }

    private void drawScopeControl(UiCanvas canvas, float y) {
        float width = SIDEBAR_WIDTH - PADDING * 2;
        float segmentWidth = width / GatheringAnalysisScope.values().length;
        for (int index = 0; index < GatheringAnalysisScope.values().length; index++) {
            GatheringAnalysisScope scope = GatheringAnalysisScope.values()[index];
            float x = PADDING + index * segmentWidth;
            boolean enabled = scope != GatheringAnalysisScope.SELECTED_TERRITORY || selectedTerritory != null;
            boolean active = gatheringAnalysisScope == scope;
            var box = new UiBounds(x, y, segmentWidth, BUTTON_HEIGHT);
            UiKit.mapAction(canvas, box.inset(1, 0), scope.label(), box.contains(frame.mouseX(), frame.mouseY()), active, enabled);
        }
    }

    private void renderSelectedTerritoryDetail(
            UiCanvas canvas,
            float x,
            float y,
            float width,
            GuildTerritory territory) {
        UiKit.panel(canvas, new UiBounds(x, y, width, TERRITORY_DETAIL_HEIGHT), color(MAP_HEADER), color(MAP_SELECTED_TERRITORY));
        float detailWidth = width - 16;
        int totalNodes = cachedTerritoryNodeCounts.getOrDefault(territory.name(), 0);
        int matchingNodes = selectedTerritoryMatchingNodeCount;
        drawFittedText(canvas, x + 8, y + 17, 14, territory.name(), color(MAP_TEXT), detailWidth, TextAlignment.LEFT);
        drawFittedText(canvas, x + 8, y + 33, 11, matchingNodes + " of " + totalNodes + " nodes", color(MAP_SUBTEXT), detailWidth, TextAlignment.LEFT);
        drawFittedText(canvas, x + 8, y + 50, 10, territoryBoundsLabel(territory), color(MAP_SUBTEXT), detailWidth, TextAlignment.LEFT);
    }

    boolean copyHoveredCoordinates(WorldMapFrame frame, float insightsX) {
        this.frame = frame;
        float mx = frame.mouseX(), my = frame.mouseY();
        MapViewport viewport = frame.viewport();
        UiBounds pin = pinBounds();
        if (pin != null && pin.contains(mx, my)) {
            actions.copy(selectedNode != null ? nodeCoords(selectedNode) : clusterCoords(selectedCluster));
            return true;
        }
        InsightsLayout insights = insightsLayout();
        if (totemPanel.enabled() && totemPanel.selected() != null) {
            float totemRowsY = insights.overviewY() + 8 + (showDebugInfo ? 32 : 0);
            if (frame.hasInsights()
                    && new UiBounds(insightsX + PADDING, totemRowsY, INSIGHTS_SIDEBAR_WIDTH - PADDING * 2, 48)
                            .contains(mx, my)) {
                actions.copy(totemCoords(totemPanel.selected()));
                return true;
            }
            Placement clickedPlacement = viewport.isInsideScreen(mx, my)
                    ? gatheringTotemPlacementAt(visibleGatheringTotemPlacements(), viewport, mx, my)
                    : null;
            if (clickedPlacement != null) {
                actions.copy(totemCoords(clickedPlacement));
                return true;
            }
        }
        GatheringNodeCluster clusterDetail = insights.cluster();
        GatheringNode detail = insights.node();
        float detailY = insights.entityY();
        float detailX = insightsX + PADDING;
        float detailWidth = INSIGHTS_SIDEBAR_WIDTH - PADDING * 2;
        if (frame.hasInsights()
                && clusterDetail != null
                && new UiBounds(detailX, detailY, detailWidth, CLUSTER_DETAIL_HEIGHT).contains(mx, my)) {
            actions.copy(clusterCoords(clusterDetail));
            return true;
        }
        if (frame.hasInsights()
                && clusterDetail == null
                && detail != null
                && new UiBounds(detailX, detailY, detailWidth, NODE_DETAIL_HEIGHT).contains(mx, my)) {
            actions.copy(nodeCoords(detail));
            return true;
        }

        if (!viewport.isInsideScreen(mx, my)) {
            return false;
        }
        if (hoveredNode != null) {
            actions.copy(nodeCoords(hoveredNode));
            return true;
        }
        if (hoveredCluster != null) {
            actions.copy(clusterCoords(hoveredCluster));
            return true;
        }
        return false;
    }

    private static String nodeCoords(GatheringNode node) {
        return node.x() + " " + node.y() + " " + node.z();
    }

    private static String clusterCoords(GatheringNodeCluster cluster) {
        return Math.round(cluster.centerX()) + " " + Math.round(cluster.centerZ());
    }

    private static String totemCoords(Placement placement) {
        return Math.round(placement.x()) + " " + Math.round(placement.z());
    }

    private Placement gatheringTotemPlacementAt(
            List<Placement> placements,
            MapViewport viewport,
            float mouseX,
            float mouseY) {
        Placement closestMarker = null;
        double closestMarkerDistance = 12;
        for (Placement placement : placements) {
            float bestX = viewport.worldToScreenX(placement.x());
            float bestZ = viewport.worldToScreenZ(placement.z());
            double distance = markerDistance(mouseX - bestX, mouseY - bestZ);
            if (distance <= closestMarkerDistance) {
                closestMarker = placement;
                closestMarkerDistance = distance;
            }
        }
        if (closestMarker != null) {
            return closestMarker;
        }
        if (totemPanel.selected() != null
                && placements.contains(totemPanel.selected())
                && isGatheringTotemPlacementHovered(
                        totemPanel.selected(),
                        viewport,
                        mouseX,
                        mouseY)) {
            return totemPanel.selected();
        }
        for (Placement placement : placements) {
            if (placement == totemPanel.selected()) {
                continue;
            }
            if (isGatheringTotemPlacementHovered(placement, viewport, mouseX, mouseY)) {
                if (placement.validCenterHull().size() < 3) {
                    return placement;
                }
            }
        }
        return GatheringTotemHitTester.containingHull(
                placements,
                totemPanel.selected(),
                viewport.screenToWorldX(mouseX),
                viewport.screenToWorldZ(mouseY));
    }

    private static boolean isGatheringTotemPlacementHovered(
            Placement placement,
            MapViewport viewport,
            float mouseX,
            float mouseY) {
        List<Position> hull = placement.validCenterHull();
        if (hull.size() == 1) {
            return Math.hypot(
                            mouseX - viewport.worldToScreenX(hull.getFirst().x()),
                            mouseY - viewport.worldToScreenZ(hull.getFirst().z()))
                    <= 9;
        }
        if (hull.size() == 2) {
            return distanceToSegment(
                            mouseX,
                            mouseY,
                            viewport.worldToScreenX(hull.getFirst().x()),
                            viewport.worldToScreenZ(hull.getFirst().z()),
                            viewport.worldToScreenX(hull.getLast().x()),
                            viewport.worldToScreenZ(hull.getLast().z()))
                    <= 6;
        }
        return GatheringTotemHitTester.contains(
                hull,
                viewport.screenToWorldX(mouseX),
                viewport.screenToWorldZ(mouseY));
    }

    private static double distanceToSegment(
            double pointX,
            double pointY,
            double startX,
            double startY,
            double endX,
            double endY) {
        double dx = endX - startX;
        double dy = endY - startY;
        if (dx == 0 && dy == 0) {
            return Math.hypot(pointX - startX, pointY - startY);
        }
        double t = clamp(
                ((pointX - startX) * dx + (pointY - startY) * dy) / (dx * dx + dy * dy),
                0,
                1);
        return Math.hypot(pointX - (startX + t * dx), pointY - (startY + t * dy));
    }

    private void renderNodeTooltip(UiCanvas canvas, GatheringNode node) {
        drawTooltip(canvas, frame, displayEnumValue(node.resource()) + " Lv. " + node.level(), nodeCoords(node));
    }

    private void renderGatheringTotemTooltip(UiCanvas canvas, Placement placement) {
        int index = totemPanel.placements().indexOf(placement);
        String title = "#"
                + (index < 0 ? "?" : index + 1)
                + " of "
                + totemPanel.placements().size()
                + " · "
                + placement.nodeCount()
                + " nodes";
        drawTooltip(canvas, frame, title, totemCoords(placement) + " · Right-click to copy");
    }

    private void renderClusterTooltip(UiCanvas canvas, GatheringNodeCluster cluster) {
        String title = displayEnumValue(cluster.resource()) + "   " + cluster.score() + "%";
        String subtitle = cluster.nodeCount() + " nodes   " + Math.round(cluster.averageSpacing()) + "m apart";
        drawTooltip(canvas, frame, title, subtitle);
    }

    private void renderTerritoryTooltip(UiCanvas canvas, GuildTerritory territory) {
        String subtitle = cachedTerritoryNodeCounts.getOrDefault(territory.name(), 0) + " gathering nodes";
        drawTooltip(canvas, frame, territory.name(), subtitle);
    }

    private void refreshClusterAnalysisIfNeeded() {
        List<GatheringNode> sourceNodes = nodes.apply(cachedNodeSource);
        GuildTerritoryIndex currentTerritoryIndex = territoryService.index();
        boolean territoryIndexChanged = currentTerritoryIndex != territoryIndex;
        if (territoryIndexChanged) {
            territoryIndex = currentTerritoryIndex;
            restoreSelectedTerritory();
        }
        long settingsVersion = mapSettings.version();
        String key = clusterKey();
        if (sourceNodes != cachedSourceNodes || territoryIndexChanged
                || settingsVersion != cachedSettingsVersion || !key.equals(cachedClusterKey)) {
            cachedSourceNodes = sourceNodes;
            cachedSettingsVersion = settingsVersion;
            cachedClusterKey = key;
            analysisFailed = false;
            analysis = clusterCache.request(sourceNodes, selectedResourceFilters, professionToggles,
                    territoryIndex, gatheringAnalysisScope, selectedTerritory == null ? null : selectedTerritory.name(),
                    clusterScoreMode, mapSettings.clusterEps(), mapSettings.clusterMinSamples());
            if (!analysis.isDone()) {
                clearAnalysis();
                return;
            }
        }
        if (analysis == null || !analysis.isDone()) return;
        GatheringClusterCache.Result result;
        try {
            result = analysis.join();
        } catch (java.util.concurrent.CancellationException cancelled) {
            cachedClusterKey = "";
            return;
        } catch (java.util.concurrent.CompletionException failure) {
            clearAnalysis();
            analysisFailed = true;
            SeqClient.LOGGER.warn("[GatheringMap] Analysis failed", failure);
            return;
        } finally {
            analysis = null;
        }
        cachedTerritoryNodeCounts = result.territoryCounts();
        cachedFilteredNodes = result.filteredNodes();
        cachedResourceOptions = result.resourceOptions();
        if (search != null) search.setOptions(options(search.field));
        cachedClusters = result.clusters();
        gatheringAnalysisVersion++;
        refreshSelectedTerritoryMatchingCount();
        clusterLayer.clear();
        hoveredNode = null;
        hoveredCluster = null;
        clearInvalidSelections();
    }

    private String gatheringTotemKey() {
        String clusterSelection = totemPanel.target() == GatheringTotemSearchTarget.SELECTED_CLUSTER
                ? selectedCluster == null
                        ? "none"
                        : selectedCluster.id()
                                + ":"
                                + selectedCluster.resource()
                                + ":"
                                + selectedCluster.nodes().hashCode()
                : "global";
        return cachedClusterKey
                + "|analysis:"
                + gatheringAnalysisVersion
                + "|totem:"
                + totemPanel.target().name()
                + "|"
                + clusterSelection;
    }

    private Position currentPlayerTotemPosition() {
        if (SeqClient.mc.player == null) {
            return null;
        }
        return new Position(SeqClient.mc.player.getX(), SeqClient.mc.player.getZ());
    }

    private String clusterKey() {
        return String.join("\u0000", selectedResourceFilters).toLowerCase(Locale.ROOT)
                + "|"
                + professionToggles.getOrDefault(GatheringProfession.WOODCUTTING, true)
                + professionToggles.getOrDefault(GatheringProfession.MINING, true)
                + professionToggles.getOrDefault(GatheringProfession.FARMING, true)
                + professionToggles.getOrDefault(GatheringProfession.FISHING, true)
                + "|"
                + territoryIndex.contentHash()
                + "|"
                + gatheringAnalysisScope.name()
                + "|"
                + (selectedTerritory == null ? "" : selectedTerritory.name())
                + "|"
                + clusterScoreMode.name();
    }

    private boolean shouldRenderClusters() {
        return showClusters && !cachedClusters.isEmpty() && frame.viewport().pixelsPerBlock() < NODE_DETAIL_PIXELS_PER_BLOCK;
    }

    private boolean shouldRenderClusterBadges() {
        return showClusters && !cachedClusters.isEmpty() && frame.viewport().pixelsPerBlock() < CLUSTER_BADGE_PIXELS_PER_BLOCK;
    }

    private List<String> options(Field field) {
        if (field == Field.TERRITORY) return territoryIndex.territories().stream().map(GuildTerritory::name).toList();
        var values = new ArrayList<String>(cachedResourceOptions.size() + 1);
        values.add(GatheringSearch.ALL);
        values.addAll(cachedResourceOptions);
        return values;
    }

    void focusResources() {
        mapSettings.setSidebarPanelExpanded(WorldMapSidebarPanel.RESOURCE_FILTERS, true);
        sidebar.reset();
        search = new GatheringSearch(Field.RESOURCE, options(Field.RESOURCE));
    }

    private DropdownMenu.Popup popup(SidebarLayout layout) {
        return search.popup(sidebar.y(layout.inputY(search.field)), frame.height());
    }

    private boolean selected(String value) {
        if (search.field == Field.TERRITORY) return selectedTerritory != null && selectedTerritory.name().equals(value);
        return GatheringSearch.ALL.equals(value) ? selectedResourceFilters.isEmpty() : selectedResourceFilters.contains(value);
    }

    private void choose(String value, boolean keepOpen) {
        if (value == null) return;
        if (search.field == Field.TERRITORY) {
            selectTerritory(territoryIndex.territory(value), true);
            closeSearchDropdowns();
        } else {
            if (GatheringSearch.ALL.equals(value)) selectedResourceFilters.clear();
            else if (!selectedResourceFilters.add(value)) selectedResourceFilters.remove(value);
            updateResources();
            if (!keepOpen) closeSearchDropdowns();
        }
    }

    private void updateResources() {
        mapSettings.setResourceFilters(selectedResourceFilters);
        selectedNode = null;
        selectedCluster = null;
        cachedClusterKey = "";
    }

    private void resetFilters(Field field) {
        if (field == Field.TERRITORY) {
            selectTerritory(null, false);
            return;
        }
        for (var profession : PROFESSIONS) {
            if (!professionToggles.put(profession, true)) mapSettings.setProfessionEnabled(profession, true);
        }
        selectedResourceFilters.clear();
        updateResources();
    }

    private void restoreSelectedTerritory() {
        String selectedName = mapSettings.selectedTerritoryName();
        selectedTerritory = territoryIndex.territory(selectedName);
        if (selectedName != null && selectedTerritory == null) {
            mapSettings.setSelectedTerritoryName(null);
            gatheringAnalysisScope = GatheringAnalysisScope.ALL;
            mapSettings.setGatheringAnalysisScope(gatheringAnalysisScope);
        }
    }

    private static int territoryNodeCount(GuildTerritory territory, List<GatheringNode> nodes) {
        if (territory == null || nodes == null || nodes.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (GatheringNode node : nodes) {
            if (territory.contains(node.x(), node.z())) {
                count++;
            }
        }
        return count;
    }

    private void clearAnalysis() {
        cachedFilteredNodes = List.of();
        cachedClusters = List.of();
        cachedResourceOptions = List.of();
        if (search != null) search.setOptions(options(search.field));
        cachedTerritoryNodeCounts = Map.of();
        selectedTerritoryMatchingNodeCount = 0;
        selectedNode = null;
        selectedCluster = null;
        clearHover();
        clusterLayer.clear();
        cachedTotemRequest = null;
        totemPanel.reset();
        hoveredGatheringTotemPlacement = null;
    }

    private void refreshSelectedTerritoryMatchingCount() {
        selectedTerritoryMatchingNodeCount = territoryNodeCount(selectedTerritory, cachedFilteredNodes);
    }

    private static String territoryBoundsLabel(GuildTerritory territory) {
        MapBounds bounds = territory.bounds();
        return Math.round(bounds.minX()) + ", " + Math.round(bounds.minZ()) + " to "
                + Math.round(bounds.maxX()) + ", " + Math.round(bounds.maxZ());
    }

    private String selectedResourceLabel() {
        if (selectedResourceFilters.isEmpty()) {
            return GatheringSearch.ALL;
        }
        if (selectedResourceFilters.size() == 1) {
            return displayEnumValue(selectedResourceFilters.iterator().next());
        }
        return selectedResourceFilters.size() + " resources";
    }

    private void clearInvalidSelections() {
        if (selectedNode != null && !cachedFilteredNodes.contains(selectedNode)) {
            selectedNode = null;
        }
        if (selectedCluster != null && cachedClusters.stream().noneMatch(cluster -> cluster == selectedCluster)) {
            selectedCluster = null;
        }
    }

    private static double markerDistance(double deltaX, double deltaY) {
        return Math.max(Math.abs(deltaX), Math.abs(deltaY));
    }

    private static String displayProfession(GatheringProfession profession) {
        return displayEnumValue(profession.name());
    }

    private void selectTerritory(GuildTerritory territory, boolean centerOnTerritory) {
        selectedTerritory = territory;
        mapSettings.setSelectedTerritoryName(territory == null ? null : territory.name());
        gatheringAnalysisScope = mapSettings.gatheringAnalysisScope();
        selectedNode = null;
        selectedCluster = null;
        cachedClusterKey = "";
        refreshSelectedTerritoryMatchingCount();
        if (territory == null || !centerOnTerritory) {
            return;
        }
        float screenHeight = frame.height();
        double width = Math.max(1, territory.bounds().maxX() - territory.bounds().minX());
        double height = Math.max(1, territory.bounds().maxZ() - territory.bounds().minZ());
        double xScale = Math.max(1, frame.viewport().screenWidth()) / width;
        double zScale = Math.max(1, screenHeight) / height;
        actions.center(territory.centerX(), territory.centerZ(), clamp(Math.min(xScale, zScale) * 0.48, MIN_PIXELS_PER_BLOCK, TERRITORY_FOCUS_MAX_PIXELS_PER_BLOCK));
    }

    private GatheringAnalysisScope scopeAt(float mouseX) {
        float width = SIDEBAR_WIDTH - PADDING * 2;
        float segmentWidth = width / GatheringAnalysisScope.values().length;
        int index = (int) ((mouseX - PADDING) / segmentWidth);
        if (index < 0 || index >= GatheringAnalysisScope.values().length) {
            return null;
        }
        return GatheringAnalysisScope.values()[index];
    }

    private InsightsLayout insightsLayout() {
        GatheringNode node = selectedNode != null ? selectedNode : selectedCluster == null ? hoveredNode : null;
        GatheringNodeCluster cluster = node == null ? (selectedCluster != null ? selectedCluster : hoveredCluster) : null;
        float entityY = 48;
        float territoryY = entityY + (node != null ? NODE_DETAIL_HEIGHT : cluster != null ? CLUSTER_DETAIL_HEIGHT : 0);
        float overviewY = territoryY + (selectedTerritory != null ? TERRITORY_DETAIL_HEIGHT + 4 : 0) + 10;
        float spotsY = overviewY + 16 + (showDebugInfo ? 32 : 0) + (totemPanel.enabled() ? 48 : 0);
        return new InsightsLayout(node, cluster, entityY, territoryY, overviewY, spotsY);
    }

    SidebarLayout sidebarLayout() {
        float filtersPanel = MapSidebar.PANEL_TOP;
        float y = filtersPanel + PANEL_HEADER_HEIGHT;
        float resource = -1, professions = -1;
        if (panelExpanded(WorldMapSidebarPanel.RESOURCE_FILTERS)) {
            resource = y;
            professions = y + BUTTON_HEIGHT + MapSidebar.GAP;
            y = professions + 2 * BUTTON_HEIGHT + MapSidebar.GAP;
        }
        float territory = y;
        y += BUTTON_HEIGHT + 2 * MapSidebar.GAP;
        float options = y;
        y += PANEL_HEADER_HEIGHT;
        float scope = -1, borders = -1, clusters = -1, source = -1;
        if (panelExpanded(WorldMapSidebarPanel.GATHERING_ANALYSIS)) {
            float step = BUTTON_HEIGHT + MapSidebar.GAP;
            scope = y;
            borders = scope + step;
            clusters = borders + step;
            source = clusters + step + 22;
            y = source + step;
        }
        return new SidebarLayout(filtersPanel, resource, professions, territory, options, scope,
                borders, clusters, source, y, totemSolverLayout(y).endY());
    }

    private GatheringTotemPanel.Layout totemSolverLayout(float panelY) {
        return GatheringTotemPanel.layout(panelY, panelExpanded(WorldMapSidebarPanel.TOTEM_SOLVER));
    }

    private GatheringTotemSession.Request totemRequest() {
        String key = gatheringTotemKey();
        if (cachedTotemRequest != null && cachedTotemRequest.key().equals(key)) return cachedTotemRequest;
        boolean clusterTarget = totemPanel.target() == GatheringTotemSearchTarget.SELECTED_CLUSTER;
        cachedTotemRequest = new GatheringTotemSession.Request(key, cachedFilteredNodes, selectedResourceFilters,
                gatheringAnalysisScope == GatheringAnalysisScope.SELECTED_TERRITORY ? selectedTerritory : null,
                clusterTarget && selectedCluster != null ? selectedCluster.nodes() : List.of(),
                clusterTarget && selectedCluster == null);
        return cachedTotemRequest;
    }

    private void refreshGatheringTotemPlacement() {
        if (!totemPanel.enabled()) {
            cachedTotemRequest = null;
            totemPanel.reset();
            hoveredGatheringTotemPlacement = null;
            return;
        }
        Placement before = totemPanel.selected();
        totemPanel.refresh(totemRequest(), currentPlayerTotemPosition());
        if (before != totemPanel.selected()) hoveredGatheringTotemPlacement = null;
    }

    private void refreshGatheringTotemPlacementNow() {
        if (analysis != null || analysisFailed || !totemPanel.enabled()) return;
        hoveredGatheringTotemPlacement = null;
        totemPanel.refreshNow(totemRequest(), currentPlayerTotemPosition());
    }

    record SidebarLayout(float filtersPanelY, float resourceInputY, float professionStartY,
            float territoryInputY, float analysisPanelY, float scopeY, float territoryToggleY, float clustersY,
            float sourceY, float totemPanelY, float endY) {
        float inputY(Field field) {
            return field == Field.RESOURCE ? resourceInputY : territoryInputY;
        }
    }

    private record InsightsLayout(GatheringNode node, GatheringNodeCluster cluster, float entityY,
            float territoryY, float overviewY, float topClustersY) {}

    boolean click(WorldMapFrame frame) {
        this.frame = frame;
        float mx = frame.mouseX(), my = frame.mouseY(), sidebarMy = my + sidebar.scroll();
        SidebarLayout layout = sidebarLayout();
        if (mx < SIDEBAR_WIDTH && (my < MapSidebar.PANEL_TOP || my >= frame.height() - PADDING)) return false;
        UiBounds pin = pinBounds();
        if (pin != null && pin.contains(mx, my)) {
            if (selectedNode != null) actions.center(selectedNode.x(), selectedNode.z(), Math.max(frame.viewport().pixelsPerBlock(), 0.65));
            else focusSpot(selectedCluster);
            return true;
        }
        GatheringSearch previous = search;
        if (search != null) {
            var popup = popup(layout);
            if (search.contains(popup, mx, my)) {
                choose(search.at(popup, mx, my), true);
                return true;
            }
            closeSearchDropdowns();
        }
        for (var field : Field.values()) {
            float y = layout.inputY(field);
            if (y < 0 || !MapSidebar.searchBounds(y).contains(mx, sidebarMy)) continue;
            if (canClear(field) && clearBox(y).contains(mx, sidebarMy)) resetFilters(field);
            else if (previous == null || previous.field != field) search = new GatheringSearch(field, options(field));
            return true;
        }
        if (new UiBounds(PADDING, layout.analysisPanelY(), SIDEBAR_WIDTH - PADDING * 2, PANEL_HEADER_HEIGHT)
                .contains(mx, sidebarMy)) {
            togglePanel(WorldMapSidebarPanel.GATHERING_ANALYSIS);
            return true;
        }
        if (new UiBounds(PADDING, layout.totemPanelY(), SIDEBAR_WIDTH - PADDING * 2, PANEL_HEADER_HEIGHT)
                .contains(mx, sidebarMy)) {
            togglePanel(WorldMapSidebarPanel.TOTEM_SOLVER);
            return true;
        }
        if (new UiBounds(PADDING, layout.filtersPanelY(), SIDEBAR_WIDTH - PADDING * 2, PANEL_HEADER_HEIGHT)
                .contains(mx, sidebarMy)) {
            togglePanel(WorldMapSidebarPanel.RESOURCE_FILTERS);
            return true;
        }
        if (layout.sourceY() >= 0
                && new UiBounds(PADDING, layout.sourceY(), SIDEBAR_WIDTH - PADDING * 2, BUTTON_HEIGHT)
                        .contains(mx, sidebarMy)) {
            GatheringNodeSource source = mx <= PADDING + MapSidebar.COLUMN_WIDTH ? GatheringNodeSource.STATIC
                    : mx >= MapSidebar.SECOND_COLUMN ? GatheringNodeSource.WYNN_API : null;
            if (source != null && source != mapSettings.gatheringNodeSource()) {
                mapSettings.setGatheringNodeSource(source);
                if (SeqClient.configManager != null) SeqClient.configManager.save();
                closeSearchDropdowns();
                refresh(frame);
            }
            return true;
        }
        float territoryToggleWidth = SIDEBAR_WIDTH - PADDING * 2;
        if (layout.territoryToggleY() >= 0
                && new UiBounds(PADDING, layout.territoryToggleY(), territoryToggleWidth, BUTTON_HEIGHT)
                        .contains(mx, sidebarMy)) {
            if (!showTerritories) {
                showTerritories = true;
                mapSettings.setShowTerritories(true);
                return true;
            }
            float splitWidth = (territoryToggleWidth - SPLIT_CONTROL_GAP) / 2f;
            if (mx <= PADDING + splitWidth) {
                showTerritories = false;
                mapSettings.setShowTerritories(false);
                hoveredTerritory = null;
            } else if (mx >= PADDING + splitWidth + SPLIT_CONTROL_GAP) {
                showTerritoryNames = !showTerritoryNames;
                mapSettings.setShowTerritoryNames(showTerritoryNames);
            }
            return true;
        }
        if (layout.scopeY() >= 0
                && new UiBounds(PADDING, layout.scopeY(), SIDEBAR_WIDTH - PADDING * 2, BUTTON_HEIGHT)
                        .contains(mx, sidebarMy)) {
            GatheringAnalysisScope scope = scopeAt(mx);
            if (scope != null && (scope != GatheringAnalysisScope.SELECTED_TERRITORY || selectedTerritory != null)) {
                gatheringAnalysisScope = scope;
                mapSettings.setGatheringAnalysisScope(scope);
                selectedNode = null;
                selectedCluster = null;
                cachedClusterKey = "";
            }
            return true;
        }
        if (layout.clustersY() >= 0
                && new UiBounds(PADDING, layout.clustersY(), SIDEBAR_WIDTH - PADDING * 2, BUTTON_HEIGHT)
                        .contains(mx, sidebarMy)) {
            if (!showClusters) {
                showClusters = true;
                mapSettings.setShowClusters(true);
                selectedCluster = null;
                selectedNode = null;
                return true;
            }
            float fullWidth = SIDEBAR_WIDTH - PADDING * 2;
            float splitWidth = (fullWidth - SPLIT_CONTROL_GAP) / 2f;
            if (mx <= PADDING + splitWidth) {
                showClusters = false;
                mapSettings.setShowClusters(false);
                selectedCluster = null;
                selectedNode = null;
            } else if (mx >= PADDING + splitWidth + SPLIT_CONTROL_GAP) {
                clusterScoreMode = clusterScoreMode.next();
                mapSettings.setClusterScoreMode(clusterScoreMode);
                selectedCluster = null;
                cachedClusterKey = "";
            }
            return true;
        }
        GatheringTotemPanel.Layout totemLayout = totemSolverLayout(layout.totemPanelY());
        if (totemPanel.click(totemLayout, mx, sidebarMy,
                this::refreshGatheringTotemPlacementNow, this::centerOnGatheringTotemPlacement,
                placement -> actions.copy(totemCoords(placement)))) return true;
        if (layout.professionStartY() >= 0) {
            for (int i = 0; i < PROFESSIONS.size(); i++) {
                if (!professionBox(i, layout.professionStartY()).contains(mx, sidebarMy)) continue;
                var profession = PROFESSIONS.get(i);
                boolean enabled = !professionToggles.getOrDefault(profession, true);
                professionToggles.put(profession, enabled);
                mapSettings.setProfessionEnabled(profession, enabled);
                selectedNode = null;
                selectedCluster = null;
                return true;
            }
        }
        if (clickSpot(PADDING, sidebar.y(layout.endY()), SIDEBAR_WIDTH - 2 * PADDING, sidebarSpots())) return true;
        MapViewport viewport = frame.viewport();
        if (viewport.isInsideScreen(mx, my)) {
            Placement clickedPlacement = totemPanel.enabled()
                    ? gatheringTotemPlacementAt(visibleGatheringTotemPlacements(), viewport, mx, my)
                    : null;
            var node = hoveredNode;
            var cluster = hoveredCluster;
            var territory = hoveredTerritory;
            actions.startDragging(() -> {
                if (previous != null) return;
                if (clickedPlacement != null) {
                    totemPanel.select(clickedPlacement);
                    return;
                }
                selectedNode = node;
                selectedCluster = node == null ? cluster : null;
                if (node == null && cluster == null && territory != null) selectTerritory(territory, false);
            });
            clearHover();
            return true;
        }
        return false;
    }

    boolean scroll(WorldMapFrame frame, double scrollY) {
        this.frame = frame;
        float mx = frame.mouseX(), my = frame.mouseY();
        SidebarLayout layout = sidebarLayout();
        if (search != null) {
            var popup = popup(layout);
            if (search.contains(popup, mx, my)) {
                search.scroll(popup, scrollY);
                return true;
            }
            closeSearchDropdowns();
        }
        GatheringTotemPanel.Layout totemLayout = totemSolverLayout(layout.totemPanelY());
        if (totemPanel.scroll(totemLayout, mx, my + sidebar.scroll(), scrollY > 0 ? -1 : 1)) return true;
        if (mx >= 0 && mx <= SIDEBAR_WIDTH && my >= MapSidebar.PANEL_TOP && my <= frame.height()) {
            sidebar.scroll(scrollY, frame.height());
            return true;
        }
        return false;
    }

    boolean keyPressed(int keyCode) {
        if (search == null) return false;
        switch (keyCode) {
            case InputConstants.KEY_ESCAPE -> closeSearchDropdowns();
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> choose(search.current(), false);
            default -> search.edit(keyCode, popup(sidebarLayout()).rows());
        }
        return true;
    }

    boolean charTyped(String typedText) {
        if (search == null) return false;
        search.type(typedText);
        return true;
    }

    boolean clickInsights(WorldMapFrame frame, float x) {
        this.frame = frame;
        closeSearchDropdowns();
        var layout = insightsLayout();
        return clickSpot(x + PADDING, layout.topClustersY(), INSIGHTS_SIDEBAR_WIDTH - 2 * PADDING,
                insightSpots(layout.topClustersY()));
    }

    private boolean clickSpot(float x, float y, float width, int count) {
        if (!DropdownMenu.contains(frame.mouseX(), frame.mouseY(), x, y + 30, width, count * SPOT_HEIGHT)) return false;
        int index = (int) ((frame.mouseY() - y - 30) / SPOT_HEIGHT);
        focusSpot(cachedClusters.get(index));
        return true;
    }

    private void focusSpot(GatheringNodeCluster cluster) {
        selectedCluster = cluster;
        selectedNode = null;
        actions.center(cluster.centerX(), cluster.centerZ(), Math.max(frame.viewport().pixelsPerBlock(), 0.20));
    }

    void renderMap(UiCanvas canvas, WorldMapFrame frame) {
        this.frame = frame;
        MapViewport viewport = frame.viewport();
        hoveredTerritory = GatheringTerritoryLayer.renderTerritories(canvas, frame, territoryIndex, selectedTerritory, showTerritories);
        boolean clusterMode = shouldRenderClusters();
        if (clusterMode) {
            hoveredNode = null;
        }
        if (!showClusters || cachedClusters.isEmpty()) {
            hoveredCluster = null;
        }
        if (showClusters && !cachedClusters.isEmpty()) {
            hoveredCluster = clusterLayer.renderHulls(canvas, frame, cachedClusters, selectedCluster, !frame.dragging());
            if (clusterMode) {
                clusterLayer.renderBadges(canvas, viewport, cachedClusters, selectedCluster, hoveredCluster, true);
            }
        }
        if (!clusterMode) {
            renderNodes(canvas, viewport, cachedFilteredNodes);
            if (shouldRenderClusterBadges()) {
                clusterLayer.renderBadges(canvas, viewport, cachedClusters, selectedCluster, hoveredCluster, false);
            }
        }
        renderGatheringTotemPlacements(canvas, viewport);
        if (cachedSourceNodes.isEmpty() || cachedFilteredNodes.isEmpty()) {
            float statusX = viewport.screenX() + viewport.screenWidth() / 2;
            float statusY = viewport.screenY() + viewport.screenHeight() / 2;
            drawFittedText(canvas, statusX, statusY, 14,
                    analysisFailed ? "Gathering analysis failed" : analysis != null ? "Analyzing nodes..."
                            : cachedSourceNodes.isEmpty() ? nodeStatus.apply(cachedNodeSource) : "No matching nodes",
                    color(MAP_TEXT),
                    Math.max(0, viewport.screenWidth() - PADDING * 2), TextAlignment.CENTER);
        }
        actions.renderPlayer(canvas, viewport);
        GatheringTerritoryLayer.renderTerritoryNames(canvas, viewport, territoryIndex, selectedTerritory, hoveredTerritory, showTerritories, showTerritoryNames);
        if (!frame.dragging() && hoveredGatheringTotemPlacement != null) {
            renderGatheringTotemTooltip(canvas, hoveredGatheringTotemPlacement);
        } else if (!frame.dragging() && hoveredNode != null) {
            renderNodeTooltip(canvas, hoveredNode);
        } else if (!frame.dragging() && hoveredCluster != null) {
            renderClusterTooltip(canvas, hoveredCluster);
        } else if (!frame.dragging() && hoveredNode == null && hoveredTerritory != null) {
            renderTerritoryTooltip(canvas, hoveredTerritory);
        }
    }

}
