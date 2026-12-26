package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.LightRoomTnaRange.LightRoom;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.halcyon.HalcyonRingRenderer;
import com.seqwawa.seq.managers.PrincessMode;
import com.seqwawa.seq.radiance.PingRenderer;
import com.seqwawa.seq.scroll.CraftedScrollRangeVisualiserClient;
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
import java.awt.Color;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public class SettingsScreen extends SequoiaPanelScreen {
    private static final float SIDEBAR_WIDTH = SequoiaSidebarNavigation.WIDTH;
    private static final float SECTION_HEIGHT = 27;
    private static final float CATEGORY_SPACING = 2;
    private static final float PADDING = SequoiaUiStyle.CONTENT_PADDING;
    private static final float PRINCESS_PROMPT_HEIGHT = 24;
    private static final float SCROLL_SPEED = 30;

    private record Layout(UiBounds content, UiBounds search, UiBounds theme, UiBounds hud, boolean showTitle) {}
    private record Heading(UiBounds bounds, String category, String section, boolean collapsed) {}
    private record Shortcut(String title, String description, String words, Function<Screen, Screen> open) {}
    private record Results(
            String query,
            SettingsSearch<Object> search,
            Map<String, List<SettingWidget<?>>> groups,
            Set<SettingWidget<?>> widgets,
            List<Shortcut> shortcuts,
            boolean shortcutsFirst) {}

    private static final List<Shortcut> SHORTCUTS = List.of(
            new Shortcut("HUD layout", "Arrange the queue timers, TNA beams and Leaf pop-ups on your screen.",
                    "position drag place war queue beam countdown toast", HudEditorScreen::new),
            new Shortcut("Theme editor", "Copy a theme and choose your own colors.", "custom", ThemeEditorScreen::new));

    private final LinkedHashMap<String, List<SettingWidget<?>>> categories = new LinkedHashMap<>();
    private final Set<String> collapsedCategories = new HashSet<>();
    private final SettingsSectionExpansion sectionExpansion = new SettingsSectionExpansion();
    private final List<Heading> headings = new ArrayList<>();
    private final ScrollPane scroll = new ScrollPane();
    private final TextField search = new TextField();
    private final Map<Shortcut, UiBounds> shortcutRows = new LinkedHashMap<>();
    private Results results;
    private boolean previewingWorld;
    private float reveal;
    private UiBounds princessToggle;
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

    private boolean searching() {
        return !search.text().isBlank();
    }

    private Results results() {
        String query = search.text();
        if (results != null && results.query().equals(query)) return results;

        Map<Setting<?>, SettingWidget<?>> bySetting = new LinkedHashMap<>();
        List<Object> items = new ArrayList<>();
        for (var widgets : categories.values()) {
            for (var widget : widgets) {
                if (!widget.getSetting().isVisible()) continue;
                bySetting.put(widget.getSetting(), widget);
                items.add(widget);
            }
        }
        items.addAll(SHORTCUTS);
        var found = new SettingsSearch<>(query, items, SettingsScreen::searchText);
        List<SettingWidget<?>> ranked = new ArrayList<>();
        List<Shortcut> shortcuts = new ArrayList<>();
        for (Object match : found.matches()) {
            if (match instanceof SettingWidget<?> widget) ranked.add(widget);
            else shortcuts.add((Shortcut) match);
        }
        Set<SettingWidget<?>> ordered = new LinkedHashSet<>();
        for (var widget : ranked) place(widget, ranked, bySetting, ordered);
        Map<String, List<SettingWidget<?>>> groups = new LinkedHashMap<>();
        for (var widget : ordered) {
            groups.computeIfAbsent(widget.getSetting().getPresentationCategory(), key -> new ArrayList<>()).add(widget);
        }
        groups.replaceAll((category, widgets) -> groupWidgetsBySection(widgets));
        for (var widgets : categories.values()) {
            for (var widget : widgets) {
                widget.setMarks((canvas, text, x, y, size) -> drawMarks(canvas, found, text, x, y, size));
            }
        }
        results = new Results(query, found, groups, ordered, shortcuts,
                !found.matches().isEmpty() && found.matches().getFirst() instanceof Shortcut);
        return results;
    }

    static void place(SettingWidget<?> widget, List<SettingWidget<?>> ranked,
            Map<Setting<?>, SettingWidget<?>> bySetting, Set<SettingWidget<?>> ordered) {
        if (ordered.contains(widget)) return;
        SettingWidget<?> parent = bySetting.get(widget.getSetting().getParentSetting());
        if (parent != null && !widget.getSetting().isEnabled()) place(parent, ranked, bySetting, ordered);
        if (!ordered.add(widget)) return;
        for (var child : ranked) {
            if (child.getSetting().getParentSetting() == widget.getSetting()) place(child, ranked, bySetting, ordered);
        }
    }

    private static SettingsSearch.Text searchText(Object item) {
        if (item instanceof Shortcut shortcut) {
            return new SettingsSearch.Text(shortcut.title(), null, null, shortcut.description(), shortcut.words());
        }
        SettingWidget<?> widget = (SettingWidget<?>) item;
        Setting<?> setting = widget.getSetting();
        return new SettingsSearch.Text(
                widget.getDisplayName(),
                setting.getSection(),
                SettingWidget.toDisplayName(setting.getPresentationCategory()) + " "
                        + SettingWidget.toDisplayName(setting.getCategory()),
                setting.getDescription(),
                setting.getName());
    }

    private static void drawMarks(
            UiCanvas canvas, SettingsSearch<?> found, String text, float x, float y, float size) {
        Color ink = color(ACCENT_SECONDARY);
        Color fill = new Color(ink.getRed(), ink.getGreen(), ink.getBlue(), 72);
        for (var mark : found.marks(text)) {
            float right = UiRenderer.measureText(text.substring(0, mark.end()), UiRenderer.FONT, size).width();
            float width = UiRenderer.measureText(
                    text.substring(mark.start(), mark.end()), UiRenderer.FONT, size).width();
            canvas.fillRect(x + right - width - 1, y - size / 2 - 1, width + 2, size + 2, fill);
        }
    }

    private void clearResults() {
        if (results == null) return;
        results = null;
        for (var widgets : categories.values()) widgets.forEach(widget -> widget.setMarks(null));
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
        MenuSidebar menu = SequoiaSidebarNavigation.render(canvas, SequoiaSidebarNavigation.Destination.SETTINGS,
                pointer, layout.content().y(), previewingWorld);
        UiBounds board = menu.leaderboard();
        if (board.height() > 0) {
            PrincessLeaderboardPanel.render(canvas, UiRenderer.FONT, board.x(), board.y(), board.width(), board.height(),
                    SeqClient.getPrincessRaidStatsManager().snapshot());
        }
        renderPrincessPrompt(canvas, menu);
        drawHeader(canvas, layout);
        drawSettings(canvas, layout.content());
    }

    private static Layout layout(float screenWidth, float screenHeight) {
        float panelWidth = screenWidth - SIDEBAR_WIDTH;
        float width = Math.max(1, Math.min(760, panelWidth - PADDING * 2));
        float left = SIDEBAR_WIDTH + (panelWidth - width) / 2;
        boolean stacked = width < 338;
        float controlHeight = UiKit.CONTROL_HEIGHT;
        float top = SequoiaUiStyle.HEADER_HEIGHT + (stacked ? controlHeight + UiKit.GAP : 0);
        float controlY = (SequoiaUiStyle.HEADER_HEIGHT - controlHeight) / 2;
        boolean showTitle = width >= 216;
        float titleWidth = showTitle ? 84 : 0;
        float buttonWidth = Math.min(90, Math.max(1, (width - titleWidth - (stacked ? 6 : 126)) / 2));
        UiBounds hud = new UiBounds(left + width - buttonWidth, controlY, buttonWidth, controlHeight);
        UiBounds theme = new UiBounds(hud.x() - 6 - buttonWidth, controlY, buttonWidth, controlHeight);
        float searchWidth = stacked ? width : Math.min(224, theme.x() - left - titleWidth - 8);
        UiBounds search = new UiBounds(stacked ? left : theme.x() - 8 - searchWidth,
                stacked ? top - controlY - controlHeight : controlY, searchWidth, controlHeight);
        return new Layout(new UiBounds(left, top + 2, width, Math.max(0, screenHeight - top - 14)),
                search, theme, hud, showTitle);
    }

    private void drawHeader(UiCanvas canvas, Layout layout) {
        float left = layout.content().x();
        float center = layout.theme().centerY();
        if (layout.showTitle()) {
            UiKit.title(canvas, "Settings", left, center, 17, UiCanvas.HorizontalAlign.LEFT);
        }
        search.draw(canvas, layout.search(), UiKit.CONTROL_TEXT,
                layout.search().width() < 116 ? "Search" : "Search settings", true);
        UiKit.action(canvas, layout.theme(), layout.theme().width() < 90 ? "Theme" : "Theme editor",
                layout.theme().contains(pointer), UiKit.Tone.SECONDARY);
        UiKit.action(canvas, layout.hud(), layout.hud().width() < 80 ? "HUD" : "HUD layout",
                layout.hud().contains(pointer), UiKit.Tone.SECONDARY);
    }

    private void drawSettings(UiCanvas canvas, UiBounds content) {
        headings.clear();
        if (!previewingWorld) {
            UiKit.rule(canvas, content.x(), content.y() - 3, content.width());
        }
        canvas.save();
        canvas.scissor(content.x(), content.y(), content.width(), content.height());
        float top = content.y() - scroll.offset();
        float cursorY = top;
        SelectionWidget<?> dropdown = openDropdown();
        boolean inList = content.contains(pointer) && dropdown == null;
        float mouseY = inList ? pointer.y() : Float.NEGATIVE_INFINITY;

        shortcutRows.clear();
        boolean searching = searching();
        if (!searching) clearResults();
        Results shown = searching ? results() : null;
        if (searching && shown.search().closest()) {
            UiKit.label(canvas, "No setting has all of those words. These come closest.", content.x() + 8, cursorY + 10,
                    10, color(TEXT_SECONDARY), UiCanvas.HorizontalAlign.LEFT, false);
            cursorY += 22;
        }
        if (searching && shown.shortcutsFirst()) cursorY = drawShortcuts(canvas, shown, content, cursorY, inList);

        for (var entry : (searching ? shown.groups() : categories).entrySet()) {
            String category = entry.getKey();
            var filtered = entry.getValue().stream().filter(widget -> widget.getSetting().isVisible()).toList();
            if (filtered.isEmpty()) continue;
            boolean collapsed = isCategoryCollapsed(category);
            UiBounds header = new UiBounds(content.x(), cursorY, content.width(), UiKit.GROUP_HEIGHT);
            drawHeading(canvas, new Heading(header, category, null, collapsed), filtered.size(), inList);
            cursorY = header.bottom();

            float open = searching ? 1 : UiMotion.toward(List.of("settings", category), collapsed ? 0 : 1, 200);
            if (open > 0) {
                float unfolded = cursorY + canvas.metrics().snap(open < 1 ? groupHeight(category, filtered, content) * open : 0);
                int shownHeadings = headings.size();
                canvas.save();
                if (open < 1) {
                    float from = Math.max(content.y(), cursorY);
                    canvas.scissor(content.x(), from, content.width(), Math.min(content.bottom(), unfolded) - from);
                }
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

                    float inset = section == null ? 20 : 28;
                    UiBounds row = widget.layout(content.x() + inset, cursorY, content.width() - inset);
                    if (widget instanceof SelectionWidget<?> selection) {
                        selection.setViewport(content.y(), content.bottom());
                    }
                    if (row.bottom() > content.y() && row.y() < content.bottom()) {
                        if (!previewingWorld && inList && row.contains(pointer) && widget.getSetting().isEnabled()) {
                            UiKit.surface(canvas, row, color(BACKGROUND_CONTENT_FOCUSED));
                        }
                        widget.render(canvas, pointer.x(), mouseY);
                    }
                    cursorY = row.bottom();
                }
                canvas.restore();
                if (open < 1) {
                    cursorY = unfolded;
                    headings.subList(shownHeadings, headings.size()).clear();
                }
            }
            cursorY += CATEGORY_SPACING;
        }
        if (searching && !shown.shortcutsFirst()) cursorY = drawShortcuts(canvas, shown, content, cursorY, inList);
        if (headings.isEmpty()) {
            UiKit.label(canvas, "Nothing matches \"" + search.text().strip() + "\"", content.centerX(), content.centerY(), 12,
                    color(TEXT_SECONDARY), UiCanvas.HorizontalAlign.CENTER, true);
        }
        canvas.restore();
        scroll.setMax(cursorY - top - content.height());
        if (reveal > 0) {
            scroll.scrollBy(reveal);
            reveal = 0;
        }
        scroll.draw(canvas, scrollTrack(content));
        if (dropdown != null) dropdown.renderOverlay(canvas, pointer.x(), pointer.y());
    }

    private float groupHeight(String category, List<SettingWidget<?>> widgets, UiBounds content) {
        float height = 0;
        String currentSection = null;
        for (SettingWidget<?> widget : widgets) {
            String section = widget.getSetting().getSection();
            if (section != null && !section.equals(currentSection)) height += SECTION_HEIGHT;
            currentSection = section;
            if (isSectionCollapsed(category, section)) continue;
            float inset = section == null ? 20 : 28;
            height += widget.layout(content.x() + inset, content.y(), content.width() - inset).height();
        }
        return height;
    }

    private float drawShortcuts(UiCanvas canvas, Results shown, UiBounds content, float y, boolean inList) {
        if (shown.shortcuts().isEmpty()) return y;
        UiBounds header = new UiBounds(content.x(), y, content.width(), UiKit.GROUP_HEIGHT);
        headings.add(new Heading(header, null, null, false));
        UiKit.heading(canvas, header, "Screens", shown.shortcuts().size(), false, false, true, previewingWorld);
        y = header.bottom();
        for (Shortcut shortcut : shown.shortcuts()) {
            UiBounds row = new UiBounds(content.x() + 20, y, content.width() - 20, 42);
            boolean hovered = inList && row.contains(pointer);
            if (hovered) UiKit.surface(canvas, row, color(BACKGROUND_CONTENT_FOCUSED));
            UiBounds open = new UiBounds(row.right() - 62, row.centerY() - UiKit.CONTROL_HEIGHT / 2, 54, UiKit.CONTROL_HEIGHT);
            float left = row.x() + 8, width = open.x() - left - 8;
            String title = UiKit.fit(shortcut.title(), width, 12, false);
            String description = UiKit.fit(shortcut.description(), width, 10, false);
            drawMarks(canvas, shown.search(), title, left, row.centerY() - 7, 12);
            drawMarks(canvas, shown.search(), description, left, row.centerY() + 7, 10);
            UiKit.label(canvas, title, left, row.centerY() - 7, 12, color(TEXT_PRIMARY),
                    UiCanvas.HorizontalAlign.LEFT, false);
            UiKit.label(canvas, description, left, row.centerY() + 7, 10, color(TEXT_MUTED),
                    UiCanvas.HorizontalAlign.LEFT, false);
            UiKit.action(canvas, open, "Open", hovered, UiKit.Tone.SECONDARY);
            shortcutRows.put(shortcut, row);
            y = row.bottom();
        }
        return y + CATEGORY_SPACING;
    }

    private void drawHeading(UiCanvas canvas, Heading heading, int count, boolean inList) {
        headings.add(heading);
        boolean category = heading.section() == null;
        String title = category ? SettingWidget.toDisplayName(heading.category()) : heading.section();
        boolean filtered = searching();
        UiKit.heading(canvas, heading.bounds(), title, category ? count : null, heading.collapsed(),
                inList && !filtered && heading.bounds().contains(pointer), filtered, previewingWorld);
    }

    private static UiBounds scrollTrack(UiBounds content) {
        return new UiBounds(content.right() + 1, content.y() + 6, 3, Math.max(0, content.height() - 12));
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

    private void renderPrincessPrompt(UiCanvas canvas, MenuSidebar menu) {
        princessToggle = null;
        if (!princessPromptAllowed()) return;
        float progress = princessPrompt.slideProgress(System.currentTimeMillis());
        if (progress <= 0) return;

        UiBounds first = menu.row(0);
        float y = first.y() - PRINCESS_PROMPT_HEIGHT - 4;
        float x = first.x() - first.width() * (1 - progress);
        var prompt = new UiBounds(x, y, first.width(), PRINCESS_PROMPT_HEIGHT);
        boolean hovered = prompt.contains(pointer);
        princessToggle = prompt;
        UiKit.surface(canvas, prompt, color(hovered ? CONTROL_INPUT_HOVER : BACKGROUND_POPUP));
        UiKit.label(canvas, "Princess mode", x + 5, prompt.centerY(), 9, color(TEXT_PRIMARY),
                UiCanvas.HorizontalAlign.LEFT, true);
        BooleanWidget.drawSwitch(canvas, "princess", prompt.right() - 5, prompt.centerY(), PrincessMode.isEnabled(), true, hovered);
    }

    private static boolean princessPromptAllowed() {
        return SeqClient.easterEggsSetting != null && SeqClient.easterEggsSetting.getValue();
    }

    static boolean princessLeaderboardVisible() {
        return PrincessMode.isEnabled() && SeqClient.getPrincessRaidStatsManager() != null;
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT && click.button() != InputConstants.MOUSE_BUTTON_RIGHT) {
            return super.mouseClicked(click, outsideScreen);
        }

        UiPointer at = UiPointer.at(click);
        float mx = at.x();
        float my = at.y();

        SelectionWidget<?> dropdown = openDropdown();
        if (dropdown != null && dropdown.mouseClicked(mx, my, UiPointer.button(click))) return true;

        float screenWidth = MinecraftUiRenderer.screenWidth();
        float screenHeight = MinecraftUiRenderer.screenHeight();
        Layout layout = layout(screenWidth, screenHeight);

        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (princessToggle != null && princessToggle.contains(at) && princessPromptAllowed()) {
                if (PrincessMode.toggle() && SeqClient.getPrincessRaidStatsManager() != null) {
                    SeqClient.getPrincessRaidStatsManager().refresh();
                }
                return true;
            }
            if (clickSidebar(at)) return true;
            if (search.clickSearch(layout.search(), at, scroll::reset)) return true;

            if (layout.theme().contains(at)) {
                SeqClient.mc.setScreen(new ThemeEditorScreen(this));
                return true;
            }
            if (layout.hud().contains(at)) {
                SeqClient.mc.setScreen(new HudEditorScreen(this));
                return true;
            }

            if (scroll.startDrag(at, scrollTrack(layout.content()).inset(-2, 0))) return true;
        }

        if (layout.content().contains(at)) {
            if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                for (var row : shortcutRows.entrySet()) {
                    if (!row.getValue().contains(at)) continue;
                    minecraft.setScreen(row.getKey().open().apply(this));
                    return true;
                }
                for (Heading heading : headings) {
                    if (!heading.bounds().contains(at)) continue;
                    if (searching()) return true;
                    if (heading.section() != null) {
                        sectionExpansion.toggle(heading.category(), heading.section());
                    } else if (heading.collapsed()) {
                        collapsedCategories.remove(heading.category());
                    } else {
                        collapsedCategories.add(heading.category());
                    }
                    if (heading.collapsed()) {
                        float room = layout.content().bottom() - heading.bounds().bottom();
                        reveal = Math.max(0, Math.min(96, layout.content().height() - heading.bounds().height()) - room);
                    }
                    deactivateHiddenWidgets();
                    return true;
                }
            }
            for (var widgets : categories.values()) {
                for (var widget : interactiveWidgets(widgets)) {
                    if (widget.mouseClicked(mx, my, UiPointer.button(click))) return true;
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
                widget.mouseReleased(at.x(), at.y(), UiPointer.button(click));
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
        if (search.searchKey(keyEvent, scroll::reset)) {
            if (dropdown != null) dropdown.onHidden();
            return true;
        }
        if (dropdown != null && dropdown.keyPressed(keyEvent)) return true;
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
        String typedText = TextInputHelper.getTypedText(characterEvent);
        if (typedText != null && !typedText.isBlank()) {
            search.focus();
            search.type(typedText);
            scroll.reset();
            return true;
        }
        return super.charTyped(characterEvent);
    }

    private boolean isCategoryCollapsed(String category) {
        return !searching() && collapsedCategories.contains(category);
    }

    private boolean isSectionCollapsed(String category, String section) {
        return sectionExpansion.isCollapsed(category, section, searching());
    }

    private boolean isWidgetInteractive(SettingWidget<?> widget) {
        Setting<?> setting = widget.getSetting();
        String category = setting.getPresentationCategory();
        return setting.isVisible()
                && !isCategoryCollapsed(category)
                && !isSectionCollapsed(category, setting.getSection())
                && (!searching() || results().widgets().contains(widget));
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
