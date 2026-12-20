package com.seqwawa.seq.ui.widget;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.ui.DropdownMenu;
import com.seqwawa.seq.ui.UiBounds;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import java.util.List;
import net.minecraft.client.input.KeyEvent;

public abstract class SelectionWidget<T extends Setting<?>> extends SettingWidget<T> {
    private boolean open;
    private int scroll;
    private int highlighted;
    private boolean keyboardFocus;
    private float viewportTop;
    private float viewportBottom = 1000;

    protected SelectionWidget(T setting) {
        super(setting);
    }

    protected abstract List<String> options();
    protected abstract int selectedIndex();
    protected abstract void select(int index);

    private UiBounds button() {
        float buttonWidth = Math.min(160, indentedContentWidth(8) * .5f);
        return new UiBounds(x + width - 8 - buttonWidth, y + (getHeight() - DropdownMenu.CONTROL_HEIGHT) / 2,
                buttonWidth, DropdownMenu.CONTROL_HEIGHT);
    }

    @Override
    protected float labelWidth() {
        return button().x() - indentedContentX(8) - 8;
    }

    public void setViewport(float top, float bottom) {
        viewportTop = top;
        viewportBottom = bottom;
        UiBounds button = button();
        if (button.y() < top || button.bottom() > bottom) onHidden();
    }

    public boolean isOpen() {
        if (!isEnabled() || !setting.isVisible() || options().isEmpty()) onHidden();
        return open;
    }

    private DropdownMenu.Popup popup() {
        UiBounds button = button();
        return DropdownMenu.fit(button.x(), button.y(), button.width(), button.height(), options().size(),
                viewportTop, viewportBottom);
    }

    @Override
    public void render(UiCanvas canvas, float mouseX, float mouseY) {
        List<String> values = options();
        boolean enabled = isEnabled() && !values.isEmpty();
        drawLabel(canvas, enabled);
        UiBounds button = button();
        int selected = selectedIndex();
        String label = selected >= 0 && selected < values.size() ? toDisplayName(values.get(selected)) : "None";
        DropdownMenu.trigger(canvas, button.x(), button.y(), button.width(), button.height(),
                label, isOpen(), enabled, mouseX, mouseY);
    }

    public void renderOverlay(UiCanvas canvas, float mouseX, float mouseY) {
        if (!isOpen()) return;
        var bounds = popup();
        if (bounds.rows() == 0) return;
        scroll = DropdownMenu.clampScroll(scroll, options().size(), bounds.rows());
        DropdownMenu.list(canvas, bounds.x(), bounds.y(), bounds.width(), DropdownMenu.ROW_HEIGHT,
                options().stream().map(SettingWidget::toDisplayName).toList(), i -> i == selectedIndex(),
                scroll, bounds.rows(), mouseX, mouseY, keyboardFocus ? highlighted : -1);
    }

    @Override
    public boolean mouseClicked(float mouseX, float mouseY, int button) {
        if (isOpen()) {
            int index = popup().optionAt(mouseX, mouseY, scroll);
            onHidden();
            if (button == 0 && index >= 0 && index < options().size()) select(index);
            return true;
        }
        if (button != 0 || !isEnabled() || options().isEmpty()) return false;
        if (!button().contains(mouseX, mouseY)) return false;
        open = true;
        highlighted = Math.max(0, selectedIndex());
        revealHighlighted();
        return true;
    }

    public boolean scroll(double amount) {
        if (!isOpen()) return false;
        keyboardFocus = false;
        scroll = DropdownMenu.clampScroll(scroll - (int) Math.signum(amount), options().size(), popup().rows());
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!isOpen()) return false;
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) onHidden();
        else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
            select(Math.min(highlighted, options().size() - 1));
            onHidden();
        } else if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP || key == InputConstants.KEY_HOME || key == InputConstants.KEY_END) {
            keyboardFocus = true;
            highlighted = key == InputConstants.KEY_HOME ? 0 : key == InputConstants.KEY_END ? options().size() - 1
                    : Math.floorMod(highlighted + (key == InputConstants.KEY_DOWN ? 1 : -1), options().size());
            revealHighlighted();
        }
        return true;
    }

    private void revealHighlighted() {
        int rows = popup().rows();
        if (highlighted < scroll) scroll = highlighted;
        if (highlighted >= scroll + rows) scroll = highlighted - rows + 1;
        scroll = DropdownMenu.clampScroll(scroll, options().size(), rows);
    }

    @Override
    public void onHidden() { open = false; keyboardFocus = false; }
}
