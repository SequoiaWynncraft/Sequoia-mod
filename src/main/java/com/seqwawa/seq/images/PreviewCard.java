package com.seqwawa.seq.images;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.seqwawa.seq.ui.unlock.PreviewClient;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

final class PreviewCard {
    private static final long OPEN_NANOS = TimeUnit.MILLISECONDS.toNanos(130);
    private static final long MOVE_NANOS = TimeUnit.MILLISECONDS.toNanos(220);
    private static final long LEFT_NANOS = TimeUnit.MILLISECONDS.toNanos(500);
    private static final long BOUNCE_NANOS = TimeUnit.MILLISECONDS.toNanos(900);
    private static final int BORDER = 5;
    private static final int CORNER = 10;
    private static final int[] WINDOW_STEPS = {6, 6, 4, 4, 2, 2};
    private static final int[] SMALL_STEPS = {4, 4, 2, 2};
    private static final int MARGIN = 8;
    private static final int POINTER_GAP = 10;
    private static final int LINE_HEIGHT = 9;
    private static final double HOVER_WIDTH = 0.55;
    private static final double HOVER_HEIGHT = 0.6;
    private static final double MAX_ZOOM = 8;
    private static final int SEED = 14;

    record Box(double x, double y, double width, double height) {
        boolean contains(double pointX, double pointY) {
            return pointX >= x && pointX <= x + width && pointY >= y && pointY <= y + height;
        }

        Box toward(Box other, double share) {
            return new Box(
                    x + (other.x - x) * share,
                    y + (other.y - y) * share,
                    width + (other.width - width) * share,
                    height + (other.height - height) * share);
        }
    }

    record Zoom(double scale, double x, double y) {
        static final Zoom NONE = new Zoom(1, 0, 0);
    }

    record Content(int width, int height, int maxScale, String text) {
        static Content picture(MediaFrames frames, int unit) {
            return new Content(frames.width(), frames.height(), unit, null);
        }

        static Content loading(int unit) {
            return new Content(36 * unit, 16 * unit, 1, null);
        }

        double scale(double maxWidth, double maxHeight) {
            return Math.min(maxScale, Math.min(Math.max(1, maxWidth) / width, Math.max(1, maxHeight) / height));
        }
    }

    record Space(int width, int height, int unit, int padding) {
        private double edge() {
            return MARGIN * unit;
        }

        private Box sized(Content content, double scale) {
            return new Box(0, 0, content.width() * scale + 2 * padding, content.height() * scale + 2 * padding);
        }

        private Box fit(Content content, double maxWidth, double maxHeight) {
            return sized(content, content.scale(maxWidth - 2 * padding, maxHeight - 2 * padding));
        }

        private Box at(Box size, double x, double y) {
            return new Box(
                    Math.max(edge(), Math.min(x, width - edge() - size.width())),
                    Math.max(edge(), Math.min(y, height - edge() - size.height())),
                    size.width(),
                    size.height());
        }

        Box centred(Content content) {
            Box size = fit(content, width - 2 * edge(), height - 2 * edge());
            return at(size, (width - size.width()) / 2, (height - size.height()) / 2);
        }

        Box zoomed(Content content, Zoom zoom) {
            Box whole = centred(content);
            double wide = whole.width() * zoom.scale(), high = whole.height() * zoom.scale();
            return new Box(slide(wide, width, zoom.x()), slide(high, height, zoom.y()), wide, high);
        }

        private double slide(double size, double screen, double offset) {
            double middle = (screen - size) / 2;
            if (size <= screen - 2 * edge()) return middle;
            return Math.max(screen - edge() - size, Math.min(edge(), middle + offset));
        }

        Zoom zoom(Content content, Zoom from, double factor, double x, double y) {
            Box before = zoomed(content, from);
            double scale = Math.max(1, Math.min(MAX_ZOOM, from.scale() * factor)), ratio = scale / from.scale();
            return settled(content, new Zoom(
                    scale,
                    x + (before.x() + before.width() / 2 - x) * ratio - width / 2.0,
                    y + (before.y() + before.height() / 2 - y) * ratio - height / 2.0));
        }

