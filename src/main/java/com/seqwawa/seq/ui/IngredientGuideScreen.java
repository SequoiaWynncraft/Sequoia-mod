package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.*;

import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.IngredientGuideManager;
import com.seqwawa.seq.managers.IngredientGuideManager.SearchScope;
import com.seqwawa.seq.managers.IngredientGuideManager.SortDirection;
import com.seqwawa.seq.managers.IngredientGuideManager.SortKey;
import com.seqwawa.seq.managers.IngredientGuideSessionSettings;
import com.seqwawa.seq.managers.IngredientItemIconFactory;
import com.seqwawa.seq.map.IngredientFarmSpot;
import com.seqwawa.seq.map.IngredientFarmSpotCatalog;
import com.seqwawa.seq.map.IngredientFarmSpotDisplay;
import com.seqwawa.seq.map.IngredientFarmSpotDisplay.Entry;
import com.seqwawa.seq.map.MapFocus;
import com.seqwawa.seq.model.IngredientGuideEntry;
import com.seqwawa.seq.model.IngredientGuideEntry.CraftingModifiers;
import com.seqwawa.seq.model.IngredientGuideEntry.DropSource;
import com.seqwawa.seq.model.IngredientGuideEntry.Effect;
import com.seqwawa.seq.model.IngredientGuideEntry.Modifier;
import com.seqwawa.seq.model.IngredientGuideEntry.SpawnLocation;
import com.seqwawa.seq.render.MinecraftGuiOverlay;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderMetrics;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;

public final class IngredientGuideScreen extends Screen implements MinecraftGuiOverlay {
    private static final float OUTER_MARGIN = SequoiaUiStyle.CONTENT_PADDING;
    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    private static final float SEARCH_HEIGHT = SequoiaUiStyle.HEADER_CONTROL_HEIGHT;
    private static final float SORT_ROW_HEIGHT = DropdownMenu.CONTROL_HEIGHT;
    private static final float SORT_ROW_GAP = 4;
    private static final float SORT_DIRECTION_WIDTH = 76;
    private static final float SORT_OPTION_HEIGHT = DropdownMenu.ROW_HEIGHT;
    private static final float ROW_HEIGHT = 52;
    private static final float LIST_ICON_SIZE = 28;
    private static final float FARM_SPOT_ROW_HEIGHT = 58;
    private static final float FARM_SPOT_ICON_SIZE = 24;
    private static final int FARM_SPOT_PREVIEW_LIMIT = 3;
    private static final long FARM_SPOT_PREVIEW_ROTATION_MS = 2_500;
    private static final float SCROLL_STEP = 34;
    private static final float SCROLLBAR_WIDTH = 3;
    private static final float SCROLLBAR_HIT_WIDTH = 9;
    private static final Color[] TIER_COLORS = {
        new Color(153, 153, 153),
        new Color(255, 247, 153),
        new Color(255, 255, 0),
        new Color(230, 77, 0)
    };

    private final Screen parent;
    private final IngredientGuideManager manager = IngredientGuideManager.getInstance();
    private final IngredientGuideSessionSettings sessionSettings = IngredientGuideSessionSettings.getInstance();
    private final List<LocationHitbox> locationHitboxes = new ArrayList<>();
    private UiBounds showAllMapHitbox;
    private UiBounds showFarmSpotMapHitbox;

    private long observedSnapshotVersion = -1;
    private String observedQuery = "";
    private List<IngredientGuideEntry> visibleIngredients = List.of();
    private IngredientGuideEntry selectedIngredient;
    private GuideCategory guideCategory = GuideCategory.INGREDIENTS;
    private IngredientFarmSpot selectedFarmSpot;
    private String searchQuery = "";
    private boolean searchFocused;
    private boolean searchQuerySelected;
    private SearchScope searchScope;
    private boolean searchScopeDropdownOpen;
    private SortKey primarySortKey;
    private SortDirection primarySortDirection;
    private SortKey secondarySortKey;
    private SortDirection secondarySortDirection;
    private SortDropdown openSortDropdown;
    private UiBounds coveredBySortMenu;
    private final ScrollPane listScroll = new ScrollPane();
    private final ScrollPane detailScroll = new ScrollPane();
    private UiPointer pointer = UiPointer.ORIGIN;
    private final Map<String, CachedIngredientIcon> itemIconCache = new HashMap<>();
    private final List<IngredientIconOverlay> itemIconOverlays = new ArrayList<>();
    private long cachedFarmSpotIngredientSnapshotVersion = -1;
    private Map<String, IngredientGuideEntry> cachedFarmSpotIngredientsByName = Map.of();
    private final TimedBanner copyFeedback = new TimedBanner(Clocks::monotonicMillis);

    public IngredientGuideScreen(Screen parent) {
        super(Component.literal("Ingredient Guide"));
        this.parent = parent;
        IngredientGuideSessionSettings.SortOrder sortOrder = sessionSettings.sortOrder();
        primarySortKey = sortOrder.primaryKey();
        primarySortDirection = sortOrder.primaryDirection();
        secondarySortKey = sortOrder.secondaryKey();
        secondarySortDirection = sortOrder.secondaryDirection();
        searchScope = sessionSettings.searchScope();
        selectedFarmSpot = IngredientFarmSpotCatalog.all().isEmpty()
                ? null
                : IngredientFarmSpotCatalog.all().getFirst();
        manager.requestRefresh();
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        pointer = UiPointer.at(mouseX, mouseY);
        manager.requestRefresh();
        refreshVisibleIngredients();
        UiRenderer.renderScreen(this, this::renderGuide);
    }

    private void renderGuide(UiCanvas canvas) {
        itemIconOverlays.clear();
        float screenWidth = canvas.metrics().width();
        float screenHeight = canvas.metrics().height();
        GuideLayout layout = currentLayout(screenWidth, screenHeight);
        float panelTop = layout.list().y();
        float panelHeight = layout.list().height();
        float listWidth = layout.list().width();
        float listX = layout.list().x();
        float detailX = layout.detail().x();
        float detailWidth = layout.detail().width();
        coveredBySortMenu = guideCategory == GuideCategory.INGREDIENTS
                ? sortMenuBounds(listX + 9, listWidth - 18, ingredientListLayout(panelTop, hasSecondarySort()))
                : null;

        SequoiaUiStyle.drawPanelFrame(canvas, layout.headerHeight());
        UiKit.icon(canvas, UiKit.Icon.INGREDIENTS, listX + 9, HEADER_HEIGHT / 2, 17, color(ACCENT_PRIMARY));
        UiKit.label(canvas, UiKit.fit("Ingredients", screenWidth - listX - OUTER_MARGIN - 24, 17, true),
                listX + 24, HEADER_HEIGHT / 2, 17, color(TEXT_PRIMARY), LEFT, true);
        SequoiaSidebarNavigation.render(canvas, SequoiaSidebarNavigation.Destination.INGREDIENTS, pointer,
                SequoiaSidebarNavigation.Foot.profileCard(screenHeight));
        drawGuideCategoryControl(canvas, layout.category());
        renderHeaderSearch(canvas, layout);
        UiBounds refresh = layout.refresh();
        UiKit.action(canvas, refresh, "Refresh", refresh.contains(pointer), UiKit.Tone.SECONDARY, 11);
        UiKit.surface(canvas, layout.detail(), color(BACKGROUND_CONTENT));
        locationHitboxes.clear();
        showAllMapHitbox = null;
        showFarmSpotMapHitbox = null;
        if (guideCategory == GuideCategory.INGREDIENTS) {
            renderIngredientList(canvas, listX, panelTop, listWidth, panelHeight);
            renderIngredientDetail(canvas, detailX, layout.detail().y(), detailWidth, layout.detail().height());
            coveredBySortMenu = null;
            drawOpenSortDropdown(canvas, listX + 9, listWidth - 18,
                    ingredientListLayout(panelTop, hasSecondarySort()));
        } else {
            renderFarmSpotList(canvas, listX, panelTop, listWidth, panelHeight);
            renderFarmSpotDetail(canvas, detailX, layout.detail().y(), detailWidth, layout.detail().height());
        }
        renderSearchScopeDropdown(canvas, layout);
    }

    private GuideLayout currentLayout(float width, float height) {
        return guideLayout(width, height, guideCategory == GuideCategory.INGREDIENTS);
    }

    static GuideLayout guideLayout(float width, float height) {
        return guideLayout(width, height, true);
    }

