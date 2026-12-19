package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.ACCENT_PRIMARY;
import static com.seqwawa.seq.ui.theme.UiColor.CONTROL_BORDER;
import static com.seqwawa.seq.ui.theme.UiColor.CONTROL_INPUT;
import static com.seqwawa.seq.ui.theme.UiColor.TEXT_MUTED;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.raids.tna.TnaBeamIndicatorHudRenderer;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public final class WarQueueHudEditorScreen extends SequoiaScreen {
    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    private static final float BUTTON_WIDTH = 64f;
    private static final float BUTTON_HEIGHT = UiKit.CONTROL_HEIGHT;
    private static final float PADDING = 7f;

    private final Screen parent;
    private DragTarget dragging;
    private float dragOffsetX;
    private float dragOffsetY;
    private UiPointer pointer = UiPointer.ORIGIN;

    public WarQueueHudEditorScreen(Screen parent) {
        super(Component.literal("HUD layout"));
        this.parent = parent;
    }

    @Override
    public void render(GuiGraphics graphics, int rawMouseX, int rawMouseY, float partialTick) {
        super.render(graphics, rawMouseX, rawMouseY, partialTick);
        pointer = UiPointer.at(rawMouseX, rawMouseY);
        UiRenderer.renderScreen(this, canvas -> {
            float width = canvas.metrics().width();
            float height = canvas.metrics().height();
            UiFrame.hud(canvas, HEADER_HEIGHT);
            var reset = resetButton();
            var done = doneButton();
            UiKit.action(canvas, reset, "Reset", reset.contains(pointer), UiKit.Tone.SECONDARY);
            UiKit.action(canvas, done, "Done", done.contains(pointer), UiKit.Tone.PRIMARY);
            UiKit.title(canvas, "HUD layout", done.right() + 12, HEADER_HEIGHT / 2, 17, UiCanvas.HorizontalAlign.LEFT);

            WarTerritoryQueueHudRenderer.Bounds queueBounds =
                    WarTerritoryQueueHudRenderer.previewBounds(width, height);
            drawPreviewFrame(
                    canvas,
                    queueBounds.x(),
                    queueBounds.y(),
                    queueBounds.width(),
                    queueBounds.height(),
                    dragging == DragTarget.WAR_QUEUE);
            WarTerritoryQueueHudRenderer.renderPreview(canvas);

            TnaBeamIndicatorHudRenderer.Bounds beamBounds =
                    TnaBeamIndicatorHudRenderer.previewBounds(width, height);
            drawPreviewFrame(
                    canvas,
                    beamBounds.x(),
                    beamBounds.y(),
                    beamBounds.width(),
                    beamBounds.height(),
                    dragging == DragTarget.TNA_BEAMS);
            TnaBeamIndicatorHudRenderer.renderPreview(canvas);

            UiKit.label(canvas, "Drag a preview to reposition that HUD element", width / 2, height - 19,
                    11, color(TEXT_MUTED), UiCanvas.HorizontalAlign.CENTER, false);
        });
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(click, outsideScreen);
        }
        UiPointer at = UiPointer.at(click);
        float x = at.x();
        float y = at.y();
        float width = MinecraftUiRenderer.screenWidth();
        float height = MinecraftUiRenderer.screenHeight();
        if (resetButton().contains(x, y)) {
            SeqClient.warQueueHudXSetting.reset();
            SeqClient.warQueueHudYSetting.reset();
            SeqClient.tnaBeamIndicatorXSetting.reset();
            SeqClient.tnaBeamIndicatorYSetting.reset();
            SeqClient.configManager.save();
            return true;
        }
        if (doneButton().contains(x, y)) {
            onClose();
            return true;
        }

        TnaBeamIndicatorHudRenderer.Bounds beamBounds =
                TnaBeamIndicatorHudRenderer.previewBounds(width, height);
        if (beamBounds.contains(x, y, PADDING)) {
            dragging = DragTarget.TNA_BEAMS;
            dragOffsetX = x - beamBounds.x();
            dragOffsetY = y - beamBounds.y();
            return true;
        }

        WarTerritoryQueueHudRenderer.Bounds queueBounds =
                WarTerritoryQueueHudRenderer.previewBounds(width, height);
        if (queueBounds.contains(x, y, PADDING)) {
            dragging = DragTarget.WAR_QUEUE;
            dragOffsetX = x - queueBounds.x();
            dragOffsetY = y - queueBounds.y();
            return true;
        }
        return super.mouseClicked(click, outsideScreen);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (dragging == null) {
            return super.mouseDragged(click, deltaX, deltaY);
        }
        UiPointer at = UiPointer.at(click);
        float x = at.x();
        float y = at.y();
        float width = MinecraftUiRenderer.screenWidth();
        float height = MinecraftUiRenderer.screenHeight();
        if (dragging == DragTarget.TNA_BEAMS) {
            TnaBeamIndicatorHudRenderer.Position position = TnaBeamIndicatorHudRenderer.positionForTopLeft(
                    width, height, x - dragOffsetX, y - dragOffsetY);
            SeqClient.tnaBeamIndicatorXSetting.setValue(position.x());
            SeqClient.tnaBeamIndicatorYSetting.setValue(position.y());
        } else {
            WarTerritoryQueueHudRenderer.Bounds bounds =
                    WarTerritoryQueueHudRenderer.previewBounds(width, height);
            WarTerritoryQueueHudRenderer.Position position = WarTerritoryQueueHudRenderer.positionForTopLeft(
                    width,
                    height,
                    bounds.width(),
                    bounds.height(),
                    x - dragOffsetX,
                    y - dragOffsetY);
            SeqClient.warQueueHudXSetting.setValue(position.x());
            SeqClient.warQueueHudYSetting.setValue(position.y());
        }
        return true;
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent click) {
        if (dragging != null && click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            dragging = null;
            SeqClient.configManager.save();
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public void removed() {
        SeqClient.configManager.save();
        super.removed();
    }

    @Override
    public void onClose() {
        SeqClient.mc.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void drawPreviewFrame(
            UiCanvas canvas, float x, float y, float width, float height, boolean active) {
        UiKit.panel(canvas, new UiBounds(x, y, width, height).inset(-PADDING, -PADDING),
                color(CONTROL_INPUT), color(active ? ACCENT_PRIMARY : CONTROL_BORDER));
    }

    private static UiBounds resetButton() {
        return new UiBounds(SequoiaUiStyle.CONTENT_PADDING, (HEADER_HEIGHT - BUTTON_HEIGHT) / 2, BUTTON_WIDTH, BUTTON_HEIGHT);
    }

    private static UiBounds doneButton() {
        return new UiBounds(resetButton().right() + UiKit.GAP, resetButton().y(), BUTTON_WIDTH, BUTTON_HEIGHT);
    }

    private enum DragTarget {
        WAR_QUEUE,
        TNA_BEAMS
    }
}