        Zoom settled(Content content, Zoom zoom) {
            Box box = zoomed(content, zoom);
            return new Zoom(
                    zoom.scale(),
                    box.x() + box.width() / 2 - width / 2.0,
                    box.y() + box.height() / 2 - height / 2.0);
        }

        Box beside(Content content, int pointerX, int pointerY) {
            double gap = POINTER_GAP * unit;
            double maxWidth = Math.min(width * HOVER_WIDTH, width - 2 * edge());
            double maxHeight = Math.min(height * HOVER_HEIGHT, height - 2 * edge());
            Box above = fit(content, maxWidth, Math.min(maxHeight, pointerY - gap - edge()));
            Box right = fit(content, Math.min(maxWidth, width - pointerX - gap - edge()), maxHeight);
            Box below = fit(content, maxWidth, Math.min(maxHeight, height - pointerY - gap - edge()));
            Box left = fit(content, Math.min(maxWidth, pointerX - gap - edge()), maxHeight);
            double widest = Math.max(Math.max(above.width(), right.width()), Math.max(below.width(), left.width()));
            if (above.width() >= widest) return at(above, pointerX, pointerY - gap - above.height());
            if (right.width() >= widest) return at(right, pointerX + gap, pointerY - right.height() / 2);
            if (below.width() >= widest) return at(below, pointerX, pointerY + gap);
            return at(left, pointerX - gap - left.width(), pointerY - left.height() / 2);
        }
    }

    private final PreviewCache cache;
    private PreviewCache.Preview preview;
    private Content content;
    private Space space;
    private Zoom zoom = Zoom.NONE;
    private Box from;
    private Box target;
    private int pointerX;
    private int pointerY;
    private long openedAt;
    private long movedAt;
    private long contentAt;
    private long drawnAt;

    PreviewCard(PreviewCache cache) {
        this.cache = cache;
    }

    void hover(GuiGraphics graphics, PreviewCache.Preview shown, int mouseX, int mouseY) {
        draw(graphics, shown, false, mouseX, mouseY);
    }

    void enlarge(GuiGraphics graphics, PreviewCache.Preview shown, int mouseX, int mouseY) {
        draw(graphics, shown, true, mouseX, mouseY);
    }

    void unzoom() {
        zoom = Zoom.NONE;
    }

    void zoom(double steps, double mouseX, double mouseY) {
        if (content == null) return;
        zoom = space.zoom(content, zoom, Math.pow(1.3, steps), mouseX * space.unit(), mouseY * space.unit());
    }

    void pan(double deltaX, double deltaY) {
        if (content == null) return;
        zoom = space.settled(content, new Zoom(
                zoom.scale(), zoom.x() + deltaX * space.unit(), zoom.y() + deltaY * space.unit()));
        from = target = space.zoomed(content, zoom);
    }

    private void draw(GuiGraphics graphics, PreviewCache.Preview shown, boolean enlarged, int mouseX, int mouseY) {
        var client = Minecraft.getInstance();
        int unit = client.getWindow().getGuiScale();
        long now = PreviewClient.nanos();
        if (shown != preview || now - drawnAt > LEFT_NANOS) {
            preview = shown;
            content = null;
            target = null;
            openedAt = now;
        }
        if (target == null || !enlarged && target.contains(mouseX * unit, mouseY * unit)) {
            pointerX = mouseX * unit;
            pointerY = mouseY * unit;
        }
        drawnAt = now;

        boolean ready = cache.prepare(shown);
        String problem = ready ? null : shown.problem(cache.now());
        Content next = ready
                ? Content.picture(shown.frames(), unit)
                : problem == null
                        ? Content.loading(unit)
                        : new Content(client.font.width(problem) * unit, LINE_HEIGHT * unit, 1, problem);
        if (!next.equals(content)) {
            content = next;
            contentAt = now;
        }
        boolean bordered = !ready || ImagePreviewSettings.borderSetting().getValue();
        int line = Math.max(1, Math.round(MinecraftUiRenderer.metrics().pixelRatio()));
        space = new Space(
                graphics.guiWidth() * unit, graphics.guiHeight() * unit, unit, bordered ? BORDER * line : 0);
        Box goal = enlarged ? space.zoomed(content, zoom) : space.beside(content, pointerX, pointerY);
        if (!goal.equals(target)) {
            double seed = SEED * unit;
            from = target == null ? new Box(pointerX - seed / 2, pointerY - seed / 2, seed, seed) : box(now);
            movedAt = now;
            target = goal;
        }

        double open = eased(now - openedAt, OPEN_NANOS);
        Box box = box(now);
        int left = (int) Math.round(box.x()), top = (int) Math.round(box.y());
        int right = (int) Math.round(box.x() + box.width()), bottom = (int) Math.round(box.y() + box.height());
        graphics.nextStratum();
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.scale(1f / unit, 1f / unit);
        float centreX = (left + right) / 2f, centreY = (top + bottom) / 2f;
        double inked = open * eased(now - contentAt, MOVE_NANOS);
        if (bordered) frame(graphics, left, top, right, bottom, line, open);
        int padding = space.padding();
        if (ready) {
            cache.draw(shown, graphics, left + padding, top + padding,
                    Math.max(1, right - left - 2 * padding), Math.max(1, bottom - top - 2 * padding),
                    alpha(0xFFFFFFFF, inked));
        } else if (problem == null) {
            dots(graphics, centreX, centreY, unit, now - openedAt, open);
        } else {
            pose.pushMatrix();
            pose.translate(centreX - content.width() / 2f, centreY - (LINE_HEIGHT - 1) * unit / 2f);
            pose.scale(unit, unit);
            graphics.drawString(client.font, problem, 0, 0, alpha(color(TEXT_PRIMARY).getRGB(), Math.max(0.05, inked)));
            pose.popMatrix();
        }
        pose.popMatrix();
    }

