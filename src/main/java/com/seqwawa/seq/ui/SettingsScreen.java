package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.LightRoomTnaRange.LightRoom;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.halcyon.HalcyonRingRenderer;
import com.seqwawa.seq.managers.PrincessMode;
import com.seqwawa.seq.radiance.PingRenderer;
import com.seqwawa.seq.scroll.CraftedScrollRangeVisualiserClient;
import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.ui.widget.BooleanWidget;
import com.seqwawa.seq.ui.widget.ChoiceWidget;
import com.seqwawa.seq.ui.widget.ColorWidget;
import com.seqwawa.seq.ui.widget.EnumWidget;
import com.seqwawa.seq.ui.widget.SelectionWidget;
import com.seqwawa.seq.ui.widget.SettingWidget;
import com.seqwawa.seq.ui.widget.SliderWidget;
import com.seqwawa.seq.ui.widget.StringWidget;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;

public class SettingsScreen extends SequoiaPanelScreen {
    private static final float SIDEBAR_WIDTH = SequoiaSidebarNavigation.WIDTH;
    private static final float SIDEBAR_PADDING = SequoiaSidebarNavigation.PADDING;
    private static final float SIDEBAR_BUTTON_SPACING = SequoiaSidebarNavigation.BUTTON_SPACING;
    private static final float CATEGORY_HEIGHT = 34;
    private static final float SECTION_HEIGHT = 27;
    private static final float CATEGORY_SPACING = 6;
    private static final float PADDING = 12;
    private static final float PRINCESS_PROMPT_HEIGHT = 24;
    private static final float SCROLL_SPEED = 12;

    private record Layout(UiBounds content, UiBounds search, UiBounds theme, UiBounds hud, boolean showTitle) {}
    private record Heading(UiBounds bounds, String category, String section, boolean collapsed) {}

    private final LinkedHashMap<String, List<SettingWidget<?>>> categories = new LinkedHashMap<>();
    private final Set<String> collapsedCategories = new HashSet<>();
    private final SettingsSectionExpansion sectionExpansion = new SettingsSectionExpansion();
    private final List<Heading> headings = new ArrayList<>();
    private final ScrollPane scroll = new ScrollPane();
    private final TextField search = new TextField();
    private boolean previewingWorld;
    private final PrincessSidebarPrompt princessPrompt =
            new PrincessSidebarPrompt(new Random(), System.currentTimeMillis());

    public SettingsScreen(Screen parent) {
        super(Component.literal("Settings"), parent, SequoiaSidebarNavigation.Destination.SETTINGS);
        buildWidgets();
        if (PrincessMode.isEnabled() && SeqClient.getPrincessRaidStatsManager() != null) {
            SeqClient.getPrincessRaidStatsManager().refresh();
        }
    }

    @Override
    public void removed() {
        for (var widgets : categories.values()) widgets.forEach(SettingWidget::onHidden);
        LightRoom.setColorPreviewActive(false);
        HalcyonRingRenderer.setColorPreviewActive(false);
        PingRenderer.setColorPreviewActive(false);
        CraftedScrollRangeVisualiserClient.setColorPreviewActive(false);
        SeqClient.configManager.save();
        super.removed();
    }

    private void buildWidgets() {
        Map<String, List<SettingWidget<?>>> temp = new LinkedHashMap<>();

        for (Setting<?> setting : SeqClient.configManager.getSettings()) {
            String category = setting.getPresentationCategory();
            SettingWidget<?> widget = createWidget(setting);
            if (widget != null) {
                temp.computeIfAbsent(category, k -> new ArrayList<>()).add(widget);
            }
        }

        categories.clear();
        sortedCategoryNames(temp.keySet()).forEach(
                category -> categories.put(category, groupWidgetsBySection(temp.get(category))));
        collapsedCategories.clear();
        collapsedCategories.addAll(categories.keySet());
    }

    static List<SettingWidget<?>> groupWidgetsBySection(List<SettingWidget<?>> widgets) {
        Map<String, List<SettingWidget<?>>> sections = new LinkedHashMap<>();
        for (SettingWidget<?> widget : widgets) {
            sections.computeIfAbsent(widget.getSetting().getSection(), key -> new ArrayList<>()).add(widget);
        }
        return sections.values().stream().flatMap(List::stream).toList();
    }