    static GuideLayout guideLayout(float width, float height, boolean ingredientControls) {
        float x = SequoiaSidebarNavigation.WIDTH + OUTER_MARGIN;
        float availableWidth = Math.max(0, width - x - OUTER_MARGIN);
        float scopeWidth = Math.min(108, availableWidth / 2);
        float refreshWidth = Math.min(64, availableWidth);
        float categoryWidth = Math.min(208, availableWidth >= 220 ? availableWidth - refreshWidth - 6 : availableWidth);
        float verticalPadding = (HEADER_HEIGHT - SEARCH_HEIGHT) / 2f;
        float rowY = verticalPadding;
        float right = x + availableWidth;
        float titleWidth = 146;
        float actionsWidth = categoryWidth + refreshWidth + 12;
        float room = availableWidth - titleWidth - actionsWidth - scopeWidth;
        float searchWidth = SequoiaUiStyle.searchWidth(room >= 90 ? room : availableWidth - scopeWidth);
        float combinedWidth = searchWidth + scopeWidth;
        float searchX = Math.max(x + titleWidth, right - actionsWidth - combinedWidth);
        if (searchX + combinedWidth > right) {
            rowY += SEARCH_HEIGHT + 6;
            searchX = x;
        }
        UiBounds search = new UiBounds(searchX, rowY, searchWidth, SEARCH_HEIGHT);
        UiBounds scope = new UiBounds(search.right(), rowY, scopeWidth, SEARCH_HEIGHT);
        float nextX = scope.right() + 6;
        if (nextX + categoryWidth > right) {
            rowY += SEARCH_HEIGHT + 6;
            nextX = x;
        }
        UiBounds category = new UiBounds(nextX, rowY, categoryWidth, SEARCH_HEIGHT);
        nextX = category.right() + 6;
        if (nextX + refreshWidth > right) {
            rowY += SEARCH_HEIGHT + 6;
            nextX = x;
        }
        UiBounds refresh = new UiBounds(nextX, rowY, refreshWidth, SEARCH_HEIGHT);
        float headerHeight = Math.max(HEADER_HEIGHT, rowY + SEARCH_HEIGHT + verticalPadding);
        float top = headerHeight + OUTER_MARGIN;
        top = Math.min(top, Math.max(0, height - OUTER_MARGIN));
        float availableHeight = Math.max(0, height - top - OUTER_MARGIN);
        UiBounds list;
        UiBounds detail;
        if (availableWidth >= 500) {
            float listWidth = clamp(availableWidth * 0.35f, 220, 355);
            list = new UiBounds(x, top, listWidth, availableHeight);
            detail = new UiBounds(x + listWidth + 10, top, availableWidth - listWidth - 10, availableHeight);
        } else {
            float gap = Math.min(10, availableHeight);
            float listHeight = (availableHeight - gap) * 0.55f;
            list = new UiBounds(x, top, availableWidth, listHeight);
            detail = new UiBounds(x, top + listHeight + gap, availableWidth, availableHeight - listHeight - gap);
        }
        return new GuideLayout(list, detail, category, refresh, search, scope, headerHeight);
    }

    record GuideLayout(UiBounds list, UiBounds detail, UiBounds category, UiBounds refresh, UiBounds search, UiBounds scope, float headerHeight) {}

    private void drawListRow(UiCanvas canvas, UiBounds row, boolean selected) {
        UiKit.surface(canvas, row, color(selected ? ACCENT_PRIMARY_DARK
                : row.contains(pointer) ? BACKGROUND_CONTENT_FOCUSED : BACKGROUND_CONTENT));
        if (selected) {
            canvas.fillRoundedRect(row.x() + 3, row.y() + 8, 3, row.height() - 16, 1.5f, color(ACCENT_PRIMARY));
        }
    }

    private void renderFarmSpotList(UiCanvas canvas, float x, float y, float width, float height) {
        List<IngredientFarmSpot> spots = IngredientFarmSpotCatalog.all();
        drawText(canvas, spots.size() + " mob totem spots", x + 11, y + 17, 11, color(TEXT_MUTED),
                LEFT, false);
        float rowsTop = y + 32;
        float rowsHeight = Math.max(0, height - 40);
        listScroll.setMax(spots.size() * FARM_SPOT_ROW_HEIGHT - rowsHeight);
        long previewRotationTimeMs = System.currentTimeMillis();
        canvas.scissor(x, rowsTop, width, rowsHeight);
        try {
            for (int index = 0; index < spots.size(); index++) {
                IngredientFarmSpot spot = spots.get(index);
                List<Entry> previews = farmSpotIngredientPreviews(spot);
                float rowY = rowsTop + index * FARM_SPOT_ROW_HEIGHT - listScroll.offset();
                boolean selected = spot.equals(selectedFarmSpot);
                drawListRow(canvas, new UiBounds(x, rowY, width - 8, FARM_SPOT_ROW_HEIGHT - 4), selected);
                int visiblePreviewCount = farmSpotVisiblePreviewCount(previews.size());
                float previewWidth = visiblePreviewCount == 0
                        ? 0
                        : visiblePreviewCount * FARM_SPOT_ICON_SIZE + (visiblePreviewCount - 1) * 3 + 8;
                float textWidth = Math.max(1, width - 32 - previewWidth);
                drawText(canvas, UiKit.fit(spot.name(), textWidth, 13, true), x + 14, rowY + 13, 13,
                        color(TEXT_PRIMARY), LEFT, true);
                drawText(canvas, UiKit.fit(spot.coordinates(), textWidth, 10, false), x + 14, rowY + 29, 10, color(TEXT_MUTED),
                        LEFT, false);
                int labelIndex = farmSpotLabelIndex(previews.size(), previewRotationTimeMs);
                if (labelIndex >= 0) {
                    Entry label = previews.get(labelIndex);
                    Color labelColor = label.ingredient() == null
                            ? color(TEXT_SECONDARY)
                            : tierColor(label.ingredient().tier());
                    drawText(canvas, UiKit.fit(label.name(), textWidth, 9, false), x + 14, rowY + 43, 9, labelColor,
                            LEFT, false);
                }
                float previewX = x + width - 13
                        - visiblePreviewCount * FARM_SPOT_ICON_SIZE
                        - Math.max(0, visiblePreviewCount - 1) * 3;
                float previewY = rowY + (FARM_SPOT_ROW_HEIGHT - 4 - FARM_SPOT_ICON_SIZE) / 2f;
                for (int previewSlot = 0; previewSlot < visiblePreviewCount; previewSlot++) {
                    int previewIndex =
                            farmSpotPreviewIndex(previews.size(), previewSlot, previewRotationTimeMs);
                    drawFarmSpotIngredientPreview(
                            canvas,
                            previews.get(previewIndex),
                            previewX + previewSlot * (FARM_SPOT_ICON_SIZE + 3),
                            previewY,
                            FARM_SPOT_ICON_SIZE,
                            rowsTop,
                            rowsTop + rowsHeight);
                }
            }
        } finally {
            canvas.resetScissor();
        }
        drawScrollbar(canvas, new UiBounds(x + width - 5, rowsTop, SCROLLBAR_WIDTH, rowsHeight), listScroll);
    }

    static int farmSpotVisiblePreviewCount(int previewCount) {
        return Math.min(FARM_SPOT_PREVIEW_LIMIT, Math.max(0, previewCount));
    }

    static int farmSpotPreviewIndex(int previewCount, int previewSlot, long timeMs) {
        int visibleCount = farmSpotVisiblePreviewCount(previewCount);
        if (previewSlot < 0 || previewSlot >= visibleCount) {
            return -1;
        }
        int startIndex = previewCount > FARM_SPOT_PREVIEW_LIMIT
                ? (int) Math.floorMod(timeMs / FARM_SPOT_PREVIEW_ROTATION_MS, previewCount)
                : 0;
        return (startIndex + previewSlot) % previewCount;
    }

    static int farmSpotLabelIndex(int ingredientCount, long timeMs) {
        if (ingredientCount <= 0) {
            return -1;
        }
        return ingredientCount == 1
                ? 0
                : (int) Math.floorMod(timeMs / FARM_SPOT_PREVIEW_ROTATION_MS, ingredientCount);
    }

