package com.seqwawa.seq.images;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.BACKGROUND_MODAL_OVERLAY;

import com.seqwawa.seq.ui.SequoiaScreen;
import com.seqwawa.seq.ui.unlock.PreviewClient;
import java.net.URI;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

final class PreviewScreen extends SequoiaScreen {
    private static final long DIM_NANOS = TimeUnit.MILLISECONDS.toNanos(220);
    private static final long DOUBLE_CLICK_NANOS = TimeUnit.MILLISECONDS.toNanos(250);

    private final Screen parent;
    private final URI uri;
    private final long openedAt = PreviewClient.nanos();
    private PreviewCache.Preview preview;

    PreviewScreen(Screen parent, URI uri) {
        super(Component.literal("Image Preview"));
        this.parent = parent;
        this.uri = uri;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        minecraft.gui.renderDeferredSubtitles();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (!ImagePreviewSettings.enabled()) {
            onClose();
            return;
        }
        int dim = color(BACKGROUND_MODAL_OVERLAY).getRGB();
        double share = PreviewCard.eased(PreviewClient.nanos() - openedAt, DIM_NANOS);
        graphics.fill(0, 0, width, height, PreviewCard.alpha(dim, share));
        preview = ImagePreviews.CACHE.get(uri);
        ImagePreviews.CARD.enlarge(graphics, preview);
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean doubleClick) {
        if (PreviewClient.nanos() - openedAt > DOUBLE_CLICK_NANOS) onClose();
        return true;
    }

    @Override
    public void removed() {
        ImagePreviews.CACHE.dismiss(preview);
        super.removed();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
