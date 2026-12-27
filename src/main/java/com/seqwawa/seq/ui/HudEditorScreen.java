package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.cursor.CursorType;
import com.mojang.blaze3d.platform.cursor.CursorTypes;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.ui.HudSnap.Guide;
import com.seqwawa.seq.ui.theme.UiColor;
import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.ui.unlock.PreviewClient;
import com.seqwawa.seq.ui.unlock.UiSound;
import com.seqwawa.seq.ui.widget.BooleanWidget;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.jetbrains.annotations.NotNull;

public final class HudEditorScreen extends SequoiaScreen {
    private static final float REACH = 6;
    private static final float CELL = 10;
    private static final float CORNER = 6;
    private static final float TOOL = 18;
    private static final float BAR_HEIGHT = 30;
    private static final float HOTBAR = 58;
    private static final int UNDO_STEPS = 50;
    private static final long SAME_CHANGE_NANOS = 700_000_000L;
    private static final long WAKE_NANOS = 70_000_000L;
    private static final long SPARK_NANOS = 380_000_000L;
    private static final long HOLD_NANOS = 360_000_000L;
    private static final long REPEAT_NANOS = 75_000_000L;
    private static final long TRY_NANOS = 500_000_000L;
    private static final long DOUBLE_CLICK_NANOS = 400_000_000L;
    private static final long SAID_NANOS = 3_000_000_000L;
    private static final String MIXED = "Mixed";
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d*)?|\\.\\d+");

    private static final class Handle {
        final HudPiece piece;
        final Spring x = new Spring(900, 42);
        final Spring y = new Spring(900, 42);
        final Spring lean = new Spring(420, 27);
        final Spring puff = new Spring(640, 28);
        final Spring stretch = new Spring(760, 42);
        UiBounds at;
        float stretchX;
        float stretchY;
        int size;
        float centreX = Float.NaN;
        float pace;
        long droppedAt = Long.MIN_VALUE;
        boolean woken;

        Handle(HudPiece piece) {
            this.piece = piece;
        }

        int sizeNow() {
            return piece.size() == null ? 0 : piece.size().setting().getValue();
        }

        void settle(UiBounds now, boolean grabbed) {
            if (at != null && !grabbed) {
                float alongX = piece.x.getValue(), alongY = piece.y.getValue();
                float offX = at.x() + alongX * at.width() - now.x() - alongX * now.width();
                float offY = at.y() + alongY * at.height() - now.y() - alongY * now.height();
                if (Math.abs(offX) > 0.05f) x.shift(offX);
                if (Math.abs(offY) > 0.05f) y.shift(offY);
                if (size != sizeNow()) {
                    stretch.shift(size / (float) sizeNow() - 1);
                    stretchX = alongX;
                    stretchY = alongY;
                }
            }
            at = now;
            size = sizeNow();
        }
    }

    private static final class Grab {
        final Handle handle;
        final int cornerX;
        final int cornerY;
        final UiBounds start;
        final Past before;
        final int size;
        final float fromX;
        final float fromY;
        float atX;
        float atY;
        float lastX;
        float lastY;
        float speed;
        boolean moved;
        boolean straight;
        boolean sideways;
        HudSnap snap;
        Object holdX = "free";
        Object holdY = "free";

        Grab(Handle handle, int cornerX, int cornerY, UiPointer at, Past before) {
            this.handle = handle;
            this.cornerX = cornerX;
            this.cornerY = cornerY;
            this.before = before;
            start = handle.at;
            size = handle.sizeNow();
            fromX = atX = lastX = at.x();
            fromY = atY = lastY = at.y();
        }

        boolean resizing() {
            return cornerX != 0;
        }
    }

    private record Corner(Handle handle, int x, int y) {}

    private record Tool(UiBounds box, UiKit.Icon icon, String text, String tip, UiKit.Tone tone, boolean repeats, Runnable press) {
        boolean works() {
            return tone != UiKit.Tone.DISABLED;
        }
    }

    private interface Painter {
        void paint(float left, float middle);
    }

    private record Cell(float width, Painter painter) {}

    private record NumberBox(String name, UiBounds box, String shown, DoubleConsumer type, IntConsumer step) {}

    private record Spark(float x, float y, float speedX, float speedY, long bornAt, boolean bright) {}

    private record Past(Map<Setting<?>, Object> values) {}

    private final Screen parent;
    private final List<Handle> handles = HudPiece.all().stream().map(Handle::new).toList();
    private final Deque<Past> undo = new ArrayDeque<>();
    private final Deque<Past> redo = new ArrayDeque<>();
    private final List<Tool> tools = new ArrayList<>();
    private final List<Spark> sparks = new ArrayList<>();
    private final long openedAt = PreviewClient.nanos();
    private UiPointer pointer = UiPointer.ORIGIN;
    private Handle chosen;
    private Grab grab;
    private Tool pressing;
    private long pressAgainAt;
    private Handle toolsFor;
    private UiBounds toolsAt;
    private UiBounds toolsAim;
    private int toolsShown;
    private UiBounds barAt;
    private boolean barLow = true;
    private boolean help;
    private boolean sharing;
    private final List<NumberBox> numbers = new ArrayList<>();
    private final UiCaret caret = new UiCaret();
    private String typingIn;
    private String draft;
    private HudLayout offered;
    private Past mine;
    private long decidedAt = Long.MIN_VALUE;
    private String said;
    private long saidAt;
    private long lastFrame = openedAt;
    private long lastTick;
    private String lastChange;
    private long lastChangeAt;

    public HudEditorScreen(Screen parent) {
        this(parent, null);
    }

    public HudEditorScreen(Screen parent, HudLayout offered) {
        super(Component.literal("HUD layout"));
        this.parent = parent;
        this.offered = offered;
    }

    private boolean trying() {
        return offered != null || mine != null;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (minecraft.level == null) super.renderBackground(graphics, mouseX, mouseY, partialTick);
        else minecraft.gui.renderDeferredSubtitles();
    }

    @Override
    public void render(GuiGraphics graphics, int rawMouseX, int rawMouseY, float partialTick) {
        super.render(graphics, rawMouseX, rawMouseY, partialTick);
        pointer = UiPointer.at(rawMouseX, rawMouseY);
        CursorType cursor = cursor();
        if (cursor != null) graphics.requestCursor(cursor);
        UiRenderer.renderScreen(this, this::draw);
    }

    private CursorType cursor() {
        if (grab != null) return grab.resizing() ? CursorTypes.RESIZE_EW : CursorTypes.RESIZE_ALL;
        Tool tool = toolAt(pointer);
        if (tool != null && numbers.stream().anyMatch(number -> number.box().equals(tool.box()))) return CursorTypes.IBEAM;
        if (tool != null) return tool.works() ? CursorTypes.POINTING_HAND : null;
        if (handles.getFirst().at == null) return null;
        if (cornerAt(pointer) != null) return CursorTypes.RESIZE_EW;
        return handleAt(pointer) != null ? CursorTypes.RESIZE_ALL : null;
    }

    private void draw(UiCanvas canvas) {
        long now = PreviewClient.nanos();
        float seconds = Math.clamp((now - lastFrame) / 1e9f, 0, 0.1f);
        lastFrame = now;
        float width = canvas.metrics().width(), height = canvas.metrics().height();
        if (grab != null) follow(seconds, width, height);
        if (offered != null && mine == null && now - openedAt > TRY_NANOS) tryOn();
        repeat(now);
        for (int i = 0; i < handles.size(); i++) {
            Handle handle = handles.get(i);
            if (!handle.woken && now - openedAt >= i * WAKE_NANOS) {
                handle.woken = true;
                handle.puff.kick(1.6f);
            }
            UiBounds at = handle.piece.bounds(width, height);
            handle.settle(new UiBounds(canvas.metrics().snap(at.x()), canvas.metrics().snap(at.y()), at.width(), at.height()),
                    grab != null && grab.handle == handle);
            animate(handle, seconds, grab != null && grab.handle == handle && grab.resizing());
        }
        Corner corner = grab != null ? null : cornerAt(pointer);
        Handle under = grab != null ? grab.handle : corner != null ? corner.handle() : handleAt(pointer);
        tools.clear();
        numbers.clear();
        boolean busy = grab != null && grab.moved;
        drawGrid(canvas, busy && !grab.resizing() && HudKeys.now().grid() && !HudKeys.now().free(), width, height);
        if (busy && !grab.resizing()) drawGuides(canvas, width, height);
        for (Handle handle : handles) if (handle != chosen) drawPiece(canvas, handle, handle == under, corner, now, width, height);
        if (chosen != null) drawPiece(canvas, chosen, true, corner, now, width, height);
        drawSparks(canvas, now);
        UiBounds beside = chosen == null || busy ? null : drawTools(canvas, chosen, width, height);
        if (beside == null) toolsFor = null;
        drawBar(canvas, busy, beside, width, height);
        drawTip(canvas, width);
    }

    private static void animate(Handle handle, float seconds, boolean resizing) {
        handle.x.settle(seconds, 0);
        handle.y.settle(seconds, 0);
        float centre = handle.at.centerX() + handle.x.value;
        if (seconds > 0) {
            float pace = Float.isNaN(handle.centreX) ? 0 : (centre - handle.centreX) / seconds;
            handle.pace += (pace - handle.pace) * Math.min(1, seconds * 18);
            handle.centreX = centre;
        }
        float most = Math.clamp(420 / Math.max(1, handle.at.width()), 1, 4.5f);
        handle.lean.settle(seconds, UiMotion.enabled() ? Math.clamp(handle.pace * 0.005f, -most, most) : 0);
        handle.puff.settle(seconds, 0);
        if (!resizing) handle.stretch.settle(seconds, 0);
    }

    private void follow(float seconds, float width, float height) {
        Grab held = grab;
        if (!held.moved) {
            if (Math.hypot(held.atX - held.fromX, held.atY - held.fromY) < 1.5) return;
            held.moved = true;
            if (!held.resizing()) {
                held.snap = HudSnap.lines(held.start, held.handle.piece.room(width, height), neighbours(held.handle, width, height), 0.6f, null);
                held.holdX = hold(held.snap.across());
                held.holdY = hold(held.snap.down());
            }
            sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 1.25f, 0.35f);
        }
        if (seconds > 0) {
            float pace = (float) Math.hypot(held.atX - held.lastX, held.atY - held.lastY) / seconds;
            held.speed += (pace - held.speed) * Math.min(1, seconds * 14);
            held.lastX = held.atX;
            held.lastY = held.atY;
        }
        if (held.resizing()) {
            pull(held, width, height);
        } else {
            move(held, width, height);
        }
    }

    private void move(Grab held, float width, float height) {
        HudPiece piece = held.handle.piece;
        HudKeys keys = HudKeys.now();
        UiBounds room = piece.room(width, height), was = piece.bounds(width, height);
        float left = Math.clamp(held.start.x() + held.atX - held.fromX, room.x(), Math.max(room.x(), room.right() - was.width()));
        float top = Math.clamp(held.start.y() + held.atY - held.fromY, room.y(), Math.max(room.y(), room.bottom() - was.height()));
        if (keys.straight()) {
            float across = Math.abs(left - held.start.x()), down = Math.abs(top - held.start.y());
            if (!held.straight) held.sideways = across >= down;
            else if (held.sideways ? down > across * 1.3f : across > down * 1.3f) held.sideways = !held.sideways;
            if (held.sideways) top = held.start.y();
            else left = held.start.x();
        }
        held.straight = keys.straight();
        UiBounds box = new UiBounds(left, top, was.width(), was.height());
        HudSnap snap = keys.free() ? HudSnap.free(left, top)
                : keys.grid() ? HudSnap.grid(box, room, CELL)
                : HudSnap.lines(box, room, neighbours(held.handle, width, height),
                        REACH * Math.clamp(1.25f - held.speed / 700, 0.3f, 1), held.snap);
        if (held.straight) {
            snap = held.sideways ? new HudSnap(snap.x(), top, snap.across(), null) : new HudSnap(left, snap.y(), null, snap.down());
        }
        piece.place(snap.x(), snap.y(), width, height);
        UiBounds is = piece.bounds(width, height);
        Object holdX = held.straight && !held.sideways ? "line" : hold(snap.across());
        Object holdY = held.straight && held.sideways ? "line" : hold(snap.down());
        boolean newX = !holdX.equals(held.holdX), newY = !holdY.equals(held.holdY);
        if (newX) held.handle.x.shift(was.x() - is.x());
        if (newY) held.handle.y.shift(was.y() - is.y());
        if (newX && snap.across() != null || newY && snap.down() != null) caught(snap, keys.grid(), is, held.speed);
        held.holdX = holdX;
        held.holdY = holdY;
        held.snap = snap;
    }

    private static Object hold(Guide guide) {
        return guide == null ? "free" : List.of(guide.at(), guide.place());
    }

    private void caught(HudSnap snap, boolean grid, UiBounds at, float speed) {
        if (speed > 520) return;
        if (grid) {
            long now = PreviewClient.nanos();
            if (now - lastTick < 45_000_000L) return;
            lastTick = now;
            sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 1.9f, 0.08f);
            return;
        }
        boolean both = snap.across() != null && snap.down() != null;
        sound(SoundEvents.AMETHYST_BLOCK_CHIME, both ? 1.9f : 1.6f, 0.18f);
        if (both) burst(frame(at), 12, 14);
    }

    private void pull(Grab held, float width, float height) {
        Handle handle = held.handle;
        HudPiece.Knob knob = handle.piece.size();
        UiBounds start = held.start;
        boolean middle = HudKeys.now().free();
        float spanX = middle ? start.width() / 2 : start.width(), spanY = middle ? start.height() / 2 : start.height();
        float pulled = ((held.atX - held.fromX) * held.cornerX * spanX + (held.atY - held.fromY) * held.cornerY * spanY)
                / (spanX * spanX + spanY * spanY);
        float wanted = held.size * Math.max(0.05f, 1 + pulled);
        int was = knob.setting().getValue();
        float rest = knob.set(wanted), over = wanted / Math.clamp(wanted, knob.least(), knob.most());
        if (was != knob.setting().getValue()) sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 1.7f, 0.12f);
        UiBounds is = handle.piece.bounds(width, height);
        float alongX = middle ? 0.5f : held.cornerX > 0 ? 0 : 1, alongY = middle ? 0.5f : held.cornerY > 0 ? 0 : 1;
        handle.piece.place(start.x() + alongX * (start.width() - is.width()), start.y() + alongY * (start.height() - is.height()),
                width, height);
        handle.stretchX = alongX;
        handle.stretchY = alongY;
        handle.stretch.rest();
        handle.stretch.shift(rest * (1 + (over - 1) * 0.12f) - 1);
    }

    private List<UiBounds> neighbours(Handle handle, float width, float height) {
        List<UiBounds> others = new ArrayList<>();
        for (Handle other : handles) {
            if (other == handle || !other.piece.visible() || other.piece.yields(handle.piece, width, height)) continue;
            others.add(other.piece.bounds(width, height));
        }
        if (minecraft.level != null) {
            float gui = 1 / MinecraftUiRenderer.metrics().guiUnitsPerUiUnit();
            others.add(new UiBounds(width / 2 - 91 * gui, height - 39 * gui, 182 * gui, 39 * gui));
        }
        return others;
    }

    private static UiBounds frame(UiBounds at) {
        float left = Math.max(1, at.x() - 6), top = Math.max(1, at.y() - 4);
        return new UiBounds(left, top, Math.min(MinecraftUiRenderer.screenWidth() - 1, at.right() + 6) - left,
                Math.min(MinecraftUiRenderer.screenHeight() - 1, at.bottom() + 4) - top);
    }

    private UiBounds nameTag(Handle handle, float width, float height) {
        UiBounds box = frame(handle.at);
        float wide = UiRenderer.measureText(nameOf(handle), UiRenderer.FONT, 9).width() + 10, high = 14;
        boolean right = box.centerX() * 2 > width;
        float near = right ? box.right() - wide : box.x(), other = right ? box.x() : box.right() - wide;
        UiBounds fallback = null;
        for (float[] at : new float[][] {
            {near, box.y() - high - 2}, {other, box.y() - high - 2}, {near, box.bottom() + 2}, {other, box.bottom() + 2},
            {box.x() - wide - 2, box.y()}, {box.right() + 2, box.y()}
        }) {
            UiBounds tag = new UiBounds(at[0], at[1], wide, high);
            if (tag.x() < 0 || tag.y() < 0 || tag.right() > width || tag.bottom() > height) continue;
            if (fallback == null) fallback = tag;
            if (handles.stream().noneMatch(next -> next != handle && overlap(tag, frame(next.at)))) return tag;
        }
        return fallback != null ? fallback : new UiBounds(near, box.y(), wide, high);
    }

    private String nameOf(Handle handle) {
        HudPiece piece = handle.piece;
        if (grab != null && grab.handle == handle && grab.resizing()) return piece.name + "  " + piece.size().shown();
        return piece.visible() ? piece.name : piece.name + " (off)";
    }

    private void drawPiece(UiCanvas canvas, Handle handle, boolean hot, Corner corner, long now, float width, float height) {
        HudPiece piece = handle.piece;
        UiBounds at = handle.at;
        float wake = UiMotion.enabled()
                ? Math.clamp((now - openedAt - handles.indexOf(handle) * WAKE_NANOS) / 200e6f, 0, 1) : 1;
        if (wake <= 0) return;
        boolean grabbed = grab != null && grab.handle == handle, carried = grabbed && !grab.resizing();
        float lift = UiMotion.toward(List.of("hud lift", piece.name), carried ? grab.moved ? 1 : 0.4f : 0, 90);
        float glow = UiMotion.toward(List.of("hud glow", piece.name), hot ? 1 : 0, 100);
        float solid = UiMotion.toward(List.of("hud solid", piece.name), piece.visible() ? 1 : hot ? 0.4f : 0.08f, 140);
        float scale = 1 + 0.025f * lift + 0.04f * handle.puff.value, stretch = 1 + handle.stretch.value;
        float lean = Math.abs(handle.lean.value) < 0.06f ? 0 : handle.lean.value;
        boolean level = lean == 0 && Math.abs(scale - 1) < 0.002f;
        float left = handle.x.value, top = handle.y.value - 3 * lift;
        if (level) {
            left = canvas.metrics().snap(left);
            top = canvas.metrics().snap(top);
        }

        canvas.save();
        canvas.fade(wake);
        canvas.translate(left, top);
        if (!level) {
            canvas.translate(at.centerX(), at.centerY());
            canvas.rotateDegrees(lean);
            canvas.scale(scale, scale);
            canvas.translate(-at.centerX(), -at.centerY());
        }
        float pinX = at.x() + handle.stretchX * at.width(), pinY = at.y() + handle.stretchY * at.height();
        UiBounds box = frame(stretch == 1 ? at : new UiBounds(pinX + (at.x() - pinX) * stretch, pinY + (at.y() - pinY) * stretch,
                at.width() * stretch, at.height() * stretch));
        if (lift > 0) {
            UiKit.surface(canvas, new UiBounds(box.x(), box.y() + 5 * lift, box.width(), box.height()),
                    new Color(0, 0, 0, Math.round(70 * lift)));
        }
        Color accent = color(ACCENT_SECONDARY);
        UiKit.surface(canvas, box, PixelArt.withAlpha(PixelArt.mix(accent, color(BACKGROUND_BODY_OPAQUE), 0.6f), 0.42f * glow));
        UiKit.outline(canvas, box, PixelArt.withAlpha(accent, (0.55f + 0.45f * glow) * Math.min(1, 0.35f + solid + glow)));
        canvas.save();
        canvas.fade(solid);
        if (stretch != 1) {
            canvas.translate(pinX, pinY);
            canvas.scale(stretch, stretch);
            canvas.translate(-pinX, -pinY);
        }
        long dropped = handle.droppedAt == Long.MIN_VALUE ? 1_000 : (now - handle.droppedAt) / 1_000_000L;
        piece.draw(canvas, at, (now - openedAt) / 1_000_000L, UiMotion.enabled() ? dropped : 1_000, lift);
        canvas.restore();
        if (piece.size() != null && !carried) drawCorners(canvas, handle, box, glow, corner);
        drawName(canvas, handle, box, glow, width, height);
        canvas.restore();
    }

    private void drawCorners(UiCanvas canvas, Handle handle, UiBounds box, float glow, Corner corner) {
        if (glow <= 0) return;
        float pixel = canvas.metrics().uiPixel();
        for (int x = -1; x <= 1; x += 2) {
            for (int y = -1; y <= 1; y += 2) {
                boolean aimed = grab != null ? grab.handle == handle && grab.cornerX == x && grab.cornerY == y
                        : corner != null && corner.handle() == handle && corner.x() == x && corner.y() == y;
                float half = 2.5f + UiMotion.toward(List.of("hud corner", handle.piece.name, x, y), aimed ? 1.5f : 0, 90);
                UiPointer at = cornerPoint(box, x, y);
                UiBounds dot = new UiBounds(canvas.metrics().snap(at.x() - half), canvas.metrics().snap(at.y() - half), 2 * half, 2 * half);
                dot.inset(-pixel, -pixel).fill(canvas, PixelArt.withAlpha(color(BACKGROUND_BODY_OPAQUE), glow));
                dot.fill(canvas, PixelArt.withAlpha(color(aimed ? TEXT_PRIMARY : ACCENT_PRIMARY), glow));
            }
        }
    }

    private static UiPointer cornerPoint(UiBounds box, int x, int y) {
        return new UiPointer(Math.clamp(x < 0 ? box.x() + 1 : box.right() - 1, 4, MinecraftUiRenderer.screenWidth() - 4),
                Math.clamp(y < 0 ? box.y() + 1 : box.bottom() - 1, 4, MinecraftUiRenderer.screenHeight() - 4));
    }

    private void drawName(UiCanvas canvas, Handle handle, UiBounds box, float glow, float width, float height) {
        UiBounds aim = nameTag(handle, width, height), home = frame(handle.at);
        float shiftX = UiMotion.toward(List.of("tag x", handle), aim.x() - home.x(), 110);
        float shiftY = UiMotion.toward(List.of("tag y", handle), aim.y() - home.y(), 110);
        float acrossTag = Math.clamp(shiftX / Math.max(1, home.width() - aim.width()), 0, 1), downTag = Math.clamp(shiftY / home.height(), 0, 1);
        UiBounds tag = new UiBounds(
                canvas.metrics().snap(box.x() + shiftX + acrossTag * (box.width() - home.width())),
                canvas.metrics().snap(box.y() + shiftY + downTag * (box.height() - home.height())),
                aim.width(), aim.height());
        Color fill = PixelArt.mix(color(BACKGROUND_BODY_OPAQUE), color(ACCENT_SECONDARY), glow);
        canvas.save();
        canvas.fade(1 - Math.abs(aim.y() - home.y() - shiftY) / 12);
        UiKit.surface(canvas, tag, PixelArt.withAlpha(fill, 0.75f + 0.25f * glow));
        UiKit.label(canvas, nameOf(handle), tag.centerX(), tag.centerY(), 9, UiKit.contrast(fill), HorizontalAlign.CENTER, false);
        canvas.restore();
    }

    private void drawGrid(UiCanvas canvas, boolean on, float width, float height) {
        float shown = UiMotion.toward("hud grid", on ? 1 : 0, 120);
        if (shown <= 0) return;
        float pixel = canvas.metrics().uiPixel();
        int half = (int) Math.ceil(Math.max(width, height) / 2 / CELL);
        for (int pass = 0; pass < 2; pass++) {
            for (int cell = -half; cell <= half; cell++) {
                boolean strong = cell % 5 == 0;
                if (strong != (pass == 1)) continue;
                Color ink = strong ? PixelArt.withAlpha(color(ACCENT_PRIMARY), (cell == 0 ? 0.6f : 0.32f) * shown)
                        : new Color(255, 255, 255, Math.round(26 * shown));
                Color shade = new Color(0, 0, 0, Math.round((strong ? 50 : 30) * shown));
                float x = canvas.metrics().snap(width / 2 + cell * CELL), y = canvas.metrics().snap(height / 2 + cell * CELL);
                if (x >= 0 && x < width) {
                    canvas.fillRect(x + pixel, 0, pixel, height, shade);
                    canvas.fillRect(x, 0, pixel, height, ink);
                }
                if (y >= 0 && y < height) {
                    canvas.fillRect(0, y + pixel, width, pixel, shade);
                    canvas.fillRect(0, y, width, pixel, ink);
                }
            }
        }
    }

    private void drawGuides(UiCanvas canvas, float width, float height) {
        UiBounds at = grab.handle.at;
        if (grab.straight) {
            UiKit.outline(canvas, frame(grab.start), PixelArt.withAlpha(color(ACCENT_SECONDARY), 0.45f));
            float middle = canvas.metrics().snap(grab.sideways ? at.centerY() : at.centerX());
            float length = grab.sideways ? width : height, shown = UiMotion.appear(List.of("hud line", grab.sideways), 140);
            for (float along = 0; along < length; along += 12) {
                bar(canvas, !grab.sideways, middle, along, along + 7, PixelArt.withAlpha(color(ACCENT_SECONDARY), 0.9f * shown));
            }
        }
        if (grab.snap == null) return;
        boolean still = HudKeys.now().grid();
        guide(canvas, grab.snap.across(), true, still, at);
        guide(canvas, grab.snap.down(), false, still, at);
    }

    private static void guide(UiCanvas canvas, Guide guide, boolean upright, boolean still, UiBounds at) {
        if (guide == null) return;
        float grown = still ? 1 : UiMotion.appear(List.of("guide", upright, guide.at(), guide.place()), 130);
        float middle = upright ? at.centerY() : at.centerX();
        bar(canvas, upright, canvas.metrics().snap(guide.at()), middle + (guide.from() - middle) * grown,
                middle + (guide.to() - middle) * grown, color(ACCENT_PRIMARY));
        float near = upright ? at.x() : at.y(), far = upright ? at.right() : at.bottom();
        float edge = Math.abs(guide.at() - near) < Math.abs(guide.at() - far) ? near : far;
        boolean apart = !still && Math.abs(Math.abs(guide.at() - edge) - HudSnap.GAP) < 1 && Math.abs((near + far) / 2 - guide.at()) > 1;
        if (apart) bar(canvas, !upright, canvas.metrics().snap(middle), Math.min(guide.at(), edge), Math.max(guide.at(), edge), color(ACCENT_PRIMARY));
    }

    private static void bar(UiCanvas canvas, boolean upright, float line, float from, float to, Color ink) {
        float pixel = canvas.metrics().uiPixel();
        Color dark = PixelArt.withAlpha(color(BACKGROUND_BODY_OPAQUE), 0.45f * ink.getAlpha() / 255);
        if (upright) {
            canvas.fillRect(line - pixel, from, 3 * pixel, to - from, dark);
            canvas.fillRect(line, from, pixel, to - from, ink);
        } else {
            canvas.fillRect(from, line - pixel, to - from, 3 * pixel, dark);
            canvas.fillRect(from, line, to - from, pixel, ink);
        }
    }

    private UiBounds drawTools(UiCanvas canvas, Handle handle, float width, float height) {
        HudPiece piece = handle.piece;
        List<Cell> cells = new ArrayList<>();
        cells.add(new Cell(32, (left, middle) -> drawPlaces(canvas, handle, left, middle)));
        cells.add(axis(canvas, handle, piece.x, "X", "0 is the left edge, 50 the middle, 100 the right edge"));
        cells.add(axis(canvas, handle, piece.y, "Y", "0 is the top, 50 the middle, 100 the bottom"));
        for (var knob : piece.knobs) {
            cells.add(stepper(canvas, handle.piece.name + " " + knob.label(), knob.label(), knob.shown(), null, knob.turns(-1), knob.turns(1),
                    by -> turn(handle, knob, by), typed -> type(handle, knob, typed)));
        }
        if (piece.shown != null) {
            float wide = textWidth("Show") + 52;
            cells.add(new Cell(wide, (left, middle) -> {
                UiBounds area = new UiBounds(left, middle - TOOL / 2, wide, TOOL);
                label(canvas, "Show", left, middle, TEXT_MUTED, HorizontalAlign.LEFT);
                BooleanWidget.drawSwitch(canvas, piece.shown, area.right(), middle, piece.shown.getValue(), true, area.contains(pointer));
                tools.add(new Tool(area, null, "", null, null, false, () -> toggle(handle)));
            }));
        }
        cells.add(new Cell(38, (left, middle) -> tool(canvas, new Tool(new UiBounds(left, middle - TOOL / 2, 38, TOOL), null, "Reset", null,
                piece.changed() ? UiKit.Tone.SECONDARY : UiKit.Tone.DISABLED, false, () -> reset(List.of(handle))))));

        List<List<Cell>> rows = new ArrayList<>(List.of(new ArrayList<>()));
        float used = 0, widest = 0;
        for (Cell cell : cells) {
            if (used > 0 && used + cell.width() > width - 36) {
                rows.add(new ArrayList<>());
                used = 0;
            }
            rows.getLast().add(cell);
            used += cell.width() + 12;
            widest = Math.max(widest, used - 12);
        }
        float wide = widest + 20, high = 10 + rows.size() * (TOOL + 5) - 5;
        UiBounds box = frame(handle.at), tag = nameTag(handle, width, height);
        float below = Math.max(box.bottom(), tag.bottom()) + 6, above = Math.min(box.y(), tag.y()) - 6 - high;
        float y = below + high <= height - 8 ? below : above >= 8 ? above : height - 8 - high;
        float x = Math.clamp(box.centerX() - wide / 2, 8, Math.max(8, width - 8 - wide));
        x = canvas.metrics().snap(x);
        y = canvas.metrics().snap(y);
        if (toolsFor != handle) {
            toolsFor = handle;
            toolsShown++;
        } else if (toolsAt.equals(toolsAim) && toolsAt.width() == wide && toolsAt.contains(pointer)) {
            x = toolsAt.x();
            y = toolsAt.y();
        }
        toolsAim = new UiBounds(x, y, wide, high);
        x = canvas.metrics().snap(UiMotion.toward(List.of("hud tools x", toolsShown), x, 120));
        y = canvas.metrics().snap(UiMotion.toward(List.of("hud tools y", toolsShown), y, 120));
        UiBounds panel = new UiBounds(x, y, wide, high);
        toolsAt = panel;
        canvas.save();
        UiMotion.enter(canvas, List.of("hud tools", toolsShown), 4, 110);
        UiKit.frame(canvas, panel, color(BACKGROUND_POPUP), color(ACCENT_SECONDARY));
        tools.add(backdrop(panel));
        for (int row = 0; row < rows.size(); row++) {
            float left = x + 10, middle = y + 5 + TOOL / 2 + row * (TOOL + 5);
            for (Cell cell : rows.get(row)) {
                cell.painter().paint(left, middle);
                left += cell.width() + 12;
            }
        }
        canvas.restore();
        return panel;
    }

    private static Tool backdrop(UiBounds panel) {
        return new Tool(panel, null, "", null, UiKit.Tone.DISABLED, false, () -> {});
    }

    private void drawPlaces(UiCanvas canvas, Handle handle, float left, float middle) {
        UiBounds map = new UiBounds(left, middle - TOOL / 2, 32, TOOL);
        UiKit.field(canvas, map, false, map.contains(pointer));
        float cellWide = map.width() / 3, cellHigh = map.height() / 3, pixel = canvas.metrics().uiPixel();
        for (int column = 0; column < 3; column++) {
            for (int row = 0; row < 3; row++) {
                float x = column / 2f, y = row / 2f;
                UiBounds cell = new UiBounds(map.x() + column * cellWide, map.y() + row * cellHigh, cellWide, cellHigh);
                boolean here = Math.abs(handle.piece.x.getValue() - x) < 0.0005 && Math.abs(handle.piece.y.getValue() - y) < 0.0005;
                boolean aimed = cell.contains(pointer);
                float dotWide = (here || aimed ? 6 : 2) * pixel, dotHigh = (here || aimed ? 4 : 2) * pixel;
                canvas.fillRect(canvas.metrics().snap(cell.centerX() - dotWide / 2), canvas.metrics().snap(cell.centerY() - dotHigh / 2),
                        dotWide, dotHigh, color(here ? ACCENT_PRIMARY : aimed ? TEXT_PRIMARY : TEXT_MUTED));
                tools.add(new Tool(cell, null, "", "Put it here", null, false, () -> put(handle, x, y)));
            }
        }
    }

    private Cell axis(UiCanvas canvas, Handle handle, Setting.FloatSetting share, String label, String tip) {
        float gap = textWidth(label) + 5;
        return new Cell(gap + 44, (left, middle) -> {
            label(canvas, label, left, middle, TEXT_MUTED, HorizontalAlign.LEFT);
            float percent = Math.round(share.getValue() * 1_000) / 10f;
            DoubleConsumer type = typed -> change(handle.piece.name + " " + label, () -> share.setValue((float) (Math.clamp(typed, 0, 100) / 100)));
            number(canvas, new NumberBox(handle.piece.name + " " + label, new UiBounds(left + gap, middle - TOOL / 2, 44, TOOL),
                    plain(percent) + "%", type, by -> type.accept(percent + by)), tip);
        });
    }

    private Cell stepper(UiCanvas canvas, String name, String label, String shown, String tip, boolean down, boolean up,
            IntConsumer step, DoubleConsumer type) {
        float gap = textWidth(label) + 5, field = shown.endsWith("%") || shown.equals(MIXED) ? 40 : 28;
        return new Cell(gap + 2 * TOOL + field + 4, (left, middle) -> {
            label(canvas, label, left, middle, TEXT_MUTED, HorizontalAlign.LEFT);
            float at = left + gap, top = middle - TOOL / 2;
            tool(canvas, new Tool(new UiBounds(at, top, TOOL, TOOL), UiKit.Icon.MINUS, "", null,
                    down ? UiKit.Tone.SECONDARY : UiKit.Tone.DISABLED, true, () -> step.accept(-1)));
            number(canvas, new NumberBox(name, new UiBounds(at + TOOL + 2, top, field, TOOL), shown, type, step), tip);
            tool(canvas, new Tool(new UiBounds(at + TOOL + field + 4, top, TOOL, TOOL), UiKit.Icon.PLUS, "", null,
                    up ? UiKit.Tone.SECONDARY : UiKit.Tone.DISABLED, true, () -> step.accept(1)));
        });
    }

    private void number(UiCanvas canvas, NumberBox number, String tip) {
        UiBounds box = number.box();
        boolean typing = number.name().equals(typingIn);
        String text = typing ? draft == null ? digits(number.shown()) : draft : number.shown();
        UiKit.field(canvas, box, typing, box.contains(pointer));
        if (typing && draft == null && !text.isEmpty()) {
            float marked = textWidth(text) + 4;
            UiKit.surface(canvas, new UiBounds(box.centerX() - marked / 2, box.y() + 4, marked, box.height() - 8),
                    PixelArt.withAlpha(color(ACCENT_SECONDARY), 0.55f));
        }
        caret.draw(canvas, box, text, UiKit.CONTROL_TEXT, color(TEXT_PRIMARY), HorizontalAlign.CENTER, typing && (draft != null || text.isEmpty()));
        numbers.add(number);
        tools.add(new Tool(box, null, "", tip, null, false, () -> typeIn(number.name())));
    }

    private static String plain(float value) {
        return value == Math.rint(value) ? String.valueOf((int) value) : String.valueOf(value);
    }

    private static String digits(String shown) {
        return shown.replaceAll("[^0-9.]", "");
    }

    private void typeIn(String name) {
        commit();
        typingIn = name;
        caret.reset();
    }

    private void commit() {
        NumberBox number = typed();
        String text = draft;
        typingIn = null;
        draft = null;
        if (number == null || text == null) return;
        var found = NUMBER.matcher(text.replace(',', '.'));
        if (found.find()) number.type().accept(Double.parseDouble(found.group()));
    }

    private NumberBox typed() {
        return numbers.stream().filter(number -> number.name().equals(typingIn)).findFirst().orElse(null);
    }

    private void drawBar(UiCanvas canvas, boolean busy, UiBounds beside, float width, float height) {
        String title = trying() ? "Try this layout?" : "HUD layout", hint = trying() ? "Nothing changes until you choose" : "Drag to move, scroll to resize";
        float titleWidth = UiRenderer.measureText(title, UiRenderer.BOLD, 13).width() + 14, hintWidth = textWidth(hint) + 14;
        Cell sizes = trying() ? new Cell(0, (left, middle) -> {}) : allSizes(canvas);
        float buttons = trying() ? 74 + 6 + 82 : 20 + 4 + 20 + 4 + 20 + 8 + 44 + 6 + 62 + 6 + 50;
        float wide = 12 + titleWidth + sizes.width() + 14 + buttons + 8;
        boolean hinted = wide + hintWidth <= width - 16, titled = wide <= width - 16, sized = wide - titleWidth <= width - 16;
        if (hinted) wide += hintWidth;
        if (!titled) wide -= titleWidth;
        if (!sized) wide -= sizes.width() + 14;
        float x = canvas.metrics().snap((width - wide) / 2);
        UiBounds high = new UiBounds(x, 10, wide, BAR_HEIGHT), low = new UiBounds(x, height - HOTBAR - BAR_HEIGHT, wide, BAR_HEIGHT);
        if (barAt == null || busy || !barAt.contains(pointer) && !sharing) {
            barLow = !trying() && (!covered(low, beside, width, height) || covered(high, beside, width, height));
        }
        boolean sink = barLow;
        float away = UiMotion.toward("hud bar away", busy ? 1 : 0, 120);
        float y = UiMotion.toward("hud bar y", sink ? low.y() : high.y(), 180);
        if (away > 0) drawHints(canvas, y + BAR_HEIGHT / 2, away, width);
        if (away >= 1) return;
        UiBounds bar = new UiBounds(x, canvas.metrics().snap(y + (sink ? 10 : -10) * away), wide, BAR_HEIGHT);
        barAt = bar;
        canvas.save();
        canvas.fade(1 - away);
        UiKit.frame(canvas, bar, color(BACKGROUND_POPUP), color(ACCENT_SECONDARY));
        tools.add(backdrop(bar));
        float middle = bar.centerY(), at = x + 12;
        if (titled) {
            UiKit.title(canvas, title, at, middle, 13, HorizontalAlign.LEFT);
            at += titleWidth;
        }
        if (hinted) {
            label(canvas, hint, at, middle, TEXT_MUTED, HorizontalAlign.LEFT);
            at += hintWidth;
        }
        if (sized) sizes.painter().paint(at, middle);
        float left = bar.right() - 8 - buttons, top = middle - 10;
        if (trying()) {
            tool(canvas, new Tool(new UiBounds(left, top, 74, 20), null, "Keep mine", null, UiKit.Tone.SECONDARY, false, () -> decide(false)));
            tool(canvas, new Tool(new UiBounds(left + 80, top, 82, 20), null, "Use this one", null, UiKit.Tone.PRIMARY, false, () -> decide(true)));
        } else {
            boolean changed = handles.stream().anyMatch(handle -> handle.piece.changed());
            tool(canvas, new Tool(new UiBounds(left, top, 20, 20), null, "?", "All the keys",
                    help ? UiKit.Tone.SELECTED : UiKit.Tone.SECONDARY, false, () -> {
                        help = !help;
                        sharing = false;
                    }));
            tool(canvas, new Tool(new UiBounds(left + 24, top, 20, 20), UiKit.Icon.UNDO, "", "Undo  " + HudKeys.CTRL + " Z",
                    undo.isEmpty() ? UiKit.Tone.DISABLED : UiKit.Tone.SECONDARY, true, this::undo));
            tool(canvas, new Tool(new UiBounds(left + 48, top, 20, 20), UiKit.Icon.REDO, "", "Redo  " + HudKeys.CTRL + " Y",
                    redo.isEmpty() ? UiKit.Tone.DISABLED : UiKit.Tone.SECONDARY, true, this::redo));
            tool(canvas, new Tool(new UiBounds(left + 76, top, 44, 20), null, "Share", null,
                    sharing ? UiKit.Tone.SELECTED : UiKit.Tone.SECONDARY, false, () -> {
                        sharing = !sharing;
                        help = false;
                    }));
            tool(canvas, new Tool(new UiBounds(left + 126, top, 62, 20), null, "Reset all", null,
                    changed ? UiKit.Tone.SECONDARY : UiKit.Tone.DISABLED, false, () -> reset(handles)));
            tool(canvas, new Tool(new UiBounds(left + 194, top, 50, 20), null, "Done", null, UiKit.Tone.PRIMARY, false, this::onClose));
        }
        canvas.restore();
        UiBounds last = help ? drawHelp(canvas, bar, sink, width, height) : sharing ? drawShare(canvas, bar, sink, width) : bar;
        if (said != null && PreviewClient.nanos() - saidAt < SAID_NANOS) {
            float room = width - 16, half = Math.min(room, UiRenderer.measureText(said, UiRenderer.FONT, 11).width() + 18) / 2;
            UiKit.notice(canvas, said, Math.clamp(last.centerX(), 8 + half, width - 8 - half), sink ? last.y() - 8 : last.bottom() + 29, room);
        }
    }

    private Cell allSizes(UiCanvas canvas) {
        List<HudPiece.Knob> knobs = handles.stream().map(handle -> handle.piece.size()).toList();
        int least = knobs.stream().mapToInt(HudPiece.Knob::least).max().orElseThrow();
        int most = knobs.stream().mapToInt(HudPiece.Knob::most).min().orElseThrow();
        int[] sizes = handles.stream().filter(handle -> handle.piece.visible())
                .mapToInt(handle -> handle.piece.size().setting().getValue()).toArray();
        int size = sizes[0];
        boolean same = Arrays.stream(sizes).allMatch(each -> each == size);
        int from = same ? size : (int) Math.round(Arrays.stream(sizes).average().orElseThrow());
        DoubleConsumer type = typed -> {
            change("all sizes", () -> knobs.forEach(knob -> knob.put(Math.clamp(Math.round(typed), least, most))));
            sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 1.5f, 0.22f);
        };
        return stepper(canvas, "all sizes", "All sizes", same ? size + "%" : MIXED, "Give everything the same size",
                !same || size > least, !same || size < most, by -> type.accept(HudPiece.Knob.next(from, 10, by)), type);
    }

    private UiBounds drawShare(UiCanvas canvas, UiBounds bar, boolean sink, float width) {
        String share = "Anyone with Sequoia can click it in chat to try it.", got = "Got a code from someone? Copy it first.";
        float wide = Math.max(textWidth(share), textWidth(got)) + 28, high = 118;
        UiBounds panel = new UiBounds(canvas.metrics().snap(Math.clamp(bar.right() - 150 - wide / 2, 8, Math.max(8, width - 8 - wide))),
                canvas.metrics().snap(sink ? bar.y() - 8 - high : bar.bottom() + 8), wide, high);
        canvas.save();
        UiMotion.enter(canvas, "hud share", sink ? 6 : -6, 130);
        UiKit.frame(canvas, panel, color(BACKGROUND_POPUP), color(ACCENT_SECONDARY));
        tools.add(backdrop(panel));
        float x = panel.x() + 14, y = panel.y();
        UiKit.label(canvas, "Share your layout", x, y + 16, UiKit.CONTROL_TEXT, color(ACCENT_PRIMARY), HorizontalAlign.LEFT, true);
        label(canvas, share, x, y + 31, TEXT_MUTED, HorizontalAlign.LEFT);
        tool(canvas, new Tool(new UiBounds(x, y + 42, 66, 20), null, "Copy code", null, UiKit.Tone.PRIMARY, false, this::copyLayout));
        tool(canvas, new Tool(new UiBounds(x + 72, y + 42, 100, 20), null, "Put in guild chat", null,
                minecraft.level == null ? UiKit.Tone.DISABLED : UiKit.Tone.SECONDARY, false, this::writeInChat));
        UiKit.rule(canvas, x, y + 71, wide - 28);
        label(canvas, got, x, y + 82, TEXT_MUTED, HorizontalAlign.LEFT);
        tool(canvas, new Tool(new UiBounds(x, y + 92, 66, 20), null, "Try it", null, UiKit.Tone.SECONDARY, false, this::pasteLayout));
        canvas.restore();
        return panel;
    }

    private void drawHints(UiCanvas canvas, float middle, float shown, float width) {
        HudKeys keys = HudKeys.now();
        List<HudKeys.Help> hints = grab != null && grab.resizing() ? List.of(new HudKeys.Help(HudKeys.ALT, "From the middle"))
                : List.of(new HudKeys.Help("Shift", "Straight line"), new HudKeys.Help(HudKeys.CTRL, "Grid"),
                        new HudKeys.Help(HudKeys.ALT, "No snapping"));
        boolean[] on = grab != null && grab.resizing() ? new boolean[] {keys.free()}
                : new boolean[] {keys.straight(), keys.grid() && !keys.free(), keys.free()};
        float wide = 6;
        for (var hint : hints) wide += keyWidth(hint.keys()) + 5 + textWidth(hint.what()) + 14;
        float x = canvas.metrics().snap((width - wide) / 2);
        canvas.save();
        canvas.fade(shown);
        UiKit.surface(canvas, new UiBounds(x, middle - 11, wide, 22), PixelArt.withAlpha(color(BACKGROUND_POPUP), 0.82f));
        float cursor = x + 8;
        for (int i = 0; i < hints.size(); i++) {
            var hint = hints.get(i);
            float lit = UiMotion.toward(List.of("hud hint", hint.keys()), on[i] ? 1 : 0, 90);
            cursor = key(canvas, hint.keys(), cursor, middle, lit) + 5;
            UiKit.label(canvas, hint.what(), cursor, middle, UiKit.CONTROL_TEXT,
                    PixelArt.mix(color(TEXT_MUTED), color(TEXT_PRIMARY), lit), HorizontalAlign.LEFT, false);
            cursor += textWidth(hint.what()) + 14;
        }
        canvas.restore();
    }

    private static float keyWidth(String keys) {
        return UiRenderer.measureText(keys, UiRenderer.FONT, 9).width() + 10;
    }

    private static float key(UiCanvas canvas, String keys, float x, float middle, float lit) {
        UiBounds cap = new UiBounds(x, middle - 7, keyWidth(keys), 14);
        Color fill = PixelArt.mix(color(CONTROL_INPUT_HOVER), color(ACCENT_SECONDARY), lit);
        UiKit.surface(canvas, cap, fill);
        UiKit.label(canvas, keys, cap.centerX(), middle, 9, UiKit.contrast(fill), HorizontalAlign.CENTER, false);
        return cap.right();
    }

    private UiBounds drawHelp(UiCanvas canvas, UiBounds bar, boolean sink, float width, float height) {
        float row = Math.min(17, (height - 30) / HudKeys.ALL.size()), keys = 0, words = 0;
        for (var line : HudKeys.ALL) {
            keys = Math.max(keys, keyWidth(line.keys()));
            words = Math.max(words, textWidth(line.what()));
        }
        float wide = 14 + keys + 10 + words + 14, high = HudKeys.ALL.size() * row + 14;
        float y = sink ? Math.max(8, bar.y() - 8 - high) : Math.min(height - 8 - high, bar.bottom() + 8);
        UiBounds panel = new UiBounds(canvas.metrics().snap((width - wide) / 2), canvas.metrics().snap(y), wide, high);
        canvas.save();
        UiMotion.enter(canvas, "hud help", sink ? 6 : -6, 130);
        UiKit.frame(canvas, panel, color(BACKGROUND_POPUP), color(ACCENT_SECONDARY));
        for (int i = 0; i < HudKeys.ALL.size(); i++) {
            var line = HudKeys.ALL.get(i);
            float middle = panel.y() + 7 + row * (i + 0.5f);
            key(canvas, line.keys(), panel.x() + 14 + keys - keyWidth(line.keys()), middle, 0);
            label(canvas, line.what(), panel.x() + 14 + keys + 10, middle, TEXT_PRIMARY, HorizontalAlign.LEFT);
        }
        canvas.restore();
        tools.add(new Tool(panel, null, "", null, null, false, () -> help = false));
        return panel;
    }

    private void drawTip(UiCanvas canvas, float width) {
        Tool tool = help || grab != null ? null : toolAt(pointer);
        if (tool == null || tool.tip() == null) return;
        float wide = UiRenderer.measureText(tool.tip(), UiRenderer.FONT, 9).width() + 12;
        float x = Math.clamp(tool.box().centerX() - wide / 2, 4, Math.max(4, width - 4 - wide));
        float y = tool.box().y() >= 30 ? tool.box().y() - 24 : tool.box().bottom() + 9;
        canvas.save();
        UiMotion.enter(canvas, List.of("hud tip", tool.tip()), 3, 100);
        UiKit.panel(canvas, new UiBounds(canvas.metrics().snap(x), y, wide, 16), color(BACKGROUND_POPUP), color(ACCENT_SECONDARY));
        UiKit.label(canvas, tool.tip(), x + wide / 2, y + 8, 9, color(TEXT_PRIMARY), HorizontalAlign.CENTER, false);
        canvas.restore();
    }

    private boolean covered(UiBounds bar, UiBounds beside, float width, float height) {
        if (beside != null && overlap(bar, beside)) return true;
        return handles.stream().anyMatch(handle ->
                overlap(bar, frame(handle.at).inset(-4, -4)) || overlap(bar, nameTag(handle, width, height)));
    }

    private static boolean overlap(UiBounds a, UiBounds b) {
        return a.x() < b.right() && a.right() > b.x() && a.y() < b.bottom() && a.bottom() > b.y();
    }

    private static float textWidth(String text) {
        return UiRenderer.measureText(text, UiRenderer.FONT, UiKit.CONTROL_TEXT).width();
    }

    private static void label(UiCanvas canvas, String text, float x, float y, UiColor ink, HorizontalAlign align) {
        UiKit.label(canvas, text, x, y, UiKit.CONTROL_TEXT, color(ink), align, false);
    }

    private void tool(UiCanvas canvas, Tool tool) {
        UiKit.action(canvas, tool.box(), tool.text(), tool.box().contains(pointer), tool.tone());
        if (tool.icon() != null) {
            UiKit.icon(canvas, tool.icon(), tool.box().centerX(), tool.box().centerY(), 10,
                    color(tool.works() ? TEXT_PRIMARY : TEXT_DISABLED));
        }
        tools.add(tool);
    }

    private void drawSparks(UiCanvas canvas, long now) {
        sparks.removeIf(spark -> now - spark.bornAt() >= SPARK_NANOS);
        float pixel = canvas.metrics().uiPixel();
        for (Spark spark : sparks) {
            float life = Math.max(0, (now - spark.bornAt()) / (float) SPARK_NANOS), eased = 1 - (1 - life) * (1 - life);
            float x = spark.x() + spark.speedX() * eased, y = spark.y() + spark.speedY() * eased + 14 * life * life;
            float size = pixel * (life > 0.65f ? 1 : life > 0.35f ? 2 : 3);
            canvas.fillRect(canvas.metrics().snap(x), canvas.metrics().snap(y), size, size,
                    PixelArt.withAlpha(color(spark.bright() ? ACCENT_PRIMARY : ACCENT_SECONDARY), 1 - life * life));
        }
    }

    private void burst(UiBounds box, int count, float force) {
        if (!UiMotion.enabled()) return;
        long now = PreviewClient.nanos();
        float around = 2 * (box.width() + box.height());
        for (int i = 0; i < count; i++) {
            float along = (i + (float) Math.random()) / count * around;
            float x, y, outX = 0, outY = 0;
            if (along < box.width()) {
                x = box.x() + along;
                y = box.y();
                outY = -1;
            } else if (along < box.width() + box.height()) {
                x = box.right();
                y = box.y() + along - box.width();
                outX = 1;
            } else if (along < 2 * box.width() + box.height()) {
                x = box.right() - (along - box.width() - box.height());
                y = box.bottom();
                outY = 1;
            } else {
                x = box.x();
                y = box.bottom() - (along - 2 * box.width() - box.height());
                outX = -1;
            }
            float push = force * (0.5f + (float) Math.random());
            sparks.add(new Spark(x, y, outX * push + (float) (Math.random() - 0.5) * force, outY * push, now, i % 2 == 0));
        }
    }

    private Tool toolAt(UiPointer at) {
        for (Tool tool : tools.reversed()) if (tool.box().contains(at)) return tool;
        return null;
    }

    private boolean onTool(UiPointer at) {
        return toolAt(at) != null;
    }

    private Handle handleAt(UiPointer at) {
        if (trying() || onTool(at)) return null;
        if (chosen != null && frame(chosen.at).contains(at)) return chosen;
        for (Handle handle : topFirst()) if (frame(handle.at).contains(at)) return handle;
        return null;
    }

    private List<Handle> topFirst() {
        return handles.reversed().stream().sorted(Comparator.comparing(handle -> !handle.piece.visible())).toList();
    }

    private Corner cornerAt(UiPointer at) {
        if (trying() || onTool(at)) return null;
        List<Handle> order = new ArrayList<>(topFirst());
        if (chosen != null) order.addFirst(chosen);
        for (Handle handle : order) {
            if (handle.piece.size() == null) continue;
            for (int x = -1; x <= 1; x += 2) {
                for (int y = -1; y <= 1; y += 2) {
                    UiPointer corner = cornerPoint(frame(handle.at), x, y);
                    if (Math.abs(corner.x() - at.x()) <= CORNER && Math.abs(corner.y() - at.y()) <= CORNER) return new Corner(handle, x, y);
                }
            }
        }
        return null;
    }

    private Past remember() {
        Map<Setting<?>, Object> values = new LinkedHashMap<>();
        for (Handle handle : handles) for (var setting : handle.piece.settings()) values.put(setting, setting.getValue());
        return new Past(values);
    }

    @SuppressWarnings("unchecked")
    private static void restore(Past past) {
        past.values().forEach((setting, value) -> ((Setting<Object>) setting).setValue(value));
    }

    private void keep(Past past) {
        redo.clear();
        undo.push(past);
        while (undo.size() > UNDO_STEPS) undo.removeLast();
    }

    private void change(String what, Runnable edit) {
        long now = PreviewClient.nanos();
        if (!Objects.equals(what, lastChange) || now - lastChangeAt > SAME_CHANGE_NANOS) keep(remember());
        lastChange = what;
        lastChangeAt = now;
        edit.run();
    }

    private void turn(Handle handle, HudPiece.Knob knob, int by) {
        if (!knob.turns(by)) {
            handle.x.kick(Integer.signum(by) * 110);
            return;
        }
        change(handle.piece.name + knob.label(), () -> knob.turn(by));
        if (knob != handle.piece.size()) handle.puff.kick(0.8f);
        sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 1.5f + 0.15f * Integer.signum(by), 0.22f);
    }

    private void type(Handle handle, HudPiece.Knob knob, double typed) {
        change(handle.piece.name + knob.label(), () -> knob.put((int) Math.round(typed)));
        sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 1.5f, 0.22f);
    }

    private void put(Handle handle, float x, float y) {
        change(handle.piece.name + " put", () -> {
            handle.piece.x.setValue(x);
            handle.piece.y.setValue(y);
        });
        sound(SoundEvents.CHISELED_BOOKSHELF_INSERT, 1.1f, 0.3f);
    }

    private void say(String words) {
        said = words;
        saidAt = PreviewClient.nanos();
    }

    private void copyLayout() {
        minecraft.keyboardHandler.setClipboard(HudLayout.now().code());
        say("Copied. Paste it in chat, on Discord or anywhere else.");
    }

    private void writeInChat() {
        minecraft.setScreen(new ChatScreen("/g " + HudLayout.now().code(), false));
    }

    private void pasteLayout() {
        HudLayout copied = HudLayout.read(minecraft.keyboardHandler.getClipboard());
        if (copied == null) {
            say("No layout code copied. It starts with [seqhud:");
            return;
        }
        offered = copied;
        tryOn();
    }

    private void tryOn() {
        sharing = help = false;
        chosen = null;
        said = null;
        Past before = remember();
        offered.apply(handles.stream().map(handle -> handle.piece).toList());
        if (remember().equals(before)) {
            offered = null;
            say("This is already your layout.");
            return;
        }
        mine = before;
        sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 1.25f, 0.35f);
    }

    private void decide(boolean use) {
        if (offered != null && mine == null) {
            if (!use) {
                onClose();
                return;
            }
            tryOn();
            if (mine == null) return;
        }
        Past before = mine;
        mine = null;
        offered = null;
        decidedAt = PreviewClient.nanos();
        lastChange = null;
        if (!use) {
            restore(before);
            sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 0.9f, 0.3f);
            say("Your own layout is back.");
            return;
        }
        keep(before);
        SeqClient.configManager.save();
        handles.forEach(handle -> burst(frame(handle.at), 12, 16));
        sound(SoundEvents.CHISELED_BOOKSHELF_INSERT, 1.1f, 0.4f);
        say("It's yours now. " + HudKeys.CTRL + " Z brings the old one back.");
    }

    private void toggle(Handle handle) {
        if (handle.piece.shown == null) {
            handle.x.kick(110);
            return;
        }
        change(handle.piece.name + " show", () -> handle.piece.shown.setValue(!handle.piece.shown.getValue()));
        handle.puff.kick(handle.piece.shown.getValue() ? 1.4f : -1.2f);
        sound(SoundEvents.CHISELED_BOOKSHELF_INSERT, handle.piece.shown.getValue() ? 1.3f : 0.9f, 0.3f);
    }

    private void reset(List<Handle> which) {
        lastChange = null;
        keep(remember());
        which.forEach(handle -> handle.piece.reset());
        sound(SoundEvents.CHISELED_BOOKSHELF_INSERT, 1.1f, 0.4f);
    }

    private void undo() {
        step(undo, redo, 0.9f);
    }

    private void redo() {
        step(redo, undo, 1.1f);
    }

    private void step(Deque<Past> from, Deque<Past> to, float pitch) {
        if (from.isEmpty()) return;
        lastChange = null;
        to.push(remember());
        restore(from.pop());
        sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, pitch, 0.3f);
    }

    private void repeat(long now) {
        if (pressing == null || now < pressAgainAt) return;
        pressAgainAt = now + REPEAT_NANOS;
        Tool tool = toolAt(pointer);
        if (tool != null && tool.repeats() && tool.works() && tool.box().equals(pressing.box())) tool.press().run();
    }

    private void sound(SoundEvent event, float pitch, float volume) {
        if (UiMotion.enabled()) minecraft.getSoundManager().play(UiSound.create(event, pitch, volume));
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        UiPointer at = UiPointer.at(click);
        if (grab != null || decidedAt != Long.MIN_VALUE && PreviewClient.nanos() - decidedAt < DOUBLE_CLICK_NANOS) return true;
        commit();
        if (click.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            if (!onTool(at)) chosen = handleAt(at);
            return true;
        }
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(click, outsideScreen);
        Tool tool = toolAt(at);
        if (tool != null) {
            if (tool.works()) {
                pressing = tool.repeats() ? tool : null;
                pressAgainAt = PreviewClient.nanos() + HOLD_NANOS;
                tool.press().run();
            }
            return true;
        }
        help = sharing = false;
        Corner corner = cornerAt(at);
        chosen = corner != null ? corner.handle() : handleAt(at);
        if (chosen == null) return true;
        grab = new Grab(chosen, corner == null ? 0 : corner.x(), corner == null ? 0 : corner.y(), at, remember());
        return true;
    }

    @Override
    public boolean mouseDragged(@NotNull MouseButtonEvent click, double deltaX, double deltaY) {
        if (grab == null) return super.mouseDragged(click, deltaX, deltaY);
        UiPointer at = UiPointer.at(click);
        grab.atX = at.x();
        grab.atY = at.y();
        return true;
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent click) {
        pressing = null;
        if (grab == null || click.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseReleased(click);
        UiPointer at = UiPointer.at(click);
        grab.atX = at.x();
        grab.atY = at.y();
        follow(0, MinecraftUiRenderer.screenWidth(), MinecraftUiRenderer.screenHeight());
        Grab dropped = grab;
        grab = null;
        if (!dropped.moved) return true;
        lastChange = null;
        keep(dropped.before);
        SeqClient.configManager.save();
        if (!dropped.resizing()) {
            dropped.handle.puff.kick(-1.5f);
            dropped.handle.droppedAt = PreviewClient.nanos();
            burst(frame(dropped.handle.at), 14, 18);
        }
        sound(SoundEvents.CHISELED_BOOKSHELF_INSERT, 1, 0.4f);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double turned = scrollY != 0 ? scrollY : scrollX;
        UiPointer at = UiPointer.at(mouseX, mouseY);
        for (NumberBox number : numbers) {
            if (turned == 0 || !number.box().contains(at) || toolAt(at) == null || !toolAt(at).box().equals(number.box())) continue;
            draft = null;
            number.step().accept(turned > 0 ? 1 : -1);
            return true;
        }
        Handle handle = grab != null ? null : handleAt(UiPointer.at(mouseX, mouseY));
        if (handle == null || handle.piece.knobs.isEmpty() || turned == 0) return true;
        chosen = handle;
        boolean second = HudKeys.now().straight() && handle.piece.knobs.size() > 1;
        turn(handle, handle.piece.knobs.get(second ? 1 : 0), turned > 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        int key = event.key(), held = event.modifiers();
        if (typingIn != null && typeKey(event)) return true;
        if (trying()) {
            if (key == InputConstants.KEY_ESCAPE || HudKeys.control(held) && key == InputConstants.KEY_Z) decide(false);
            else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) decide(true);
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE && (help || sharing || grab != null)) {
            if (grab != null) {
                restore(grab.before);
                grab = null;
                sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 0.9f, 0.3f);
            }
            help = sharing = false;
            return true;
        }
        if (grab != null) return true;
        if (event.isCopy()) {
            copyLayout();
            return true;
        }
        if (event.isPaste()) {
            pasteLayout();
            return true;
        }
        if (HudKeys.control(held) && key == InputConstants.KEY_Z) {
            if (HudKeys.shift(held)) redo();
            else undo();
            return true;
        }
        if (HudKeys.control(held) && key == InputConstants.KEY_Y) {
            redo();
            return true;
        }
        if (key == InputConstants.KEY_F1 || key == InputConstants.KEY_SLASH && HudKeys.shift(held)) {
            help = !help;
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            int way = HudKeys.shift(held) ? -1 : 1, from = chosen == null ? (way > 0 ? -1 : 0) : handles.indexOf(chosen);
            chosen = handles.get(Math.floorMod(from + way, handles.size()));
            chosen.puff.kick(0.9f);
            return true;
        }
        Handle handle = chosen != null ? chosen : handleAt(pointer);
        if (handle == null) return super.keyPressed(event);
        switch (key) {
            case InputConstants.KEY_LEFT -> nudge(handle, -1, 0, held);
            case InputConstants.KEY_RIGHT -> nudge(handle, 1, 0, held);
            case InputConstants.KEY_UP -> nudge(handle, 0, -1, held);
            case InputConstants.KEY_DOWN -> nudge(handle, 0, 1, held);
            case InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> toggle(handle);
            case InputConstants.KEY_EQUALS, InputConstants.KEY_ADD -> grow(handle, 1);
            case InputConstants.KEY_MINUS -> grow(handle, -1);
            default -> {
                return super.keyPressed(event);
            }
        }
        chosen = handle;
        return true;
    }

    private boolean typeKey(KeyEvent event) {
        NumberBox number = typed();
        if (number == null) {
            typingIn = draft = null;
            return false;
        }
        int by = HudKeys.shift(event.modifiers()) ? 10 : 1;
        switch (event.key()) {
            case InputConstants.KEY_ESCAPE -> typingIn = draft = null;
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> commit();
            case InputConstants.KEY_TAB -> {
                int next = numbers.indexOf(number) + (by == 10 ? -1 : 1);
                typeIn(numbers.get(Math.floorMod(next, numbers.size())).name());
            }
            case InputConstants.KEY_BACKSPACE, InputConstants.KEY_DELETE -> {
                draft = draft == null || draft.isEmpty() ? "" : draft.substring(0, draft.length() - 1);
                caret.reset();
            }
            case InputConstants.KEY_UP, InputConstants.KEY_DOWN -> {
                draft = null;
                number.step().accept(event.key() == InputConstants.KEY_UP ? by : -by);
            }
            default -> {
                if (event.isPaste()) {
                    String pasted = digits(minecraft.keyboardHandler.getClipboard().replace(',', '.'));
                    draft = pasted.substring(0, Math.min(6, pasted.length()));
                } else if (event.isCopy()) {
                    minecraft.keyboardHandler.setClipboard(draft == null ? digits(number.shown()) : draft);
                }
            }
        }
        return true;
    }

    @Override
    public boolean charTyped(@NotNull CharacterEvent event) {
        String typed = TextInputHelper.getTypedText(event);
        if (typingIn == null) return super.charTyped(event);
        if (typed == null || !typed.matches("[0-9.,]") || draft != null && draft.length() >= 6) return true;
        draft = draft == null ? typed : draft + typed;
        caret.reset();
        return true;
    }

    private void grow(Handle handle, int by) {
        if (handle.piece.size() != null) turn(handle, handle.piece.size(), by);
    }

    private void nudge(Handle handle, int x, int y, int held) {
        float width = MinecraftUiRenderer.screenWidth(), height = MinecraftUiRenderer.screenHeight();
        HudPiece piece = handle.piece;
        UiBounds at = piece.bounds(width, height), room = piece.room(width, height);
        change(piece.name + " nudge", () -> {
            if (!HudKeys.control(held)) {
                float far = HudKeys.shift(held) ? 10 : 1;
                piece.place(at.x() + x * far, at.y() + y * far, width, height);
                return;
            }
            var others = neighbours(handle, width, height);
            float left = x == 0 ? at.x() : HudSnap.jump(at.x(), at.width(), room.x(), room.right(),
                    others.stream().map(other -> new float[] {other.x(), other.width()}).toList(), x);
            float top = y == 0 ? at.y() : HudSnap.jump(at.y(), at.height(), room.y(), room.bottom(),
                    others.stream().map(other -> new float[] {other.y(), other.height()}).toList(), y);
            piece.place(left, top, width, height);
        });
    }

    @Override
    public void removed() {
        if (grab != null) restore(grab.before);
        if (mine != null) restore(mine);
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
}