    private void renderFarmSpotDetail(UiCanvas canvas, float x, float y, float width, float height) {
        if (selectedFarmSpot == null) {
            emptyDetail(canvas, new UiBounds(x, y, width, height), UiKit.Icon.MAP, "Select a totem spot");
            return;
        }

        float viewportTop = y + 8;
        float viewportHeight = Math.max(0, height - 16);
        float viewportBottom = viewportTop + viewportHeight;
        float contentX = x + 16;
        float contentWidth = Math.max(1, width - 32);
        float cursorY = y + 24 - detailScroll.offset();
        canvas.scissor(x, viewportTop, width, viewportHeight);
        try {
            drawText(canvas, UiKit.fit(selectedFarmSpot.name(), contentWidth, 20, true), contentX, cursorY, 20,
                    color(TEXT_PRIMARY), LEFT, true);
            cursorY += 30;
            drawText(canvas, selectedFarmSpot.coordinates(), contentX, cursorY, 12, color(ACCENT_PRIMARY),
                    LEFT, false);
            if (selectedFarmSpot.radius() > 0) {
                drawText(canvas, selectedFarmSpot.radius() + " blocks radius", contentX + contentWidth, cursorY, 10,
                        color(TEXT_MUTED), RIGHT, false);
            }
            cursorY += 26;
            float mapButtonWidth = Math.min(150, contentWidth);
            UiBounds map = new UiBounds(contentX, cursorY, mapButtonWidth, 24);
            UiKit.action(canvas, map, "Show on map", map.contains(pointer), UiKit.Tone.PRIMARY, 11);
            if (map.bottom() >= viewportTop && map.y() <= viewportBottom) showFarmSpotMapHitbox = map;
            cursorY += 48;

            drawText(canvas, "Ingredients", contentX, cursorY, 12, color(ACCENT_PRIMARY), LEFT, true);
            cursorY += 14;
            for (Entry preview : farmSpotIngredientPreviews(selectedFarmSpot)) {
                UiKit.surface(canvas, new UiBounds(contentX, cursorY, contentWidth, 46), color(BACKGROUND_CONTENT_FOCUSED));
                drawFarmSpotIngredientPreview(
                        canvas,
                        preview,
                        contentX + 6,
                        cursorY + 11,
                        24,
                        viewportTop,
                        viewportBottom);
                drawText(
                        canvas,
                        UiKit.fit(preview.name(), contentWidth - 46, 12, true),
                        contentX + 38,
                        cursorY + 15,
                        12,
                        preview.ingredient() == null
                                ? color(TEXT_SECONDARY)
                                : tierColor(preview.ingredient().tier()),
                        LEFT, true);
                drawText(
                        canvas,
                        preview.ingredient() == null ? "" : UiKit.fit(preview.metadata(), contentWidth - 46, 9, false),
                        contentX + 38,
                        cursorY + 33,
                        9,
                        color(TEXT_MUTED),
                        LEFT, false);
                cursorY += 52;
            }
            cursorY += 14;
            drawText(canvas, "Mobs", contentX, cursorY, 12, color(ACCENT_PRIMARY), LEFT, true);
            cursorY += 21;
            String mobs = selectedFarmSpot.mobs().isEmpty()
                    ? "No mobs listed"
                    : String.join(", ", selectedFarmSpot.mobs());
            drawText(canvas, mobs, contentX, cursorY, 12, color(TEXT_SECONDARY),
                    LEFT, false);
            if (!selectedFarmSpot.notes().isBlank()) {
                cursorY += 32;
                drawText(canvas, "Notes", contentX, cursorY, 12, color(ACCENT_PRIMARY), LEFT, true);
                cursorY += 21;
                drawText(canvas, selectedFarmSpot.notes(), contentX, cursorY, 11, color(TEXT_MUTED),
                        LEFT, false);
            }
        } finally {
            canvas.resetScissor();
        }

        float contentBottom = cursorY + detailScroll.offset() + 16;
        detailScroll.setMax(contentBottom - viewportBottom);
        drawScrollbar(canvas, new UiBounds(x + width - 5, viewportTop, SCROLLBAR_WIDTH, viewportHeight), detailScroll);
    }

    private void renderHeaderSearch(UiCanvas canvas, GuideLayout layout) {
        boolean enabled = guideCategory == GuideCategory.INGREDIENTS;
        UiBounds search = layout.search();
        UiBounds scope = layout.scope();
        UiKit.field(canvas, search, enabled && searchFocused, enabled && search.contains(pointer));
        UiKit.icon(canvas, UiKit.Icon.SEARCH, search.x() + 11, search.centerY(), 12, color(enabled ? TEXT_MUTED : TEXT_DISABLED));
        String value = searchQuery.isEmpty() ? "Search" : searchQuery;
        String visible = UiKit.fit(value, search.width() - 26, 11, false);
        boolean selected = enabled && searchQuerySelected && !searchQuery.isEmpty();
        if (selected) {
            float selectionWidth = UiRenderer.measureText(visible, UiRenderer.FONT, 11).width();
            canvas.fillRect(search.x() + 19, search.y() + 2, selectionWidth + 4, search.height() - 4, color(ACCENT_PRIMARY));
        }
        UiKit.label(canvas, visible, search.x() + 21, search.centerY(), 11, selected ? UiKit.contrast(color(ACCENT_PRIMARY))
                : color(!enabled || searchQuery.isEmpty() ? TEXT_MUTED : TEXT_PRIMARY), LEFT, false);
        DropdownMenu.trigger(canvas, scope.x(), scope.y(), scope.width(), scope.height(), searchScope.label(),
                searchScopeDropdownOpen, enabled, pointer.x(), pointer.y());
        canvas.fillRect(scope.x(), scope.y() + 3, 1, scope.height() - 6, color(ACCENT_DIVIDER));
    }

    static UiBounds searchScopeMenuBounds(GuideLayout layout) {
        UiBounds scope = layout.scope();
        return new UiBounds(scope.x(), scope.y() + scope.height(), scope.width(),
                SearchScope.values().length * SORT_OPTION_HEIGHT);
    }

    private void renderSearchScopeDropdown(UiCanvas canvas, GuideLayout layout) {
        if (!searchScopeDropdownOpen || guideCategory != GuideCategory.INGREDIENTS) return;
        UiBounds menu = searchScopeMenuBounds(layout);
        itemIconOverlays.removeIf(icon -> icon.x() < menu.x() + menu.width() && icon.x() + icon.size() > menu.x()
                && icon.y() < menu.y() + menu.height() && icon.y() + icon.size() > menu.y());
        DropdownMenu.list(canvas, menu.x(), menu.y(), menu.width(), SORT_OPTION_HEIGHT,
                java.util.Arrays.stream(SearchScope.values()).map(SearchScope::label).toList(),
                i -> i == searchScope.ordinal(), 0, SearchScope.values().length, pointer.x(), pointer.y());
    }

    private boolean handleSearchScopeClick(float mouseX, float mouseY, GuideLayout layout) {
        if (guideCategory != GuideCategory.INGREDIENTS) return false;
        if (layout.scope().contains(mouseX, mouseY)) {
            searchScopeDropdownOpen = !searchScopeDropdownOpen;
            searchFocused = false;
            searchQuerySelected = false;
            openSortDropdown = null;
            return true;
        }
        if (!searchScopeDropdownOpen) return false;
        UiBounds menu = searchScopeMenuBounds(layout);
        searchScopeDropdownOpen = false;
        int index = DropdownMenu.optionAt(mouseX, mouseY, menu.x(), menu.y(), menu.width(),
                SORT_OPTION_HEIGHT, SearchScope.values().length, 0);
        if (index < 0) return true;
        searchScope = SearchScope.values()[index];
        sessionSettings.setSearchScope(searchScope);
        resortVisibleIngredients();
        searchFocused = true;
        searchQuerySelected = false;
        return true;
    }