    static List<String> sortedCategoryNames(Collection<String> categoryNames) {
        if (categoryNames == null || categoryNames.isEmpty()) {
            return List.of();
        }
        return categoryNames.stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(
                                (String category) -> SettingWidget.toDisplayName(category),
                                String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private SettingWidget<?> createWidget(Setting<?> setting) {
        return switch (setting) {
            case Setting.BooleanSetting toggle -> new BooleanWidget(toggle);
            case Setting.ColorSetting color -> createColorWidget(color);
            case Setting.NumericSetting<?> number -> new SliderWidget(number);
            case Setting.ChoiceSetting choice -> new ChoiceWidget(choice);
            case Setting.EnumSetting<?> option -> new EnumWidget<>(option);
            case Setting.StringSetting text -> new StringWidget(text);
            default -> null;
        };
    }

    private ColorWidget createColorWidget(Setting.ColorSetting setting) {
        if (setting == SeqClient.lightRoomRingColorSetting) {
            return new ColorWidget(setting, LightRoom::setColorPreviewActive);
        }
        if (setting == SeqClient.halcyonRingColorSetting) {
            return new ColorWidget(setting, HalcyonRingRenderer::setColorPreviewActive);
        }
        if (setting == SeqClient.radianceMarkerColorSetting) {
            return new ColorWidget(setting, PingRenderer::setColorPreviewActive);
        }
        if (setting == SeqClient.craftedScrollRangeColorSetting) {
            return new ColorWidget(setting, CraftedScrollRangeVisualiserClient::setColorPreviewActive);
        }
        return new ColorWidget(setting, null);
    }

    private boolean matchesSearch(Setting<?> setting, String categoryName) {
        if (search.text().isEmpty())
            return true;
        String query = search.text().toLowerCase();
        String settingName = setting.getName();
        String displaySettingName = setting.getDisplayName() == null
                ? SettingWidget.toDisplayName(settingName).toLowerCase()
                : setting.getDisplayName().toLowerCase();
        String displayCategoryName = SettingWidget.toDisplayName(categoryName).toLowerCase();
        String persistedCategoryName = setting.getCategory().toLowerCase();
        String displayPersistedCategoryName = SettingWidget.toDisplayName(setting.getCategory()).toLowerCase();
        return settingName.toLowerCase().contains(query)
                || categoryName.toLowerCase().contains(query)
                || displaySettingName.contains(query)
                || displayCategoryName.contains(query)
                || persistedCategoryName.contains(query)
                || displayPersistedCategoryName.contains(query)
                || containsIgnoreCase(setting.getDescription(), query)
                || containsIgnoreCase(setting.getSection(), query);
    }

    private static boolean containsIgnoreCase(String value, String lowercaseQuery) {
        return value != null && value.toLowerCase().contains(lowercaseQuery);
    }

    @Override
    protected Screen sidebarParent() {
        return this;
    }

    @Override
    protected SequoiaSidebarNavigation.Foot sidebarFoot(float screenHeight) {
        return new SequoiaSidebarNavigation.Foot(
                settingsSidebarReserved(screenHeight, SequoiaSidebarNavigation.destinations().size(),
                        sidebarFloor(screenHeight), princessPromptAllowed()),
                profileShown(screenHeight));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (!princessPromptAllowed() && PrincessMode.isEnabled()) {
            PrincessMode.setEnabled(false);
        }
        deactivateHiddenWidgets();
        if (previewingWorld) {
            minecraft.gui.renderDeferredSubtitles();
        } else {
            super.renderBackground(graphics, mouseX, mouseY, partialTick);
        }
    }

    @Override
    protected void draw(UiCanvas canvas) {
        float screenWidth = canvas.metrics().width();
        float screenHeight = canvas.metrics().height();
        Layout layout = layout(screenWidth, screenHeight);
        if (previewingWorld) {
            float width = screenWidth - SIDEBAR_WIDTH;
            canvas.fillRect(SIDEBAR_WIDTH, 0, width, screenHeight, PixelArt.withAlpha(color(BACKGROUND_BODY), .4f));
            canvas.fillRect(SIDEBAR_WIDTH, 0, width, layout.content().y(), color(BACKGROUND_HEADER));
        } else {
            SequoiaUiStyle.drawPanelFrame(canvas, layout.content().y());
        }

        drawSidebar(canvas);
        float btnX = SIDEBAR_PADDING;
        float btnW = SIDEBAR_WIDTH - SIDEBAR_PADDING * 2;
        var sidebarLayout = settingsSidebarLayout(screenHeight, SequoiaSidebarNavigation.destinations().size());

        float floor = sidebarFloor(screenHeight);
        boolean princessPromptFits = princessPromptFits(floor, sidebarLayout.bottom());
        if (princessLeaderboardVisible()) {
            float leaderboardY = sidebarLayout.bottom() + SIDEBAR_BUTTON_SPACING;
            float leaderboardHeight = princessLeaderboardHeight(floor, sidebarLayout.bottom(), princessPromptFits);
            if (leaderboardHeight >= PrincessLeaderboardPanel.MIN_HEIGHT) {
                PrincessLeaderboardPanel.render(
                        canvas,
                        UiRenderer.FONT,
                        btnX,
                        leaderboardY,
                        btnW,
                        leaderboardHeight,
                        SeqClient.getPrincessRaidStatsManager().snapshot());
            }
        }

        if (princessPromptFits) {
            renderPrincessPrompt(canvas, screenHeight, System.currentTimeMillis());
        }

        drawHeader(canvas, layout);
        drawSettings(canvas, layout.content());
    }

    private static Layout layout(float screenWidth, float screenHeight) {
        float panelWidth = screenWidth - SIDEBAR_WIDTH;
        float width = Math.max(1, Math.min(760, panelWidth - PADDING * 2));
        float left = SIDEBAR_WIDTH + (panelWidth - width) / 2;
        boolean stacked = width < 410;
        float top = SequoiaUiStyle.HEADER_HEIGHT + (stacked ? 26 : 0);
        float controlY = (SequoiaUiStyle.HEADER_HEIGHT - 20) / 2;
        boolean showTitle = width >= 216;
        float titleWidth = showTitle ? 102 : 0;
        float buttonWidth = Math.min(84, Math.max(1, (width - titleWidth - 6) / 2));
        UiBounds hud = new UiBounds(left + width - buttonWidth, controlY, buttonWidth, 20);
        UiBounds theme = new UiBounds(hud.x() - 6 - buttonWidth, controlY, buttonWidth, 20);
        float searchWidth = stacked ? width : Math.min(224, theme.x() - left - titleWidth - 8);
        UiBounds search = new UiBounds(stacked ? left : theme.x() - 8 - searchWidth,
                stacked ? top - controlY - 20 : controlY, searchWidth, 20);
        return new Layout(new UiBounds(left, top, width, Math.max(0, screenHeight - top)),
                search, theme, hud, showTitle);
    }

    private void drawHeader(UiCanvas canvas, Layout layout) {
        float left = layout.content().x();
        float center = layout.theme().centerY();
        if (layout.showTitle()) {
            UiKit.icon(canvas, UiKit.Icon.SETTINGS, left + 9, center, 17, color(ACCENT_PRIMARY));
            UiKit.label(canvas, "Settings", left + 24, center, 17, color(TEXT_PRIMARY),
                    UiCanvas.HorizontalAlign.LEFT, true);
        }
        search.draw(canvas, layout.search(), 11,
                layout.search().width() < 116 ? "Search" : "Search settings", UiKit.Icon.SEARCH);
        UiKit.action(canvas, layout.theme(), layout.theme().width() < 76 ? "Theme" : "Theme editor",
                layout.theme().contains(pointer), UiKit.Tone.SECONDARY, 11);
        UiKit.action(canvas, layout.hud(), layout.hud().width() < 72 ? "HUD" : "HUD layout",
                layout.hud().contains(pointer), UiKit.Tone.SECONDARY, 11);
    }

    private void drawSettings(UiCanvas canvas, UiBounds content) {
        headings.clear();
        canvas.save();
        canvas.scissor(content.x(), content.y(), content.width(), content.height());
        float top = content.y() + 8 - scroll.offset();
        float cursorY = top;
        SelectionWidget<?> dropdown = openDropdown();
        boolean inList = content.contains(pointer) && dropdown == null;
        float mouseY = inList ? pointer.y() : Float.NEGATIVE_INFINITY;

        for (var entry : categories.entrySet()) {
            String category = entry.getKey();
            var filtered = shownWidgets(category, entry.getValue());
            if (filtered.isEmpty()) continue;
            boolean collapsed = isCategoryCollapsed(category);
            UiBounds header = new UiBounds(content.x(), cursorY, content.width(), CATEGORY_HEIGHT);
            drawHeading(canvas, new Heading(header, category, null, collapsed), filtered.size(), inList);
            cursorY = header.bottom();

            if (!collapsed) {
                String currentSection = null;
                for (SettingWidget<?> widget : filtered) {
                    String section = widget.getSetting().getSection();
                    boolean folded = isSectionCollapsed(category, section);
                    if (section != null && !section.equals(currentSection)) {
                        UiBounds row = new UiBounds(content.x() + 8, cursorY, content.width() - 8, SECTION_HEIGHT);
                        drawHeading(canvas, new Heading(row, category, section, folded), 0, inList);
                        cursorY = row.bottom();
                    }
                    currentSection = section;
                    if (folded) continue;

                    float inset = section == null ? 8 : 16;
                    UiBounds row = widget.layout(content.x() + inset, cursorY, content.width() - inset);
                    if (widget instanceof SelectionWidget<?> selection) {
                        selection.setViewport(content.y(), content.bottom());
                    }
                    if (row.bottom() > content.y() && row.y() < content.bottom()) {
                        if (!previewingWorld && inList && row.contains(pointer) && widget.getSetting().isEnabled()) {
                            UiKit.surface(canvas, row, color(BACKGROUND_CONTENT_FOCUSED));
                        }
                        widget.render(canvas, pointer.x(), mouseY);
                        canvas.fillRect(row.x() + 8, row.bottom() - 1, row.width() - 16, 1, color(ACCENT_DIVIDER));
                    }
                    cursorY = row.bottom();
                }
            }
            cursorY += CATEGORY_SPACING;
        }
        if (headings.isEmpty()) {
            UiKit.icon(canvas, UiKit.Icon.SEARCH, content.centerX(), content.centerY() - 15, 20, color(TEXT_MUTED));
            UiKit.label(canvas, "No matching settings", content.centerX(), content.centerY() + 9, 12,
                    color(TEXT_SECONDARY), UiCanvas.HorizontalAlign.CENTER, true);
        }
        canvas.restore();
        scroll.setMax(cursorY - top + 8 - content.height());
        scroll.draw(canvas, scrollTrack(content));
        if (dropdown != null) dropdown.renderOverlay(canvas, pointer.x(), pointer.y());
    }

    private void drawHeading(UiCanvas canvas, Heading heading, int count, boolean inList) {
        headings.add(heading);
        UiBounds row = heading.bounds();
        boolean category = heading.section() == null;
        boolean hovered = inList && row.contains(pointer) && search.text().isEmpty();
        if (category || hovered) {
            var fill = color(hovered ? BACKGROUND_CONTENT_FOCUSED
                    : heading.collapsed() ? BACKGROUND_CONTENT : ACCENT_PRIMARY_DARK);
            UiKit.surface(canvas, row, previewingWorld ? PixelArt.withAlpha(fill, .4f) : fill);
        }
        float center = row.centerY();
        float size = category ? 13 : 11;
        boolean showCount = category && row.width() >= 230;
        String title = category ? SettingWidget.toDisplayName(heading.category()) : heading.section();
        UiKit.icon(canvas, heading.collapsed() ? UiKit.Icon.RIGHT : UiKit.Icon.DOWN, row.right() - 16, center,
                category ? 14 : 11, color(heading.collapsed() ? TEXT_MUTED : ACCENT_PRIMARY));
        UiKit.label(canvas, UiKit.fit(title, Math.max(1, row.width() - (showCount ? 112 : 42)), size, true),
                row.x() + 12, center, size, color(category ? TEXT_PRIMARY : ACCENT_PRIMARY),
                UiCanvas.HorizontalAlign.LEFT, true);
        if (showCount) {
            String summary = count == 1 ? "1 setting" : count + " settings";
            UiKit.label(canvas, summary, row.right() - 34, center, 10, color(TEXT_MUTED),
                    UiCanvas.HorizontalAlign.RIGHT, false);
        }
    }

    private static UiBounds scrollTrack(UiBounds content) {
        return new UiBounds(content.right() + 5, content.y() + 6, 3, Math.max(0, content.height() - 12));
    }

    private List<SettingWidget<?>> shownWidgets(String category, List<SettingWidget<?>> widgets) {
        return widgets.stream()
                .filter(widget -> widget.getSetting().isVisible() && matchesSearch(widget.getSetting(), category))
                .toList();
    }

    private SelectionWidget<?> openDropdown() {
        for (var widgets : categories.values()) {
            for (var widget : widgets) {
                if (widget instanceof SelectionWidget<?> selection && selection.isOpen()) {
                    if (isWidgetInteractive(widget)) return selection;
                    selection.onHidden();
                }
            }
        }
        return null;
    }

    private void renderPrincessPrompt(UiCanvas canvas, float screenHeight, long nowMs) {
        if (!princessPromptAllowed()) {
            return;
        }

        float progress = princessPrompt.slideProgress(nowMs);
        if (progress <= 0f) {
            return;
        }

        float floor = sidebarFloor(screenHeight);
        float x = SIDEBAR_PADDING;
        float width = SIDEBAR_WIDTH - SIDEBAR_PADDING * 2;
        float y = princessPromptY(floor, progress);
        boolean hovered = overPrincessPrompt(pointer, floor, progress);
        canvas.save();
        canvas.scissor(0, 0, SIDEBAR_WIDTH, floor);
        UiBounds prompt = new UiBounds(x, y, width, PRINCESS_PROMPT_HEIGHT);
        UiKit.surface(canvas, prompt, color(hovered ? CONTROL_INPUT_HOVER : BACKGROUND_CONTENT));
        UiKit.label(canvas, "Princess mode", x + 7, prompt.centerY(), 10, color(TEXT_PRIMARY),
                UiCanvas.HorizontalAlign.LEFT, true);
        BooleanWidget.drawSwitch(canvas, prompt.right() - 7, prompt.centerY(), PrincessMode.isEnabled(), true, hovered);
        canvas.restore();
    }

    private static float sidebarFloor(float screenHeight) {
        return profileShown(screenHeight) ? screenHeight - SidebarProfile.reserved(screenHeight) : screenHeight;
    }

    private static boolean profileShown(float screenHeight) {
        float card = SidebarProfile.reserved(screenHeight);
        return card > 0 && profileLeavesPrincessRoom(screenHeight, SequoiaSidebarNavigation.destinations().size(),
                screenHeight - card, princessPromptAllowed(), princessLeaderboardVisible());
    }

    static boolean profileLeavesPrincessRoom(float screenHeight, int rows, float cardFloor, boolean promptAllowed,
            boolean leaderboardVisible) {
        if (!promptAllowed) return true;
        float withoutBottom = settingsSidebarLayout(screenHeight, rows, screenHeight, true).bottom();
        float withBottom = settingsSidebarLayout(screenHeight, rows, cardFloor, true).bottom();
        boolean promptWithout = princessPromptFits(screenHeight, withoutBottom);
        boolean promptWith = princessPromptFits(cardFloor, withBottom);
        if (promptWithout && !promptWith) return false;
        if (!leaderboardVisible) return true;
        boolean boardWithout = princessLeaderboardHeight(screenHeight, withoutBottom, promptWithout)
                >= PrincessLeaderboardPanel.MIN_HEIGHT;
        boolean boardWith = princessLeaderboardHeight(cardFloor, withBottom, promptWith)
                >= PrincessLeaderboardPanel.MIN_HEIGHT;
        return boardWith || !boardWithout;
    }

    static float princessLeaderboardHeight(float floor, float navigationBottom, boolean promptFits) {
        float top = navigationBottom + SIDEBAR_BUTTON_SPACING;
        float bottom = promptFits ? princessPromptY(floor, 1f) : floor - SIDEBAR_PADDING;
        return Math.min(PrincessLeaderboardPanel.HEIGHT, bottom - SIDEBAR_BUTTON_SPACING - top);
    }

    private static SequoiaSidebarNavigation.SidebarLayout settingsSidebarLayout(float screenHeight, int rows) {
        return settingsSidebarLayout(screenHeight, rows, sidebarFloor(screenHeight), princessPromptAllowed());
    }

    static SequoiaSidebarNavigation.SidebarLayout settingsSidebarLayout(
            float screenHeight, int rows, float floor, boolean promptAllowed) {
        return SequoiaSidebarNavigation.sidebarLayout(screenHeight, rows, SequoiaSidebarNavigation.BUTTON_HEIGHT,
                SIDEBAR_BUTTON_SPACING, settingsSidebarReserved(screenHeight, rows, floor, promptAllowed));
    }

    static float settingsSidebarReserved(float screenHeight, int rows, float floor, boolean promptAllowed) {
        float below = screenHeight - floor;
        if (!promptAllowed) return below;
        float withPrompt = below + SIDEBAR_PADDING + PRINCESS_PROMPT_HEIGHT;
        var layout = SequoiaSidebarNavigation.sidebarLayout(
                screenHeight, rows, SequoiaSidebarNavigation.BUTTON_HEIGHT, SIDEBAR_BUTTON_SPACING, withPrompt);
        return princessPromptFits(floor, layout.bottom()) ? withPrompt : below;
    }

    private static float princessPromptY(float floor, float progress) {
        return floor - (SIDEBAR_PADDING + PRINCESS_PROMPT_HEIGHT) * progress;
    }

    static boolean princessPromptFits(float floor, float navigationBottom) {
        return princessPromptY(floor, 1f) >= navigationBottom + SIDEBAR_BUTTON_SPACING;
    }

    private static boolean overPrincessPrompt(UiPointer at, float floor, float progress) {
        return progress > 0f && at.y() < floor && new UiBounds(SIDEBAR_PADDING, princessPromptY(floor, progress),
                SIDEBAR_WIDTH - SIDEBAR_PADDING * 2, PRINCESS_PROMPT_HEIGHT).contains(at);
    }

    private static boolean princessPromptAllowed() {
        return SeqClient.easterEggsSetting != null && SeqClient.easterEggsSetting.getValue();
    }

    private static boolean princessLeaderboardVisible() {
        return PrincessMode.isEnabled() && SeqClient.getPrincessRaidStatsManager() != null;
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() != 0 && click.button() != 1) {
            return super.mouseClicked(click, outsideScreen);
        }

        UiPointer at = UiPointer.at(click);
        float mx = at.x();
        float my = at.y();

        SelectionWidget<?> dropdown = openDropdown();
        if (dropdown != null && dropdown.mouseClicked(mx, my, click.button())) return true;

        float screenWidth = MinecraftUiRenderer.screenWidth();
        float screenHeight = MinecraftUiRenderer.screenHeight();
        Layout layout = layout(screenWidth, screenHeight);

        if (click.button() == 0) {
            if (clickSidebar(at)) return true;

            float floor = sidebarFloor(screenHeight);
            var sidebarLayout = settingsSidebarLayout(screenHeight, SequoiaSidebarNavigation.destinations().size());
            if (princessPromptAllowed() && princessPromptFits(floor, sidebarLayout.bottom())) {
                float progress = princessPrompt.slideProgress(System.currentTimeMillis());
                if (overPrincessPrompt(at, floor, progress)) {
                    boolean enabled = PrincessMode.toggle();
                    if (enabled && SeqClient.getPrincessRaidStatsManager() != null) {
                        SeqClient.getPrincessRaidStatsManager().refresh();
                    }
                    return true;
                }
            }

            if (layout.search().contains(at)) {
                search.focus();
                return true;
            }
            search.blur();

            if (layout.theme().contains(at)) {
                SeqClient.mc.setScreen(new ThemeEditorScreen(this));
                return true;
            }
            if (layout.hud().contains(at)) {
                SeqClient.mc.setScreen(new WarQueueHudEditorScreen(this));
                return true;
            }

            if (scroll.startDrag(at, scrollTrack(layout.content()).inset(-2, 0))) return true;
        }

        if (layout.content().contains(at)) {
            if (click.button() == 0) {
                for (Heading heading : headings) {
                    if (!heading.bounds().contains(at)) continue;
                    if (!search.text().isEmpty()) return true;
                    if (heading.section() != null) {
                        sectionExpansion.toggle(heading.category(), heading.section());
                    } else if (heading.collapsed()) {
                        collapsedCategories.remove(heading.category());
                    } else {
                        collapsedCategories.add(heading.category());
                    }
                    deactivateHiddenWidgets();
                    return true;
                }
            }
            for (var widgets : categories.values()) {
                for (var widget : interactiveWidgets(widgets)) {
                    if (widget.mouseClicked(mx, my, click.button())) return true;
                }
            }
        }
        return super.mouseClicked(click, outsideScreen);
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent click) {
        scroll.release();
        UiPointer at = UiPointer.at(click);

        for (List<SettingWidget<?>> widgets : categories.values()) {
            for (SettingWidget<?> widget : widgets) {
                widget.mouseReleased(at.x(), at.y(), click.button());
            }
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        UiPointer at = UiPointer.at(click);
        UiBounds content = layout(MinecraftUiRenderer.screenWidth(), MinecraftUiRenderer.screenHeight()).content();
        if (scroll.canScroll() && scroll.drag(at, scrollTrack(content))) {
            return true;
        }

        for (List<SettingWidget<?>> widgets : categories.values()) {
            for (SettingWidget<?> widget : interactiveWidgets(widgets)) {
                if (widget.mouseDragged(at.x(), at.y()))
                    return true;
            }
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        SelectionWidget<?> dropdown = openDropdown();
        if (dropdown != null && dropdown.scroll(scrollY)) return true;
        scroll.scrollBy(-(float) scrollY * SCROLL_SPEED);
        return true;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent keyEvent) {
        SelectionWidget<?> dropdown = openDropdown();
        if (dropdown != null && dropdown.keyPressed(keyEvent)) return true;
        if (search.focused()) {
            int keyCode = keyEvent.key();
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                search.blur();
            } else if (keyCode == GLFW.GLFW_KEY_BACKSPACE && search.backspace()) {
                scroll.reset();
            }
            return true;
        }

        for (List<SettingWidget<?>> widgets : categories.values()) {
            for (SettingWidget<?> widget : interactiveWidgets(widgets)) {
                if (widget.keyPressed(keyEvent))
                    return true;
            }
        }
        return super.keyPressed(keyEvent);
    }

    @Override
    public boolean charTyped(@NotNull CharacterEvent characterEvent) {
        if (openDropdown() != null) return true;
        if (search.focused()) {
            String typedText = TextInputHelper.getTypedText(characterEvent);
            if (typedText != null) {
                search.type(typedText);
                scroll.reset();
            }
            return true;
        }

        for (List<SettingWidget<?>> widgets : categories.values()) {
            for (SettingWidget<?> widget : interactiveWidgets(widgets)) {
                if (widget.charTyped(characterEvent)) {
                    return true;
                }
            }
        }
        return super.charTyped(characterEvent);
    }

    private boolean isCategoryCollapsed(String category) {
        return search.text().isEmpty() && collapsedCategories.contains(category);
    }

    private boolean isSectionCollapsed(String category, String section) {
        return sectionExpansion.isCollapsed(category, section, !search.text().isEmpty());
    }

    private boolean isWidgetInteractive(SettingWidget<?> widget) {
        Setting<?> setting = widget.getSetting();
        String category = setting.getPresentationCategory();
        return setting.isVisible()
                && !isCategoryCollapsed(category)
                && !isSectionCollapsed(category, setting.getSection())
                && matchesSearch(setting, category);
    }

    private List<SettingWidget<?>> interactiveWidgets(List<SettingWidget<?>> widgets) {
        return widgets.stream().filter(this::isWidgetInteractive).toList();
    }

    private void deactivateHiddenWidgets() {
        previewingWorld = false;
        for (List<SettingWidget<?>> widgets : categories.values()) {
            for (SettingWidget<?> widget : widgets) {
                if (!isWidgetInteractive(widget) || !widget.getSetting().isEnabled()) {
                    widget.onHidden();
                } else if (widget instanceof ColorWidget color && color.previewActive() && minecraft.level != null) {
                    previewingWorld = true;
                }
            }
        }
    }
}
