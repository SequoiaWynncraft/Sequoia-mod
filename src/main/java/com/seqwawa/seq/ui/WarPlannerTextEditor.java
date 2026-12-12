package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.WarPlannerDialogUi.text;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.WarPlannerManager;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;

abstract class WarPlannerTextEditor extends Screen {
    enum Field {
        AVAILABILITY(340, 140, 36, 12, "Set"),
        CATEGORY(320, 126, 38, 64, "Save");

        final int width, height, inputY, maxLength;
        final String action;

        Field(int width, int height, int inputY, int maxLength, String action) {
            this.width = width;
            this.height = height;
            this.inputY = inputY;
            this.maxLength = maxLength;
            this.action = action;
        }
    }

    private record Layout(UiBounds panel, UiBounds input, UiBounds cancel, UiBounds save) {}

    private final WarPlannerScreen parent;
    private final Field field;
    private final WarPlannerManager manager = SeqClient.getWarPlannerManager();
    private String value;
    private String message;
    private boolean replaceOnType = true;
    private boolean saving;
    private UiPointer pointer = UiPointer.ORIGIN;

    WarPlannerTextEditor(WarPlannerScreen parent, Field field, String title, String value) {
        super(Component.literal(title));
        this.parent = parent;
        this.field = field;
        this.value = value;
    }

    abstract CompletableFuture<WarPlannerManager.ActionResult> submit(WarPlannerManager manager, String value);

    private boolean hasAccess() {
        return manager != null && manager.isAuthorized() && (field == Field.AVAILABILITY || manager.canManage());
    }

    @Override
    public void tick() {
        if (!hasAccess()) onClose();
    }

    private Layout layout(float width, float height) {
        var panel = new UiBounds((width - field.width) / 2, (height - field.height) / 2, field.width, field.height);
        return new Layout(panel,
                new UiBounds(panel.x() + 14, panel.y() + field.inputY, panel.width() - 28, 26),
                new UiBounds(panel.right() - 150, panel.bottom() - 34, 62, 24),
                new UiBounds(panel.right() - 80, panel.bottom() - 34, 66, 24));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        pointer = UiPointer.at(mouseX, mouseY);
        UiRenderer.renderScreen(this, this::renderEditor);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    private void renderEditor(UiCanvas canvas) {
        float width = canvas.metrics().width();
        float height = canvas.metrics().height();
        Layout layout = layout(width, height);
        UiBounds input = layout.input();
        float top = layout.panel().y();
        boolean availability = field == Field.AVAILABILITY;
        parent.renderBehindDialog(canvas);
        canvas.fillRect(0, 0, width, height, color(BACKGROUND_MODAL_OVERLAY));
        layout.panel().fill(canvas, color(BACKGROUND_BODY_OPAQUE));
        text(canvas, availability ? "Custom availability" : getTitle().getString(),
                input.x(), top + (availability ? 19 : 18), 14, color(ACCENT_PRIMARY), false);
        input.fill(canvas, color(CONTROL_INPUT));
        text(canvas, value + (saving ? "" : "│"), input.x() + 8, input.centerY(), 11, color(TEXT_PRIMARY), false);
        if (availability || message != null) {
            text(canvas, message == null ? "Examples: 45m, 1hr 30min, 2h · maximum 24h" : message,
                    input.x(), top + 76, 9, color(availability && message != null ? CONTROL_WARNING : TEXT_MUTED), false);
        }
        WarPlannerDialogUi.button(canvas, pointer.x(), pointer.y(), layout.cancel(), "Cancel", false, false);
        if (saving) {
            layout.save().fill(canvas, color(ACCENT_PRIMARY_DARK));
            text(canvas, "Saving…", layout.save().centerX(), layout.save().centerY(), 10, color(TEXT_MUTED), true);
        } else {
            WarPlannerDialogUi.primaryButton(canvas, pointer.x(), pointer.y(), layout.save(), field.action, false);
        }
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() != 0) return super.mouseClicked(click, outsideScreen);
        Layout layout = layout(MinecraftUiRenderer.screenWidth(), MinecraftUiRenderer.screenHeight());
        UiPointer at = UiPointer.at(click);
        if (layout.cancel().contains(at)) onClose();
        else if (layout.save().contains(at)) save();
        else if (layout.input().contains(at)) replaceOnType = false;
        return true;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        switch (event.key()) {
            case GLFW.GLFW_KEY_ESCAPE -> onClose();
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> save();
            case GLFW.GLFW_KEY_BACKSPACE -> {
                if (!saving) edit(replaceOnType || value.isEmpty() ? "" : value.substring(0, value.length() - 1));
            }
        }
        return true;
    }

    @Override
    public boolean charTyped(@NotNull CharacterEvent event) {
        if (saving) return true;
        String typed = TextInputHelper.getTypedText(event);
        if (typed != null && typed.length() == 1 && !Character.isISOControl(typed.charAt(0))) {
            edit(replaceOnType ? typed : value.length() < field.maxLength ? value + typed : value);
        }
        return true;
    }

    private void edit(String next) {
        value = next;
        replaceOnType = false;
        if (field == Field.AVAILABILITY) message = null;
    }

    private void save() {
        if (saving) return;
        if (!hasAccess()) {
            message = field == Field.AVAILABILITY ? "War planner access is no longer available."
                    : "War planner management access is no longer available.";
            return;
        }
        try {
            var result = submit(manager, value);
            saving = true;
            result.whenComplete((response, error) -> SeqClient.mc.execute(() -> {
                saving = false;
                if (error != null) message = "War planner request failed.";
                else if (response == null) message = "No response.";
                else if (!response.success()) message = response.message();
                else onClose();
            }));
        } catch (IllegalArgumentException exception) {
            message = exception.getMessage();
        }
    }

    @Override
    public void onClose() {
        SeqClient.mc.setScreen(parent);
    }
}