    private void renderIngredientList(UiCanvas canvas, float x, float y, float width, float height) {
        IngredientListLayout layout = ingredientListLayout(y, hasSecondarySort());
        drawSortRow(
                canvas,
                x + 9,
                layout.primarySortY(),
                width - 18,
                primarySortKey,
                primarySortDirection);
        if (hasSecondarySort()) {
            drawSortRow(
                    canvas,
                    x + 9,
                    layout.secondarySortY(),
                    width - 18,
                    secondarySortKey,
                    secondarySortDirection);
        }

        int count = visibleIngredients.size();
        String summary = count + (count == 1 ? " ingredient" : " ingredients");
        drawText(canvas, summary, x + 11, layout.summaryY(), 10, color(TEXT_MUTED), LEFT, false);

        float rowsTop = layout.rowsTop();
        float rowsHeight = Math.max(0, y + height - rowsTop - 8);
        listScroll.setMax(visibleIngredients.size() * ROW_HEIGHT - rowsHeight);
        canvas.scissor(x, rowsTop, width, rowsHeight);
        try {
            int first = Math.max(0, (int) (listScroll.offset() / ROW_HEIGHT));
            int visibleCount = (int) Math.ceil(rowsHeight / ROW_HEIGHT) + 1;
            int end = Math.min(visibleIngredients.size(), first + visibleCount);
            for (int index = first; index < end; index++) {
                IngredientGuideEntry ingredient = visibleIngredients.get(index);
                float rowY = rowsTop + index * ROW_HEIGHT - listScroll.offset();
                boolean selected = ingredient.equals(selectedIngredient);
                drawListRow(canvas, new UiBounds(x, rowY, width - 8, ROW_HEIGHT - 4), selected);
                float textWidth = width - LIST_ICON_SIZE - 38;
                drawText(canvas, UiKit.fit(ingredient.displayName(), textWidth, 13, true), x + 14, rowY + 16,
                        13, color(TEXT_PRIMARY), LEFT, true);
                String subtitle = "Lv. " + ingredient.level() + "  ·  " + tierLabel(ingredient.tier());
                drawText(canvas, UiKit.fit(subtitle, textWidth, 11, false), x + 14, rowY + 33, 11,
                        tierColor(ingredient.tier()), LEFT, false);
                CachedIngredientIcon icon = cachedItemIcon(ingredient);
                float iconX = x + width - LIST_ICON_SIZE - 13;
                float iconY = rowY + (ROW_HEIGHT - 4 - LIST_ICON_SIZE) / 2f;
                if (!icon.stack().isEmpty()) {
                    if (iconY >= rowsTop && iconY + LIST_ICON_SIZE <= rowsTop + rowsHeight) {
                        itemIconOverlays.add(new IngredientIconOverlay(
                                icon, iconX, iconY, LIST_ICON_SIZE));
                    }
                } else {
                    UiKit.icon(canvas, UiKit.Icon.INGREDIENTS, iconX + LIST_ICON_SIZE / 2f, iconY + LIST_ICON_SIZE / 2f,
                            16, tierColor(ingredient.tier()));
                }
            }
        } finally {
            canvas.resetScissor();
        }
        drawScrollbar(canvas, new UiBounds(x + width - 5, rowsTop, SCROLLBAR_WIDTH, rowsHeight), listScroll);
    }

    private void emptyDetail(UiCanvas canvas, UiBounds panel, UiKit.Icon icon, String message) {
        detailScroll.setMax(0);
        boolean showIcon = panel.height() >= 60;
        if (showIcon) UiKit.icon(canvas, icon, panel.centerX(), panel.centerY() - 12, 21, color(ACCENT_PRIMARY));
        drawText(canvas, UiKit.fit(message, panel.width() - 16, 13, true), panel.centerX(),
                panel.centerY() + (showIcon ? 12 : 0), 13, color(TEXT_PRIMARY), CENTER, true);
    }

    private void renderIngredientDetail(UiCanvas canvas, float x, float y, float width, float height) {
        if (selectedIngredient == null) {
            String message = manager.isLoading() ? "Loading ingredients…"
                    : searchQuery.isBlank() ? "No ingredients available. Try Refresh." : "No matching ingredients";
            emptyDetail(canvas, new UiBounds(x, y, width, height), UiKit.Icon.INGREDIENTS, message);
            return;
        }

        float contentX = x + 16;
        float contentWidth = Math.max(1, width - 32);
        float contentTop = y + 14;
        float viewportHeight = Math.max(0, height - 28);
        canvas.scissor(x + 1, y + 1, Math.max(0, width - 2), Math.max(0, height - 2));
        float cursorY = contentTop - detailScroll.offset();
        try {
            CachedIngredientIcon icon = cachedItemIcon(selectedIngredient);
            UiKit.surface(canvas, new UiBounds(contentX, cursorY, 58, 58), color(BACKGROUND_CONTENT_FOCUSED));
            if (!icon.stack().isEmpty()) {
                float iconX = contentX + 5;
                float iconY = cursorY + 5;
                float iconSize = 48;
                if (iconY >= y + 1 && iconY + iconSize <= y + height - 1) {
                    itemIconOverlays.add(new IngredientIconOverlay(icon, iconX, iconY, iconSize));
                }
            } else {
                UiKit.icon(canvas, UiKit.Icon.INGREDIENTS, contentX + 29, cursorY + 29, 23, tierColor(selectedIngredient.tier()));
            }

            float titleX = contentX + 70;
            drawText(canvas, UiKit.fit(selectedIngredient.displayName(), contentWidth - 70, 20, true),
                    titleX, cursorY + 14, 20, color(TEXT_PRIMARY), LEFT, true);
            String level = tierLabel(selectedIngredient.tier()) + "  ·  Combat level " + selectedIngredient.level();
            drawText(canvas, UiKit.fit(level, contentWidth - 70, 11, false),
                    titleX, cursorY + 37, 11, tierColor(selectedIngredient.tier()), LEFT, false);
            String professions = selectedIngredient.skills().isEmpty()
                    ? "No crafting professions listed"
                    : selectedIngredient.skills().stream().map(IngredientGuideScreen::titleCase).reduce((a, b) -> a + ", " + b).orElse("");
            drawText(canvas, UiKit.fit(professions, contentWidth - 70, 10, false), titleX, cursorY + 53, 10,
                    color(TEXT_MUTED), LEFT, false);
            cursorY += 74;
            cursorY = renderIngredientEffects(canvas, contentX, cursorY, contentWidth);

            int locationCount = selectedIngredient.dropSources().stream()
                    .mapToInt(source -> source.locations().size())
                    .sum();
            canvas.strokeLine(contentX, cursorY, contentX + contentWidth, cursorY, 1, color(ACCENT_DIVIDER));
            cursorY += 18;
            drawText(canvas, "Drop sources", contentX, cursorY, 12, color(ACCENT_PRIMARY), LEFT, true);
            boolean compact = contentWidth < 220;
            if (locationCount > 0) {
                if (compact) cursorY += 24;
                float buttonWidth = Math.min(108, contentWidth);
                showAllMapHitbox = new UiBounds(contentX + contentWidth - buttonWidth, cursorY - 11, buttonWidth, 22);
                UiKit.action(canvas, showAllMapHitbox, "Show all on map",
                        showAllMapHitbox.contains(pointer), UiKit.Tone.PRIMARY, 11);
            }
            cursorY += 19;
            int sourceCount = selectedIngredient.dropSources().size();
            String summary = sourceCount + (sourceCount == 1 ? " mob" : " mobs") + "  ·  "
                    + locationCount + (locationCount == 1 ? " spawn location" : " spawn locations");
            drawText(canvas, UiKit.fit(summary, contentWidth, 10, false), contentX, cursorY, 10, color(TEXT_MUTED), LEFT, false);
            cursorY += 14;

            if (selectedIngredient.dropSources().isEmpty()) {
                UiKit.surface(canvas, new UiBounds(contentX, cursorY, contentWidth, 46), color(BACKGROUND_CONTENT_FOCUSED));
                drawText(canvas, "No known drop sources.", contentX + 12, cursorY + 23,
                        11, color(TEXT_MUTED), LEFT, false);
                cursorY += 54;
            } else {
                for (int sourceIndex = 0; sourceIndex < selectedIngredient.dropSources().size(); sourceIndex++) {
                    DropSource source = selectedIngredient.dropSources().get(sourceIndex);
                    float cardHeight = source.locations().isEmpty() ? 52 : 34 + source.locations().size() * 25;
                    UiKit.surface(canvas, new UiBounds(contentX, cursorY, contentWidth, cardHeight), color(BACKGROUND_CONTENT_FOCUSED));
                    drawText(canvas, UiKit.fit(source.name(), contentWidth - 24, 13, true), contentX + 11, cursorY + 16, 13,
                            color(TEXT_PRIMARY), LEFT, true);
                    if (source.locations().isEmpty()) {
                        drawText(canvas, "Spawn coordinates unavailable", contentX + 11, cursorY + 35, 10,
                                color(TEXT_MUTED), LEFT, false);
                    } else {
                        float locationY = cursorY + 29;
                        for (int locationIndex = 0; locationIndex < source.locations().size(); locationIndex++) {
                            SpawnLocation location = source.locations().get(locationIndex);
                            UiBounds copy = new UiBounds(contentX + contentWidth - 43, locationY, 35, 21);
                            UiBounds map = new UiBounds(copy.x() - 38, locationY, 35, 21);
                            String radius = location.radius() > 0 ? "  ·  " + location.radius() + " block radius" : "";
                            String coordinates = UiKit.fit(location.coordinates() + radius, map.x() - contentX - 16, 10, false);
                            drawText(canvas, coordinates, contentX + 11, map.centerY(), 10, color(TEXT_SECONDARY), LEFT, false);
                            UiKit.action(canvas, map, "Map", map.contains(pointer), UiKit.Tone.SECONDARY, 10);
                            UiKit.action(canvas, copy, "Copy", copy.contains(pointer), UiKit.Tone.SECONDARY, 10);
                            if (map.bottom() >= y && map.y() <= y + height) {
                                locationHitboxes.add(new LocationHitbox(map, copy, markerId(sourceIndex, locationIndex), location));
                            }
                            locationY += 25;
                        }
                    }
                    cursorY += cardHeight + 8;
                }
            }
            String copied = copyFeedback.message();
            if (copied != null) {
                drawText(canvas, copied, contentX, cursorY + 7, 10, color(ACCENT_PRIMARY),
                        LEFT, false);
                cursorY += 18;
            }
        } finally {
            canvas.resetScissor();
        }
        float contentHeight = cursorY + detailScroll.offset() - contentTop;
        detailScroll.setMax(contentHeight - viewportHeight);
        drawScrollbar(canvas, new UiBounds(x + width - 5, y + 8, SCROLLBAR_WIDTH, height - 16), detailScroll);
    }

