package com.seqwawa.seq.ui;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.map.*;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class GatheringMapModeTest {
    @Test
    void territorySearchFitsInsideCurrentMapAreaAndDeactivationClearsFocus() {
        var settings = WorldMapSettings.getInstance();
        String selected = settings.selectedTerritoryName();
        var centers = new ArrayList<double[]>();
        try {
            var mode = new GatheringMapMode(settings, new GatheringMapMode.Actions() {
                public void center(double x, double z, double scale) { centers.add(new double[] {x, z, scale}); }
                public void startDragging(Runnable onClick) { fail(); }
                public void copy(String coordinates) { fail(); }
                public void renderPlayer(UiCanvas canvas, MapViewport viewport) { fail(); }
            });
            var territory = GuildTerritoryService.getInstance().index().territories().getFirst();
            float inputY = mode.sidebarLayout().territoryInputY();
            var viewport = new MapViewport(0, 0, 1, 230, 0, 520, 700);
            var frame = new WorldMapFrame(1000, 700, 20, inputY + 5, viewport, false);
            assertTrue(mode.click(frame));
            assertTrue(mode.charTyped(territory.name()));
            assertTrue(mode.keyPressed(InputConstants.KEY_RETURN));
            assertEquals(1, centers.size());
            assertEquals(territory.centerX(), centers.getFirst()[0]);
            assertEquals(territory.centerZ(), centers.getFirst()[1]);
            double expected = Math.max(MapViewport.MIN_PIXELS_PER_BLOCK, Math.min(1.25,
                    Math.min(520 / Math.max(1, territory.bounds().maxX() - territory.bounds().minX()),
                             700 / Math.max(1, territory.bounds().maxZ() - territory.bounds().minZ())) * .48));
            assertEquals(expected, centers.getFirst()[2], 1e-9);
            mode.click(frame);
            mode.deactivate();
            assertFalse(mode.charTyped("discarded"));
            assertFalse(mode.keyPressed(InputConstants.KEY_RETURN));
            mode.close();
        } finally {
            settings.setSelectedTerritoryName(selected);
        }
    }

    @Test
    void switchesSourcesRendersOnlySelectedDataAndRefreshesAfterReentry() {
        var settings = WorldMapSettings.getInstance();
        boolean clusters = settings.showClusters(), territories = settings.showTerritories();
        boolean names = settings.showTerritoryNames(), solver = settings.gatheringTotemSolverEnabled();
        var scope = settings.gatheringAnalysisScope();
        var originalSource = settings.gatheringNodeSource();
        boolean filtersExpanded = settings.sidebarPanelExpanded(WorldMapSidebarPanel.RESOURCE_FILTERS);
        boolean optionsExpanded = settings.sidebarPanelExpanded(WorldMapSidebarPanel.GATHERING_ANALYSIS);
        var resources = Set.copyOf(settings.resourceFilters());
        var professions = Map.copyOf(settings.professionToggles());
        try {
            settings.setGatheringNodeSource(GatheringNodeSource.STATIC);
            settings.setSidebarPanelExpanded(WorldMapSidebarPanel.GATHERING_ANALYSIS, true);
            settings.setShowClusters(false);
            settings.setShowTerritories(false);
            settings.setShowTerritoryNames(false);
            settings.setGatheringTotemSolverEnabled(false);
            settings.setGatheringAnalysisScope(GatheringAnalysisScope.ALL);
            settings.setResourceFilters(Set.of());
            for (var profession : GatheringProfession.values()) settings.setProfessionEnabled(profession, true);
            var currentNodes = new AtomicReference<List<GatheringNode>>(List.of());
            var status = new AtomicReference<>("Loading nodes...");
            var apiNodes = new AtomicReference<List<GatheringNode>>(List.of());
            var requestedSources = new ArrayList<GatheringNodeSource>();
            var refreshes = new AtomicInteger();
            var copies = new ArrayList<String>();
            var targets = new ArrayList<double[]>();
            var jobs = new java.util.ArrayDeque<Runnable>();
            var mode = new GatheringMapMode(settings, new GatheringMapMode.Actions() {
                public void center(double x, double z, double scale) { targets.add(new double[]{x, z}); }
                public void startDragging(Runnable onClick) { onClick.run(); }
                public void copy(String coordinates) { copies.add(coordinates); }
                public void renderPlayer(UiCanvas canvas, MapViewport viewport) {}
            }, source -> source == GatheringNodeSource.STATIC ? currentNodes.get() : apiNodes.get(),
                    source -> source == GatheringNodeSource.STATIC ? status.get() : "Loading API nodes...",
                    source -> { requestedSources.add(source); refreshes.incrementAndGet(); },
                    new GatheringClusterCache(jobs::add));
            var texts = new ArrayList<String>();
            var rectangles = new ArrayList<float[]>();
            var canvas = (UiCanvas) Proxy.newProxyInstance(UiCanvas.class.getClassLoader(),
                    new Class<?>[] {UiCanvas.class}, (proxy, method, args) -> {
                        if (method.getName().equals("metrics")) return new UiRenderMetrics(2000, 1400, 2, 1);
                        if (method.getName().equals("drawText")) texts.add((String) args[0]);
                        if (method.getName().equals("fillRect")) rectangles.add(new float[] {
                                (float) args[0], (float) args[1], (float) args[2], (float) args[3]});
                        return null;
                    });
            var viewport = new MapViewport(0, 0, 1, 230, 0, 520, 700);
            var frame = new WorldMapFrame(1000, 700, -1, -1, viewport, false);
            mode.refresh(frame);
            assertEquals(1, refreshes.get());
            assertEquals(List.of(GatheringNodeSource.STATIC), requestedSources);
            mode.renderMap(canvas, frame);
            assertTrue(texts.contains("Loading nodes..."));
            assertTrue(rectangles.isEmpty());

            status.set("Node load failed; retrying...");
            texts.clear();
            mode.refresh(frame);
            mode.renderMap(canvas, frame);
            assertTrue(texts.contains("Node load failed; retrying..."));

            currentNodes.set(List.of(new GatheringNode(0, 64, 0, 0, "NODE", "COPPER", 1)));
            status.set("Loaded 1 nodes");
            texts.clear();
            mode.refresh(frame);
            mode.renderMap(canvas, frame);
            assertEquals(2, rectangles.size(), "The newly fetched node is drawn with its outline.");
            assertEquals(viewport.worldToScreenX(0), rectangles.getFirst()[0] + rectangles.getFirst()[2] / 2);
            assertFalse(texts.contains("Loaded 1 nodes"), "A populated map does not show an empty-state overlay.");
            mode.renderSidebar(canvas, frame, "Center on me");
            assertTrue(texts.contains("Loaded 1 nodes"));

            var hover = new WorldMapFrame(1000, 700, viewport.worldToScreenX(0), viewport.worldToScreenZ(0), viewport, false);
            mode.renderMap(canvas, hover);
            assertTrue(mode.click(hover));
            texts.clear();
            mode.renderInsights(canvas, frame, 750);
            assertTrue(texts.contains("0 64 0"));
            mode.focusResources();
            assertTrue(mode.charTyped("cop"));
            var ocean = new WorldMapFrame(1000, 700, 730, 200, viewport, false);
            mode.renderMap(canvas, ocean);
            assertTrue(mode.click(ocean));
            assertFalse(mode.charTyped("p"));
            var pin = new WorldMapFrame(1000, 700, 60, 675, viewport, false);
            assertTrue(mode.copyHoveredCoordinates(pin, 1000));
            assertEquals(List.of("0 64 0"), copies);
            assertTrue(mode.click(pin));
            assertArrayEquals(new double[]{0, 0}, targets.getFirst());
            float sourceY = mode.sidebarLayout().sourceY() + 5;
            assertTrue(mode.click(new WorldMapFrame(1000, 700, 200, sourceY, viewport, false)));
            assertEquals(GatheringNodeSource.WYNN_API, settings.gatheringNodeSource());
            assertEquals(GatheringNodeSource.WYNN_API, requestedSources.getLast());
            rectangles.clear();
            texts.clear();
            mode.renderMap(canvas, frame);
            mode.renderInsights(canvas, frame, 750);
            assertTrue(rectangles.stream().noneMatch(rect -> rect[2] < 20 && rect[3] < 20),
                    "Static markers are not shown while the selected API source is empty.");
            assertTrue(texts.contains("Loading API nodes..."));
            assertFalse(texts.contains("0 64 0"), "Source change clears old selection.");
            assertEquals(GatheringAnalysisScope.ALL, settings.gatheringAnalysisScope());
            assertEquals(Set.of(), settings.resourceFilters());

            assertTrue(mode.click(new WorldMapFrame(1000, 700, 20, sourceY, viewport, false)));
            assertEquals(GatheringNodeSource.STATIC, settings.gatheringNodeSource());
            apiNodes.set(List.of(new GatheringNode(100, 64, 0, 0, "NODE", "COPPER", 1)));
            rectangles.clear();
            mode.refresh(frame);
            mode.renderMap(canvas, frame);
            assertEquals(2, rectangles.size(), "Late API data cannot change the selected static map.");
            assertEquals(viewport.worldToScreenX(0), rectangles.getFirst()[0] + rectangles.getFirst()[2] / 2);

            var shortFrame = new WorldMapFrame(1000, 128, 20, 95, viewport, false);
            mode.renderSidebar(canvas, shortFrame, "Center Player");
            assertTrue(mode.scroll(shortFrame, (MapSidebar.PANEL_TOP - sourceY) / MapSidebar.SCROLL_STEP));
            assertFalse(mode.click(new WorldMapFrame(1000, 128, 200, MapSidebar.PANEL_TOP - 4, viewport, false)));
            assertEquals(GatheringNodeSource.STATIC, settings.gatheringNodeSource(),
                    "The clipped part of the source selector must not accept clicks.");
            assertTrue(mode.click(new WorldMapFrame(1000, 128, 200, MapSidebar.PANEL_TOP + 4, viewport, false)));
            assertEquals(GatheringNodeSource.WYNN_API, settings.gatheringNodeSource(),
                    "The visible portion uses the same scrolled hit bounds as rendering.");
            assertTrue(mode.click(new WorldMapFrame(1000, 128, 20, MapSidebar.PANEL_TOP + 4, viewport, false)));
            assertEquals(GatheringNodeSource.STATIC, settings.gatheringNodeSource());

            int beforeReentry = refreshes.get();
            mode.deactivate();
            currentNodes.set(List.of(new GatheringNode(50, 64, 0, 0, "NODE", "COPPER", 1)));
            rectangles.clear();
            mode.refresh(frame);
            assertEquals(beforeReentry + 1, refreshes.get(), "Switching back requests a throttled refresh again.");
            mode.renderMap(canvas, frame);
            assertEquals(2, rectangles.size());
            assertEquals(viewport.worldToScreenX(50), rectangles.getFirst()[0] + rectangles.getFirst()[2] / 2);
            var large = List.copyOf(java.util.Collections.nCopies(128, currentNodes.get().getFirst()));
            currentNodes.set(large);
            mode.refresh(frame);
            texts.clear();
            rectangles.clear();
            mode.renderMap(canvas, frame);
            assertFalse(texts.contains("Analyzing nodes..."));
            assertEquals(2, rectangles.size());
            mode.close();

            var invalid = new ArrayList<>(large);
            invalid.add(new GatheringNode(0, 64, 0, 0, "NODE", null, 1));
            currentNodes.set(List.copyOf(invalid));
            mode.refresh(frame);
            assertEquals(1, jobs.size());
            jobs.remove().run();
            mode.refresh(frame);
            texts.clear();
            rectangles.clear();
            mode.renderMap(canvas, frame);
            assertTrue(texts.contains("Gathering analysis failed"));
            assertTrue(rectangles.isEmpty());

            currentNodes.set(large);
            mode.refresh(frame);
            texts.clear();
            mode.renderMap(canvas, frame);
            assertTrue(texts.contains("Analyzing nodes..."));
            jobs.remove().run();
            mode.refresh(frame);
            mode.renderMap(canvas, frame);
            assertEquals(256, rectangles.size());
            mode.close();
        } finally {
            settings.setShowClusters(clusters);
            settings.setShowTerritories(territories);
            settings.setShowTerritoryNames(names);
            settings.setGatheringTotemSolverEnabled(solver);
            settings.setGatheringAnalysisScope(scope);
            settings.setGatheringNodeSource(originalSource);
            settings.setSidebarPanelExpanded(WorldMapSidebarPanel.GATHERING_ANALYSIS, optionsExpanded);
            settings.setSidebarPanelExpanded(WorldMapSidebarPanel.RESOURCE_FILTERS, filtersExpanded);
            settings.setResourceFilters(resources);
            professions.forEach(settings::setProfessionEnabled);
        }
    }

}