    private Box box(long now) {
        return from.toward(target, eased(now - movedAt, MOVE_NANOS));
    }

    static double eased(long elapsed, long duration) {
        double left = 1 - Math.max(0, Math.min(1, elapsed / (double) duration));
        return 1 - left * left * left;
    }

    static int alpha(int argb, double share) {
        return (int) Math.round((argb >>> 24) * share) << 24 | argb & 0xFFFFFF;
    }

    private static void dots(GuiGraphics graphics, float x, float y, int unit, long elapsed, double open) {
        int size = 3 * unit;
        for (int dot = -1; dot <= 1; dot++) {
            double turn = 2 * Math.PI * (elapsed / (double) BOUNCE_NANOS - 0.14 * (dot + 1));
            double lift = Math.max(0, Math.sin(turn));
            int left = Math.round(x + dot * 7 * unit - size / 2f);
            int top = (int) Math.round(y - size / 2.0 - lift * 3 * unit);
            int ink = color(ACCENT_PRIMARY_HOVER).getRGB();
            graphics.fill(left, top, left + size, top + size, alpha(ink, open * (0.5 + 0.5 * lift)));
        }
    }

    private static void frame(
            GuiGraphics graphics, int left, int top, int right, int bottom, int line, double open) {
        boolean window = Math.min(right - left, bottom - top) >= 2 * CORNER * line;
        int[] steps = window ? WINDOW_STEPS : SMALL_STEPS;
        int body = alpha(color(BACKGROUND_BODY_OPAQUE).getRGB(), open);
        int rail = alpha(color(ACCENT_SECONDARY).getRGB(), open);
        stepped(graphics, steps, left - line, top - line, right + line, bottom + line, line, body);
        if (window) {
            int corner = CORNER * line;
            stepped(graphics, steps, left, top, right, bottom, line, alpha(color(ACCENT_PRIMARY).getRGB(), open));
            graphics.fill(left + corner, top, right - corner, bottom, rail);
            graphics.fill(left, top + corner, right, bottom - corner, rail);
        } else {
            stepped(graphics, steps, left, top, right, bottom, line, rail);
        }
        stepped(graphics, steps, left + line, top + line, right - line, bottom - line, line, body);
    }

    private static void stepped(
            GuiGraphics graphics, int[] steps, int left, int top, int right, int bottom, int line, int ink) {
        for (int row = 0; row < steps.length; row += 2) {
            int inset = steps[row] * line, start = row * line, end = start + 2 * line;
            graphics.fill(left + inset, top + start, right - inset, top + end, ink);
            graphics.fill(left + inset, bottom - end, right - inset, bottom - start, ink);
        }
        graphics.fill(left, top + steps.length * line, right, bottom - steps.length * line, ink);
    }
}