    private float renderIngredientEffects(
            UiCanvas canvas, float contentX, float cursorY, float contentWidth) {
        List<EffectLine> statLines = selectedIngredient.effects().stream()
                .map(effect -> new EffectLine(
                        effectDisplayName(effect.apiName()),
                        formatEffectRange(effect)))
                .toList();
        List<EffectLine> modifierLines = craftingModifierLines(selectedIngredient.craftingModifiers());
        int effectCount = statLines.size() + modifierLines.size();

        canvas.strokeLine(contentX, cursorY, contentX + contentWidth, cursorY, 1, color(ACCENT_DIVIDER));
        cursorY += 18;
        drawText(canvas, "Effects", contentX, cursorY, 12, color(ACCENT_PRIMARY), LEFT, true);
        drawText(canvas,
                effectCount + (effectCount == 1 ? " effect" : " effects"),
                contentX + contentWidth,
                cursorY,
                10,
                color(TEXT_MUTED),
                RIGHT, false);
        cursorY += 18;

        if (effectCount == 0) {
            UiKit.surface(canvas, new UiBounds(contentX, cursorY, contentWidth, 42), color(BACKGROUND_CONTENT_FOCUSED));
            drawText(canvas,
                    "No crafting effects.",
                    contentX + 11,
                    cursorY + 21,
                    11,
                    color(TEXT_MUTED),
                    LEFT, false);
            return cursorY + 52;
        }
        if (!modifierLines.isEmpty()) {
            cursorY = renderEffectGroup(canvas, contentX, cursorY, contentWidth, modifierLines);
        }
        if (!statLines.isEmpty()) {
            if (!modifierLines.isEmpty()) {
                cursorY += 10;
            }
            cursorY = renderEffectGroup(canvas, contentX, cursorY, contentWidth, statLines);
        }
        return cursorY + 10;
    }

    private float renderEffectGroup(
            UiCanvas canvas,
            float x,
            float y,
            float width,
            List<EffectLine> lines) {
        float rowHeight = 22;
        float cardHeight = 8 + lines.size() * rowHeight;
        UiKit.surface(canvas, new UiBounds(x, y, width, cardHeight), color(BACKGROUND_CONTENT_FOCUSED));
        for (int index = 0; index < lines.size(); index++) {
            EffectLine line = lines.get(index);
            float rowY = y + 4 + index * rowHeight;
            if (index > 0) {
                canvas.strokeLine(x + 9, rowY, x + width - 9, rowY, 1, color(ACCENT_DIVIDER));
            }
            float valueWidth = UiRenderer.measureText(line.value(), UiRenderer.BOLD, 10).width();
            String label = UiKit.fit(line.label(), width - valueWidth - 26, 10, false);
            float center = rowY + rowHeight / 2f;
            drawText(canvas, label, x + 10, center, 10, color(TEXT_SECONDARY), LEFT, false);
            drawText(canvas, line.value(), x + width - 10, center, 10, color(TEXT_PRIMARY), RIGHT, true);
        }
        return y + cardHeight;
    }

    private static List<EffectLine> craftingModifierLines(CraftingModifiers modifiers) {
        List<EffectLine> lines = new ArrayList<>();
        if (modifiers.duration() != 0) {
            lines.add(new EffectLine(
                    "Consumable duration",
                    formatSigned(modifiers.duration()) + " sec"));
        }
        if (modifiers.charges() != 0) {
            lines.add(new EffectLine(
                    "Consumable charges",
                    formatSigned(modifiers.charges())));
        }
        if (modifiers.durability() != 0) {
            lines.add(new EffectLine(
                    "Item durability",
                    formatSigned(modifiers.durability())));
        }
        for (Modifier requirement : modifiers.requirements()) {
            lines.add(new EffectLine(
                    effectDisplayName(requirement.apiName()),
                    formatSigned(requirement.value())));
        }
        for (Modifier position : modifiers.positions()) {
            lines.add(new EffectLine(
                    "Effectiveness: " + positionLabel(position.apiName()),
                    formatSigned(position.value()) + "%"));
        }
        return List.copyOf(lines);
    }

    private static String formatEffectRange(Effect effect) {
        String unit = effectUnit(effect.apiName());
        if (effect.min() == effect.max()) {
            return formatSigned(effect.min()) + unit;
        }
        return formatSigned(effect.min()) + " to " + formatSigned(effect.max()) + unit;
    }

    private static String effectUnit(String apiName) {
        return switch (apiName) {
            case "lifeSteal", "manaSteal", "poison" -> "/3s";
            case "healthRegenRaw", "manaRegen" -> "/5s";
            case "rawAttackSpeed" -> " tier";
            case "jumpHeight", "mainAttackRange" -> "";
            default -> apiName.startsWith("raw") || apiName.endsWith("Raw") ? "" : "%";
        };
    }

    private static String effectDisplayName(String apiName) {
        if (apiName == null || apiName.isBlank()) {
            return "Unknown effect";
        }
        String special = switch (apiName) {
            case "combatExperience" -> "Combat XP Bonus";
            case "gatherXpBonus" -> "Gathering XP Bonus";
            case "gatherSpeed" -> "Gathering Speed";
            default -> null;
        };
        if (special != null) {
            return special;
        }
        String normalized = apiName;
        if (normalized.startsWith("raw")
                && normalized.length() > 3
                && Character.isUpperCase(normalized.charAt(3))) {
            normalized = normalized.substring(3);
        }
        if (normalized.endsWith("Raw") && normalized.length() > 3) {
            normalized = normalized.substring(0, normalized.length() - 3);
        }
        normalized = normalized
                .replaceAll("([a-z0-9])([A-Z])", "$1 $2")
                .replace('_', ' ');
        String[] words = normalized.split("\\s+");
        StringBuilder displayName = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (!displayName.isEmpty()) {
                displayName.append(' ');
            }
            displayName.append(word.equalsIgnoreCase("xp")
                    ? "XP"
                    : Character.toUpperCase(word.charAt(0)) + word.substring(1));
        }
        return displayName.toString();
    }

    private static String positionLabel(String apiName) {
        return switch (apiName) {
            case "left" -> "left";
            case "right" -> "right";
            case "above" -> "above";
            case "under" -> "under";
            case "touching" -> "touching";
            case "notTouching" -> "not touching";
            default -> effectDisplayName(apiName).toLowerCase(Locale.ROOT);
        };
    }

    private static String formatSigned(int value) {
        return value > 0 ? "+" + value : Integer.toString(value);
    }

    private void refreshVisibleIngredients() {
        IngredientGuideManager.Snapshot snapshot = manager.snapshot();
        if (snapshot.version() == observedSnapshotVersion && searchQuery.equals(observedQuery)) {
            return;
        }
        String selectedName = selectedIngredient == null ? null : selectedIngredient.internalName();
        visibleIngredients = sortedFilteredIngredients(snapshot);
        selectedIngredient = visibleIngredients.stream()
                .filter(ingredient -> ingredient.internalName().equals(selectedName))
                .findFirst()
                .orElse(visibleIngredients.isEmpty() ? null : visibleIngredients.getFirst());
        observedSnapshotVersion = snapshot.version();
        observedQuery = searchQuery;
        listScroll.reset();
        detailScroll.reset();
    }

    private List<Entry> farmSpotIngredientPreviews(IngredientFarmSpot spot) {
        refreshFarmSpotIngredientLookup();
        return IngredientFarmSpotDisplay.resolve(
                spot,
                name -> cachedFarmSpotIngredientsByName.get(name.toLowerCase(Locale.ROOT)));
    }

    private void refreshFarmSpotIngredientLookup() {
        IngredientGuideManager.Snapshot snapshot = manager.snapshot();
        if (snapshot.version() == cachedFarmSpotIngredientSnapshotVersion) {
            return;
        }
        Map<String, IngredientGuideEntry> ingredientsByName = new HashMap<>();
        for (IngredientGuideEntry ingredient : snapshot.ingredients()) {
            ingredientsByName.put(ingredient.displayName().toLowerCase(Locale.ROOT), ingredient);
            ingredientsByName.put(ingredient.internalName().toLowerCase(Locale.ROOT), ingredient);
        }
        cachedFarmSpotIngredientsByName = Map.copyOf(ingredientsByName);
        cachedFarmSpotIngredientSnapshotVersion = snapshot.version();
    }

    private void drawFarmSpotIngredientPreview(
            UiCanvas canvas,
            Entry preview,
            float x,
            float y,
            float size,
            float viewportTop,
            float viewportBottom) {
        if (preview.ingredient() == null) {
            UiKit.icon(canvas, UiKit.Icon.INGREDIENTS, x + size / 2f, y + size / 2f, size * 0.58f, color(TEXT_MUTED));
            return;
        }
        CachedIngredientIcon icon = cachedItemIcon(preview.ingredient());
        if (!icon.stack().isEmpty()) {
            if (y >= viewportTop && y + size <= viewportBottom) {
                itemIconOverlays.add(new IngredientIconOverlay(icon, x, y, size));
            }
            return;
        }
        UiKit.icon(canvas, UiKit.Icon.INGREDIENTS, x + size / 2f, y + size / 2f, size * 0.58f,
                tierColor(preview.ingredient().tier()));
    }

    private CachedIngredientIcon cachedItemIcon(IngredientGuideEntry ingredient) {
        return itemIconCache.computeIfAbsent(ingredient.icon().cacheKey(), ignored -> {
            ItemStack stack = IngredientItemIconFactory.create(ingredient.icon());
            var skinProfile = IngredientItemIconFactory.skinProfile(ingredient.icon());
            Supplier<PlayerSkin> skinLookup = skinProfile == null
                    ? null
                    : SeqClient.mc.getSkinManager().createLookup(skinProfile, false);
            return new CachedIngredientIcon(stack, skinLookup);
        });
    }

    @Override
    public void renderMinecraftGuiOverlay(GuiGraphics guiGraphics, UiRenderMetrics metrics) {
        if (itemIconOverlays.isEmpty()) {
            return;
        }
        float guiUnitsPerUiUnit = metrics.pixelRatio() / (float) metrics.minecraftGuiScale();
        for (IngredientIconOverlay overlay : itemIconOverlays) {
            float itemScale = overlay.size() * guiUnitsPerUiUnit / 16f;
            guiGraphics.pose().pushMatrix();
            try {
                guiGraphics.pose().translate(
                        overlay.x() * guiUnitsPerUiUnit,
                        overlay.y() * guiUnitsPerUiUnit);
                guiGraphics.pose().scale(itemScale, itemScale);
                if (overlay.icon().skinLookup() != null) {
                    PlayerFaceRenderer.draw(guiGraphics, overlay.icon().skinLookup().get(), 0, 0, 16);
                } else {
                    guiGraphics.renderItem(overlay.icon().stack(), 0, 0);
                }
            } finally {
                guiGraphics.pose().popMatrix();
            }
        }
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() != 0) {
            return super.mouseClicked(click, outsideScreen);
        }
        UiPointer at = UiPointer.at(click);
        float mx = at.x();
        float my = at.y();
        float screenWidth = MinecraftUiRenderer.screenWidth();
        float screenHeight = MinecraftUiRenderer.screenHeight();
        if (SequoiaSidebarNavigation.click(at, screenHeight,
                SequoiaSidebarNavigation.Destination.INGREDIENTS, parent)) return true;
        GuideLayout guide = currentLayout(screenWidth, screenHeight);
        float panelTop = guide.list().y();
        float panelHeight = guide.list().height();
        float listWidth = guide.list().width();
        float listX = guide.list().x();
        float detailX = guide.detail().x();
        float detailWidth = guide.detail().width();

        if (handleSearchScopeClick(mx, my, guide)) return true;
        if (guide.category().contains(mx, my)) {
            GuideCategory nextCategory = mx < guide.category().x() + guide.category().width() / 2
                    ? GuideCategory.INGREDIENTS
                    : GuideCategory.TOTEM_SPOTS;
            if (nextCategory != guideCategory) {
                guideCategory = nextCategory;
                searchScopeDropdownOpen = false;
                searchFocused = false;
                searchQuerySelected = false;
                listScroll.reset();
                detailScroll.reset();
                listScroll.release();
                detailScroll.release();
                openSortDropdown = null;
            }
            return true;
        }
        if (guide.refresh().contains(mx, my)) {
            openSortDropdown = null;
            manager.requestRefresh(true);
            return true;
        }

        if (guideCategory == GuideCategory.TOTEM_SPOTS) {
            searchFocused = false;
            float rowsTop = panelTop + 32;
            float rowsHeight = Math.max(0, panelHeight - 40);
            if (listScroll.startDrag(at, scrollGrab(new UiBounds(listX + listWidth - 5, rowsTop,
                    SCROLLBAR_WIDTH, rowsHeight)))) {
                return true;
            }
            if (new UiBounds(listX, rowsTop, listWidth, rowsHeight).contains(mx, my)) {
                int index = (int) ((my - rowsTop + listScroll.offset()) / FARM_SPOT_ROW_HEIGHT);
                List<IngredientFarmSpot> spots = IngredientFarmSpotCatalog.all();
                if (index >= 0 && index < spots.size()) {
                    IngredientFarmSpot nextSpot = spots.get(index);
                    if (!nextSpot.equals(selectedFarmSpot)) {
                        selectedFarmSpot = nextSpot;
                        detailScroll.reset();
                    }
                    return true;
                }
            }
            if (detailScroll.startDrag(at, scrollGrab(detailTrack(guide)))) return true;
            if (!guide.detail().contains(mx, my)) return true;
            if (showFarmSpotMapHitbox != null && showFarmSpotMapHitbox.contains(mx, my)) {
                openFarmSpotMap();
                return true;
            }
            return super.mouseClicked(click, outsideScreen);
        }

        if (guide.search().contains(mx, my)) {
            openSortDropdown = null;
            searchFocused = true;
            searchQuerySelected = false;
            return true;
        }
        searchFocused = false;
        searchQuerySelected = false;

        IngredientListLayout layout = ingredientListLayout(panelTop, hasSecondarySort());
        float sortX = listX + 9;
        float sortWidth = listWidth - 18;
        if (handleOpenSortDropdownClick(mx, my, sortX, sortWidth, layout)) {
            return true;
        }
        float rowsTop = layout.rowsTop();
        float rowsHeight = Math.max(0, panelTop + panelHeight - rowsTop - 8);
        if (listScroll.startDrag(at, scrollGrab(new UiBounds(listX + listWidth - 5, rowsTop,
                SCROLLBAR_WIDTH, rowsHeight)))) {
            return true;
        }
        if (detailScroll.startDrag(at, scrollGrab(detailTrack(guide)))) {
            return true;
        }

        if (new UiBounds(sortX, layout.primarySortY(), sortWidth, SORT_ROW_HEIGHT).contains(mx, my)) {
            if (mx >= sortX + sortWidth - SORT_DIRECTION_WIDTH) {
                primarySortDirection = primarySortDirection.toggled();
                openSortDropdown = null;
            } else {
                openSortDropdown = SortDropdown.PRIMARY;
                return true;
            }
            saveSortSettings();
            resortVisibleIngredients();
            return true;
        }
        if (hasSecondarySort()
                && new UiBounds(sortX, layout.secondarySortY(), sortWidth, SORT_ROW_HEIGHT).contains(mx, my)) {
            if (mx >= sortX + sortWidth - SORT_DIRECTION_WIDTH) {
                secondarySortDirection = secondarySortDirection.toggled();
                openSortDropdown = null;
            } else {
                openSortDropdown = SortDropdown.SECONDARY;
                return true;
            }
            saveSortSettings();
            resortVisibleIngredients();
            return true;
        }

        if (new UiBounds(listX, rowsTop, listWidth, rowsHeight).contains(mx, my)) {
            int index = (int) ((my - rowsTop + listScroll.offset()) / ROW_HEIGHT);
            if (index >= 0 && index < visibleIngredients.size()) {
                selectedIngredient = visibleIngredients.get(index);
                detailScroll.reset();
                return true;
            }
        }
        if (!guide.detail().contains(mx, my)) return true;
        for (LocationHitbox hitbox : locationHitboxes) {
            if (hitbox.map().contains(at)) {
                openIngredientMap(hitbox.markerId());
                return true;
            }
            if (hitbox.copy().contains(at)) {
                SeqClient.mc.keyboardHandler.setClipboard(hitbox.location().coordinates());
                copyFeedback.show("Copied " + hitbox.location().coordinates(), 2_000L);
                return true;
            }
        }
        if (showAllMapHitbox != null && showAllMapHitbox.contains(mx, my)) {
            openIngredientMap(null);
            return true;
        }
        return super.mouseClicked(click, outsideScreen);
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent click) {
        boolean wasDragging = listScroll.release() | detailScroll.release();
        if (wasDragging) {
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (!listScroll.dragging() && !detailScroll.dragging()) {
            return super.mouseDragged(click, deltaX, deltaY);
        }

        GuideLayout guide = currentLayout(MinecraftUiRenderer.screenWidth(), MinecraftUiRenderer.screenHeight());
        UiPointer at = UiPointer.at(click);
        if (listScroll.dragging()) {
            float panelTop = guide.list().y();
            float panelHeight = guide.list().height();
            float rowsTop = guideCategory == GuideCategory.TOTEM_SPOTS
                    ? panelTop + 32
                    : ingredientListLayout(panelTop, hasSecondarySort()).rowsTop();
            float trackHeight = guideCategory == GuideCategory.TOTEM_SPOTS
                    ? Math.max(0, panelHeight - 40)
                    : Math.max(0, panelTop + panelHeight - rowsTop - 8);
            listScroll.drag(at, new UiBounds(guide.list().x() + guide.list().width() - 5, rowsTop,
                    SCROLLBAR_WIDTH, trackHeight));
        } else {
            detailScroll.drag(at, detailTrack(guide));
        }
        return true;
    }

    private void openIngredientMap(String selectedMarkerId) {
        if (selectedIngredient == null) {
            return;
        }
        List<MapFocus.Marker> markers = new ArrayList<>();
        for (int sourceIndex = 0; sourceIndex < selectedIngredient.dropSources().size(); sourceIndex++) {
            DropSource source = selectedIngredient.dropSources().get(sourceIndex);
            for (int locationIndex = 0; locationIndex < source.locations().size(); locationIndex++) {
                SpawnLocation location = source.locations().get(locationIndex);
                markers.add(new MapFocus.Marker(
                        markerId(sourceIndex, locationIndex),
                        selectedIngredient.displayName(),
                        source.name(),
                        location.x(),
                        location.y(),
                        location.z(),
                        location.radius()));
            }
        }
        if (!markers.isEmpty()) {
            SeqClient.mc.setScreen(new WorldMapScreen(
                    this,
                    new MapFocus(selectedIngredient.displayName(), markers, selectedMarkerId),
                    IngredientItemIconFactory.create(selectedIngredient.icon()),
                    IngredientItemIconFactory.skinProfile(selectedIngredient.icon())));
        }
    }

    private void openFarmSpotMap() {
        if (selectedFarmSpot != null) {
            SeqClient.mc.setScreen(new WorldMapScreen(this, selectedFarmSpot));
        }
    }

    private static String markerId(int sourceIndex, int locationIndex) {
        return sourceIndex + ":" + locationIndex;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (searchScopeDropdownOpen) return true;
        UiPointer at = UiPointer.at(mouseX, mouseY);
        float mx = at.x();
        float my = at.y();
        GuideLayout guide = currentLayout(MinecraftUiRenderer.screenWidth(), MinecraftUiRenderer.screenHeight());
        if (guide.list().contains(mx, my)) {
            listScroll.scrollBy(-(float) scrollY * SCROLL_STEP);
        } else if (guide.detail().contains(mx, my)) {
            detailScroll.scrollBy(-(float) scrollY * SCROLL_STEP);
        } else {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        return true;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent keyEvent) {
        int key = keyEvent.key();
        if (key == GLFW.GLFW_KEY_ESCAPE && searchScopeDropdownOpen) {
            searchScopeDropdownOpen = false;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && openSortDropdown != null) {
            openSortDropdown = null;
            return true;
        }
        if (searchFocused) {
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                searchFocused = false;
                searchQuerySelected = false;
                return true;
            }
            boolean shortcutModifier =
                    (keyEvent.modifiers() & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0;
            if (shortcutModifier && key == GLFW.GLFW_KEY_A) {
                searchQuerySelected = !searchQuery.isEmpty();
                return true;
            }
            if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (searchQuerySelected) {
                    searchQuery = "";
                } else if (!searchQuery.isEmpty()) {
                    searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
                }
                searchQuerySelected = false;
                return true;
            }
            if (shortcutModifier && key == GLFW.GLFW_KEY_V) {
                String clipboard = SeqClient.mc.keyboardHandler.getClipboard();
                if (clipboard != null) {
                    String pastedText = clipboard.replaceAll("\\p{Cntrl}", "");
                    searchQuery = searchQuerySelected ? pastedText : searchQuery + pastedText;
                    if (searchQuery.length() > 80) {
                        searchQuery = searchQuery.substring(0, 80);
                    }
                }
                searchQuerySelected = false;
                return true;
            }
            return true;
        }
        if (guideCategory == GuideCategory.INGREDIENTS && key == GLFW.GLFW_KEY_SLASH) {
            searchScopeDropdownOpen = false;
            searchFocused = true;
            searchQuerySelected = false;
            return true;
        }
        return super.keyPressed(keyEvent);
    }

    @Override
    public boolean charTyped(@NotNull CharacterEvent characterEvent) {
        if (!searchFocused) {
            return super.charTyped(characterEvent);
        }
        String typedText = TextInputHelper.getTypedText(characterEvent);
        if (typedText != null) {
            if (searchQuerySelected) {
                searchQuery = "";
            }
            if (searchQuery.length() + typedText.length() <= 80) {
                searchQuery += typedText;
            }
            searchQuerySelected = false;
        }
        return true;
    }

    @Override
    public void onClose() {
        SeqClient.mc.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void drawGuideCategoryControl(UiCanvas canvas, UiBounds bounds) {
        float segmentWidth = bounds.width() / 2f;
        for (GuideCategory category : GuideCategory.values()) {
            UiBounds segment = new UiBounds(bounds.x() + category.ordinal() * segmentWidth, bounds.y(),
                    segmentWidth, bounds.height());
            UiKit.action(canvas, segment.inset(1, 0), category.label(), segment.contains(pointer),
                    guideCategory == category ? UiKit.Tone.PRIMARY : UiKit.Tone.SECONDARY, 11);
        }
    }

    private void drawSortRow(
            UiCanvas canvas,
            float x,
            float y,
            float width,
            SortKey key,
            SortDirection direction) {
        float keyWidth = Math.max(1, width - SORT_DIRECTION_WIDTH);
        UiBounds order = new UiBounds(x + keyWidth, y, SORT_DIRECTION_WIDTH, SORT_ROW_HEIGHT);
        UiKit.surface(canvas, order, color(order.contains(pointer) ? CONTROL_INPUT_HOVER : CONTROL_INPUT));
        boolean open = openSortDropdown != null &&
                (openSortDropdown == SortDropdown.PRIMARY ? primarySortKey : secondarySortKey) == key;
        DropdownMenu.trigger(canvas, x, y, keyWidth, SORT_ROW_HEIGHT, key.label(), open, true, pointer.x(), pointer.y());
        UiKit.icon(canvas, direction == SortDirection.ASCENDING ? UiKit.Icon.UP : UiKit.Icon.DOWN,
                order.x() + 10, order.centerY(), 11, color(ACCENT_PRIMARY));
        drawText(canvas, direction.label(), order.x() + 18, order.centerY(), 9, color(TEXT_SECONDARY), LEFT, false);
    }

    private UiBounds sortMenuBounds(float x, float width, IngredientListLayout layout) {
        if (openSortDropdown == null || (openSortDropdown == SortDropdown.SECONDARY && !hasSecondarySort())) return null;
        float anchor = openSortDropdown == SortDropdown.PRIMARY ? layout.primarySortY() : layout.secondarySortY();
        return new UiBounds(x, anchor + SORT_ROW_HEIGHT, Math.max(1, width - SORT_DIRECTION_WIDTH),
                sortOptions(openSortDropdown).size() * SORT_OPTION_HEIGHT);
    }

    private void drawOpenSortDropdown(
            UiCanvas canvas, float x, float width, IngredientListLayout layout) {
        if (openSortDropdown == null
                || (openSortDropdown == SortDropdown.SECONDARY && !hasSecondarySort())) {
            return;
        }
        float menuWidth = Math.max(1, width - SORT_DIRECTION_WIDTH);
        float anchorY = openSortDropdown == SortDropdown.PRIMARY
                ? layout.primarySortY()
                : layout.secondarySortY();
        float menuY = anchorY + SORT_ROW_HEIGHT;
        List<SortKey> options = sortOptions(openSortDropdown);
        SortKey selectedKey = openSortDropdown == SortDropdown.PRIMARY ? primarySortKey : secondarySortKey;
        float menuBottom = menuY + options.size() * SORT_OPTION_HEIGHT;
        itemIconOverlays.removeIf(icon -> icon.x() < x + menuWidth && icon.x() + icon.size() > x
                && icon.y() < menuBottom && icon.y() + icon.size() > menuY);
        DropdownMenu.list(canvas, x, menuY, menuWidth, SORT_OPTION_HEIGHT,
                options.stream().map(SortKey::label).toList(), i -> options.get(i) == selectedKey,
                0, options.size(), pointer.x(), pointer.y());
    }

    private boolean handleOpenSortDropdownClick(
            float mouseX,
            float mouseY,
            float x,
            float width,
            IngredientListLayout layout) {
        if (openSortDropdown == null) {
            return false;
        }
        if (openSortDropdown == SortDropdown.SECONDARY && !hasSecondarySort()) {
            openSortDropdown = null;
            return false;
        }
        float menuWidth = Math.max(1, width - SORT_DIRECTION_WIDTH);
        float anchorY = openSortDropdown == SortDropdown.PRIMARY
                ? layout.primarySortY()
                : layout.secondarySortY();
        if (new UiBounds(x, anchorY, menuWidth, SORT_ROW_HEIGHT).contains(mouseX, mouseY)) {
            openSortDropdown = null;
            return true;
        }
        List<SortKey> options = sortOptions(openSortDropdown);
        float menuY = anchorY + SORT_ROW_HEIGHT;
        float menuHeight = options.size() * SORT_OPTION_HEIGHT;
        if (!new UiBounds(x, menuY, menuWidth, menuHeight).contains(mouseX, mouseY)) {
            openSortDropdown = null;
            return false;
        }
        int optionIndex = DropdownMenu.optionAt(mouseX, mouseY, x, menuY, menuWidth,
                SORT_OPTION_HEIGHT, options.size(), 0);
        if (optionIndex < 0 || optionIndex >= options.size()) {
            return true;
        }
        applySortSelection(openSortDropdown, options.get(optionIndex));
        openSortDropdown = null;
        saveSortSettings();
        resortVisibleIngredients();
        return true;
    }

    private void applySortSelection(SortDropdown dropdown, SortKey selectedKey) {
        if (dropdown == SortDropdown.SECONDARY) {
            secondarySortKey = selectedKey;
            return;
        }
        SortKey previousPrimary = primarySortKey;
        primarySortKey = selectedKey;
        if (primarySortKey == secondarySortKey && primarySortKey != SortKey.ALPHABETICAL) {
            secondarySortKey = previousPrimary == primarySortKey
                    ? firstSortKeyOtherThan(primarySortKey)
                    : previousPrimary;
        }
    }

    private List<SortKey> sortOptions(SortDropdown dropdown) {
        List<SortKey> options = new ArrayList<>();
        for (SortKey key : SortKey.values()) {
            if (dropdown == SortDropdown.PRIMARY || key != primarySortKey) {
                options.add(key);
            }
        }
        return options;
    }

    private static SortKey firstSortKeyOtherThan(SortKey excluded) {
        for (SortKey key : SortKey.values()) {
            if (key != excluded) {
                return key;
            }
        }
        return excluded;
    }

    private boolean hasSecondarySort() {
        return primarySortKey != SortKey.ALPHABETICAL;
    }

    private List<IngredientGuideEntry> sortedFilteredIngredients(IngredientGuideManager.Snapshot snapshot) {
        return IngredientGuideManager.sort(
                IngredientGuideManager.filter(snapshot.ingredients(), searchQuery, searchScope),
                primarySortKey,
                primarySortDirection,
                secondarySortKey,
                secondarySortDirection);
    }

    private void saveSortSettings() {
        sessionSettings.setSortOrder(
                primarySortKey,
                primarySortDirection,
                secondarySortKey,
                secondarySortDirection);
    }

    private void resortVisibleIngredients() {
        String selectedName = selectedIngredient == null ? null : selectedIngredient.internalName();
        visibleIngredients = sortedFilteredIngredients(manager.snapshot());
        selectedIngredient = visibleIngredients.stream()
                .filter(ingredient -> ingredient.internalName().equals(selectedName))
                .findFirst()
                .orElse(visibleIngredients.isEmpty() ? null : visibleIngredients.getFirst());
        listScroll.reset();
    }

    private static IngredientListLayout ingredientListLayout(float panelY, boolean showSecondarySort) {
        float primarySortY = panelY;
        float secondarySortY = primarySortY + SORT_ROW_HEIGHT + SORT_ROW_GAP;
        float finalSortY = showSecondarySort ? secondarySortY : primarySortY;
        float summaryY = finalSortY + SORT_ROW_HEIGHT + 11;
        return new IngredientListLayout(primarySortY, secondarySortY, summaryY, summaryY + 12);
    }

    private void drawScrollbar(UiCanvas canvas, UiBounds track, ScrollPane pane) {
        ScrollPane.Bar bar = pane.bar(track);
        if (bar == null) {
            return;
        }
        boolean interactive = pane.dragging() || scrollGrab(track).contains(pointer);
        float visualWidth = interactive ? 5 : SCROLLBAR_WIDTH;
        float visualX = track.x() - (visualWidth - SCROLLBAR_WIDTH) / 2f;
        canvas.fillRect(visualX, track.y(), visualWidth, track.height(), color(CONTROL_TRACK));
        canvas.fillRect(visualX, bar.thumbY(), visualWidth, bar.thumbHeight(),
                interactive ? color(ACCENT_PRIMARY_HOVER) : color(CONTROL_THUMB));
    }

    private static UiBounds scrollGrab(UiBounds track) {
        return track.inset(-(SCROLLBAR_HIT_WIDTH - SCROLLBAR_WIDTH) / 2f, 0);
    }

    private static UiBounds detailTrack(GuideLayout guide) {
        UiBounds detail = guide.detail();
        return new UiBounds(detail.x() + detail.width() - 5, detail.y() + 8, SCROLLBAR_WIDTH,
                Math.max(0, detail.height() - 16));
    }

    private void drawText(
            UiCanvas canvas,
            String text,
            float x,
            float y,
            float size,
            Color textColor,
            UiCanvas.HorizontalAlign horizontalAlign,
            boolean bold) {
        if (coveredBySortMenu != null) {
            float textWidth = UiRenderer.measureText(text, bold ? UiRenderer.BOLD : UiRenderer.FONT, size).width();
            float left = x - switch (horizontalAlign) {
                case CENTER -> textWidth / 2;
                case RIGHT -> textWidth;
                default -> 0;
            };
            float top = y - size / 2;
            if (left < coveredBySortMenu.x() + coveredBySortMenu.width() && left + textWidth > coveredBySortMenu.x()
                    && top < coveredBySortMenu.y() + coveredBySortMenu.height() && top + size > coveredBySortMenu.y()) return;
        }
        UiKit.label(canvas, text, x, y, size, textColor, horizontalAlign, bold);
    }

    private static Color tierColor(int tier) {
        return TIER_COLORS[Math.max(0, Math.min(TIER_COLORS.length - 1, tier))];
    }

    private static String tierLabel(int tier) {
        return "Tier " + Math.max(0, Math.min(3, tier));
    }

    private static String titleCase(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String normalized = value.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(normalized.charAt(0)) + normalized.substring(1);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private record CachedIngredientIcon(ItemStack stack, Supplier<PlayerSkin> skinLookup) {}

    private record IngredientIconOverlay(
            CachedIngredientIcon icon, float x, float y, float size) {}

    private record EffectLine(String label, String value) {}

    private record LocationHitbox(UiBounds map, UiBounds copy, String markerId, SpawnLocation location) {}

    private record IngredientListLayout(
            float primarySortY, float secondarySortY, float summaryY, float rowsTop) {}

    private enum GuideCategory {
        INGREDIENTS("Ingredients"),
        TOTEM_SPOTS("Totem spots");

        private final String label;

        GuideCategory(String label) {
            this.label = label;
        }

        private String label() {
            return label;
        }
    }

    private enum SortDropdown {
        PRIMARY,
        SECONDARY
    }
}
