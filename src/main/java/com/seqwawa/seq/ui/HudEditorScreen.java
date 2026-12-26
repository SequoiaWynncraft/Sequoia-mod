package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.ui.HudSnap.Guide;
import com.seqwawa.seq.ui.unlock.PixelArt;
import com.seqwawa.seq.ui.unlock.PreviewClient;
import com.seqwawa.seq.ui.unlock.UiSound;
import com.seqwawa.seq.ui.widget.BooleanWidget;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.jetbrains.annotations.NotNull;

public final class HudEditorScreen extends SequoiaScreen {
    private static final float REACH = 6;
    private static final float TOOL = 18;
    private static final float TOOLS_HEIGHT = TOOL + 10;
    private static final float BAR_HEIGHT = 30;
    private static final float HOTBAR = 58;
    private static final int UNDO_STEPS = 50;
    private static final long SAME_CHANGE_NANOS = 700_000_000L;
    private static final long WAKE_NANOS = 70_000_000L;
    private static final long SPARK_NANOS = 480_000_000L;

    private static final class Handle {
        final HudPiece piece;
        final Spring x = new Spring(560, 28);
        final Spring y = new Spring(560, 28);
        UiBounds at;
        final Spring lean = new Spring(300, 15);
        final Spring puff = new Spring(520, 19);
        float centreX = Float.NaN;
        float pace;
        long droppedAt = Long.MIN_VALUE;
        boolean woken;

        Handle(HudPiece piece) {
            this.piece = piece;
        }
    }

    private record Tool(UiBounds box, UiKit.Icon icon, String text, UiKit.Tone tone, Runnable press) {}

    private record Spark(float x, float y, float speedX, float speedY, float size, long bornAt, boolean bright) {}

    private record Past(Map<Setting<?>, Object> values) {}

    private final Screen parent;
    private final List<Handle> handles = HudPiece.all().stream().map(Handle::new).toList();
    private final Deque<Past> undo = new ArrayDeque<>();
    private final List<Tool> tools = new ArrayList<>();
    private final List<Spark> sparks = new ArrayList<>();
    private final long openedAt = PreviewClient.nanos();
    private UiPointer pointer = UiPointer.ORIGIN;
    private Handle chosen;
    private Handle held;
    private boolean moved;
    private float gripX;
    private float gripY;
    private Guide across;
    private Guide down;
    private long lastFrame = openedAt;
    private String lastChange;
    private long lastChangeAt;
    private Past before;

    public HudEditorScreen(Screen parent) {
        super(Component.literal("HUD layout"));
        this.parent = parent;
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
        UiRenderer.renderScreen(this, this::draw);
    }

    private void draw(UiCanvas canvas) {
        long now = PreviewClient.nanos();
        float seconds = Math.clamp((now - lastFrame) / 1e9f, 0, 0.1f);
        lastFrame = now;
        float width = canvas.metrics().width(), height = canvas.metrics().height();
        Handle under = held != null ? held : handleAt(pointer, width, height);
        tools.clear();
        for (int i = 0; i < handles.size(); i++) {
            Handle handle = handles.get(i);
            if (!handle.woken && now - openedAt >= i * WAKE_NANOS) {
                handle.woken = true;
                handle.puff.kick(1.6f);
            }
            handle.at = handle.piece.bounds(width, height);
            animate(handle, seconds);
        }
        guide(canvas, across, true, width, height);
        guide(canvas, down, false, width, height);
        for (Handle handle : handles) if (handle != chosen) drawPiece(canvas, handle, handle == under, now, width, height);
        if (chosen != null) drawPiece(canvas, chosen, true, now, width, height);
        drawSparks(canvas, now);
        boolean busy = held != null && moved;
        UiBounds beside = chosen == null || busy ? null : drawTools(canvas, chosen, width, height);
        drawBar(canvas, busy, beside, width, height);
    }

    private static void animate(Handle handle, float seconds) {
        UiBounds at = handle.at;
        handle.x.settle(seconds, 0);
        handle.y.settle(seconds, 0);
        float centre = at.centerX() + handle.x.value;
        if (seconds > 0) {
            float pace = Float.isNaN(handle.centreX) ? 0 : (centre - handle.centreX) / seconds;
            handle.pace += (pace - handle.pace) * Math.min(1, seconds * 14);
            handle.centreX = centre;
        }
        float most = Math.clamp(700 / Math.max(1, at.width()), 1.5f, 7);
        handle.lean.settle(seconds, UiMotion.enabled() ? Math.clamp(handle.pace * 0.008f, -most, most) : 0);
        handle.puff.settle(seconds, 0);
    }

    private static UiBounds frame(UiBounds at) {
        float left = Math.max(1, at.x() - 6), top = Math.max(1, at.y() - 4);
        return new UiBounds(left, top, Math.min(MinecraftUiRenderer.screenWidth() - 1, at.right() + 6) - left,
                Math.min(MinecraftUiRenderer.screenHeight() - 1, at.bottom() + 4) - top);
    }

    private UiBounds nameTag(Handle handle, float width, float height) {
        UiBounds box = frame(handle.at);
        float wide = UiRenderer.measureText(nameOf(handle.piece), UiRenderer.FONT, 9).width() + 10, high = 14;
        boolean right = box.centerX() * 2 > width;
        float near = right ? box.right() - wide : box.x(), other = right ? box.x() : box.right() - wide;
        UiBounds room = new UiBounds(0, 0, width, height), fallback = null;
        for (float[] at : new float[][] {
            {near, box.y() - high - 2}, {other, box.y() - high - 2}, {near, box.bottom() + 2}, {other, box.bottom() + 2},
            {box.x() - wide - 2, box.y()}, {box.right() + 2, box.y()}
        }) {
            UiBounds tag = new UiBounds(at[0], at[1], wide, high);
            if (tag.x() < 0 || tag.y() < 0 || tag.right() > room.right() || tag.bottom() > room.bottom()) continue;
            if (fallback == null) fallback = tag;
            if (handles.stream().noneMatch(next -> next != handle && overlap(tag, frame(next.at)))) return tag;
        }
        return fallback != null ? fallback : new UiBounds(near, box.y(), wide, high);
    }

    private static String nameOf(HudPiece piece) {
        return piece.visible() ? piece.name : piece.name + " (off)";
    }

    private void drawPiece(UiCanvas canvas, Handle handle, boolean hot, long now, float width, float height) {
        HudPiece piece = handle.piece;
        UiBounds at = handle.at;
        float wake = UiMotion.enabled()
                ? Math.clamp((now - openedAt - handles.indexOf(handle) * WAKE_NANOS) / 200e6f, 0, 1) : 1;
        if (wake <= 0) return;
        float lift = UiMotion.toward(List.of("hud lift", piece.name), handle == held ? 1 : 0, 120);
        float glow = UiMotion.toward(List.of("hud glow", piece.name), hot ? 1 : 0, 130);
        float solid = UiMotion.toward(List.of("hud solid", piece.name), piece.visible() ? 1 : hot ? 0.4f : 0.08f, 160);
        float scale = 1 + 0.03f * lift + 0.045f * handle.puff.value;
        float left = handle.x.value, top = handle.y.value - 3 * lift;

        canvas.save();
        canvas.fade(wake);
        if (left != 0 || top != 0 || scale != 1 || handle.lean.value != 0) {
            canvas.translate(at.centerX() + left, at.centerY() + top);
            canvas.rotateDegrees(handle.lean.value);
            canvas.scale(scale, scale);
            canvas.translate(-at.centerX(), -at.centerY());
        }
        UiBounds box = frame(at);
        if (lift > 0) {
            UiKit.surface(canvas, new UiBounds(box.x(), box.y() + 5 * lift, box.width(), box.height()),
                    new Color(0, 0, 0, Math.round(70 * lift)));
        }
        Color accent = color(ACCENT_SECONDARY);
        UiKit.surface(canvas, box, PixelArt.withAlpha(PixelArt.mix(accent, color(BACKGROUND_BODY_OPAQUE), 0.6f), 0.42f * glow));
        UiKit.outline(canvas, box, PixelArt.withAlpha(accent, (0.55f + 0.45f * glow) * Math.min(1, 0.35f + solid + glow)));
        canvas.save();
        canvas.fade(solid);
        long dropped = handle.droppedAt == Long.MIN_VALUE ? 1_000 : (now - handle.droppedAt) / 1_000_000L;
        piece.draw(canvas, at, (now - openedAt) / 1_000_000L, UiMotion.enabled() ? dropped : 1_000, lift);
        canvas.restore();
        drawName(canvas, handle, box, glow, width, height);
        canvas.restore();
    }

    private void drawName(UiCanvas canvas, Handle handle, UiBounds box, float glow, float width, float height) {
        String text = nameOf(handle.piece);
        UiBounds aim = nameTag(handle, width, height);
        UiBounds tag = new UiBounds(
                box.x() + canvas.metrics().snap(UiMotion.toward(List.of("tag x", handle), aim.x() - box.x(), 140)),
                box.y() + canvas.metrics().snap(UiMotion.toward(List.of("tag y", handle), aim.y() - box.y(), 140)),
                aim.width(), aim.height());
        Color fill = PixelArt.mix(color(BACKGROUND_BODY_OPAQUE), color(ACCENT_SECONDARY), glow);
        UiKit.surface(canvas, tag, PixelArt.withAlpha(fill, 0.75f + 0.25f * glow));
        UiKit.label(canvas, text, tag.centerX(), tag.centerY(), 9, UiKit.contrast(fill), HorizontalAlign.CENTER, false);
    }

    private void guide(UiCanvas canvas, Guide guide, boolean upright, float width, float height) {
        if (guide == null || held == null) return;
        UiBounds at = held.at;
        float grown = UiMotion.appear(List.of("guide", upright, guide.at()), 170);
        float middle = upright ? at.centerY() : at.centerX();
        float from = middle + (guide.from() - middle) * grown, to = middle + (guide.to() - middle) * grown;
        float pixel = canvas.metrics().uiPixel(), line = canvas.metrics().snap(guide.at());
        Color dark = PixelArt.withAlpha(color(BACKGROUND_BODY_OPAQUE), 0.45f), bright = color(ACCENT_PRIMARY);
        if (upright) {
            canvas.fillRect(line - pixel, from, 3 * pixel, to - from, dark);
            canvas.fillRect(line, from, pixel, to - from, bright);
        } else {
            canvas.fillRect(from, line - pixel, to - from, 3 * pixel, dark);
            canvas.fillRect(from, line, to - from, pixel, bright);
        }
    }

    private UiBounds drawTools(UiCanvas canvas, Handle handle, float width, float height) {
        HudPiece piece = handle.piece;
        if (piece.knobs.isEmpty() && !piece.changed()) return null;
        float wide = 10;
        for (var knob : piece.knobs) wide += textWidth(knob.label()) + 5 + 2 * TOOL + 34 + 12;
        if (piece.shown != null) wide += textWidth("Show") + 52 + 12;
        wide += 48;
        UiBounds box = frame(handle.at), tag = nameTag(handle, width, height);
        float below = Math.max(box.bottom(), tag.bottom()) + 6, above = Math.min(box.y(), tag.y()) - 6 - TOOLS_HEIGHT;
        float y = below + TOOLS_HEIGHT <= height - 8 ? below : above >= 8 ? above : height - 8 - TOOLS_HEIGHT;
        float x = Math.clamp(box.centerX() - wide / 2, 8, Math.max(8, width - 8 - wide));
        x = canvas.metrics().snap(UiMotion.toward("hud tools x", x, 160));
        y = canvas.metrics().snap(UiMotion.toward("hud tools y", y, 160));
        UiBounds panel = new UiBounds(x, y, wide, TOOLS_HEIGHT);
        canvas.save();
        UiMotion.enter(canvas, "hud tools", 5, 150);
        UiKit.frame(canvas, panel, color(BACKGROUND_POPUP), color(ACCENT_SECONDARY));
        float cursor = x + 10, middle = panel.centerY();
        for (var knob : piece.knobs) {
            label(canvas, knob.label(), cursor, middle, TEXT_MUTED, HorizontalAlign.LEFT);
            cursor += textWidth(knob.label()) + 5;
            tool(canvas, new Tool(new UiBounds(cursor, middle - TOOL / 2, TOOL, TOOL), UiKit.Icon.MINUS, "",
                    knob.turns(-1) ? UiKit.Tone.SECONDARY : UiKit.Tone.DISABLED, () -> turn(handle, knob, -1)));
            label(canvas, String.valueOf(knob.setting().getValue()), cursor + TOOL + 17, middle, TEXT_PRIMARY, HorizontalAlign.CENTER);
            tool(canvas, new Tool(new UiBounds(cursor + TOOL + 34, middle - TOOL / 2, TOOL, TOOL), UiKit.Icon.PLUS, "",
                    knob.turns(1) ? UiKit.Tone.SECONDARY : UiKit.Tone.DISABLED, () -> turn(handle, knob, 1)));
            cursor += 2 * TOOL + 34 + 12;
        }
        if (piece.shown != null) {
            label(canvas, "Show", cursor, middle, TEXT_MUTED, HorizontalAlign.LEFT);
            float right = cursor + textWidth("Show") + 52;
            UiBounds area = new UiBounds(cursor, panel.y(), right - cursor, panel.height());
            BooleanWidget.drawSwitch(canvas, piece.shown, right, middle, piece.shown.getValue(), true, area.contains(pointer));
            tools.add(new Tool(area, null, "", null, () -> change(piece.name + " show", handle, () ->
                    piece.shown.setValue(!piece.shown.getValue()))));
            cursor = right + 12;
        }
        tool(canvas, new Tool(new UiBounds(cursor, middle - TOOL / 2, 38, TOOL), null, "Reset",
                piece.changed() ? UiKit.Tone.SECONDARY : UiKit.Tone.DISABLED, () -> reset(List.of(handle))));
        canvas.restore();
        return panel;
    }

    private void drawBar(UiCanvas canvas, boolean busy, UiBounds beside, float width, float height) {
        String title = "HUD layout", hint = "Drag to move, scroll to resize";
        float titleWidth = UiRenderer.measureText(title, UiRenderer.BOLD, 13).width();
        float wide = 12 + titleWidth + 10 + textWidth(hint) + 14 + 44 + 6 + 62 + 6 + 50 + 8;
        boolean brief = wide > width - 16;
        if (brief) wide -= textWidth(hint) + 10;
        float x = canvas.metrics().snap((width - wide) / 2);
        UiBounds high = new UiBounds(x, 10, wide, BAR_HEIGHT), low = new UiBounds(x, height - HOTBAR - BAR_HEIGHT, wide, BAR_HEIGHT);
        boolean sink = !covered(low, beside, width, height) || covered(high, beside, width, height);
        float away = UiMotion.toward("hud bar away", busy ? 1 : 0, 150);
        float y = UiMotion.toward("hud bar y", sink ? low.y() : high.y(), 220) + (sink ? 14 : -14) * away;
        if (away >= 1) return;
        UiBounds bar = new UiBounds(x, canvas.metrics().snap(y), wide, BAR_HEIGHT);
        canvas.save();
        canvas.fade(1 - away);
        UiKit.frame(canvas, bar, color(BACKGROUND_POPUP), color(ACCENT_SECONDARY));
        float middle = bar.centerY();
        UiKit.title(canvas, title, x + 12, middle, 13, HorizontalAlign.LEFT);
        if (!brief) label(canvas, hint, x + 12 + titleWidth + 10, middle, TEXT_MUTED, HorizontalAlign.LEFT);
        float right = bar.right() - 8;
        tool(canvas, new Tool(new UiBounds(right - 50, middle - 10, 50, 20), null, "Done", UiKit.Tone.PRIMARY, this::onClose));
        tool(canvas, new Tool(new UiBounds(right - 118, middle - 10, 62, 20), null, "Reset all",
                handles.stream().anyMatch(handle -> handle.piece.changed()) ? UiKit.Tone.SECONDARY : UiKit.Tone.DISABLED,
                () -> reset(handles)));
        tool(canvas, new Tool(new UiBounds(right - 168, middle - 10, 44, 20), null, "Undo",
                undo.isEmpty() ? UiKit.Tone.DISABLED : UiKit.Tone.SECONDARY, this::undo));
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

    private static void label(UiCanvas canvas, String text, float x, float y, com.seqwawa.seq.ui.theme.UiColor ink, HorizontalAlign align) {
        UiKit.label(canvas, text, x, y, UiKit.CONTROL_TEXT, color(ink), align, false);
    }

    private void tool(UiCanvas canvas, Tool tool) {
        UiKit.action(canvas, tool.box(), tool.text(), tool.box().contains(pointer), tool.tone());
        if (tool.icon() != null) {
            UiKit.icon(canvas, tool.icon(), tool.box().centerX(), tool.box().centerY(), 10,
                    color(tool.tone() == UiKit.Tone.DISABLED ? TEXT_DISABLED : TEXT_PRIMARY));
        }
        tools.add(tool);
    }

    private void drawSparks(UiCanvas canvas, long now) {
        sparks.removeIf(spark -> now - spark.bornAt() >= SPARK_NANOS);
        float pixel = canvas.metrics().uiPixel();
        for (Spark spark : sparks) {
            float age = Math.max(0, (now - spark.bornAt()) / 1e9f), life = age * 1e9f / SPARK_NANOS;
            float eased = 1 - (1 - life) * (1 - life);
            float x = spark.x() + spark.speedX() * eased, y = spark.y() + spark.speedY() * eased + 26 * life * life;
            float size = pixel * spark.size() * (life > 0.65f ? 1 : life > 0.35f ? 2 : 3);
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
            sparks.add(new Spark(x, y, outX * push + (float) (Math.random() - 0.5) * force, outY * push, 1, now, i % 2 == 0));
        }
    }

    private Handle handleAt(UiPointer at, float width, float height) {
        if (tools.stream().anyMatch(tool -> tool.box().contains(at))) return null;
        if (chosen != null && frame(chosen.piece.bounds(width, height)).contains(at)) return chosen;
        for (Handle handle : handles.reversed()) if (frame(handle.piece.bounds(width, height)).contains(at)) return handle;
        return null;
    }

    private Past remember() {
        Map<Setting<?>, Object> values = new LinkedHashMap<>();
        for (Handle handle : handles) for (var setting : handle.piece.settings()) values.put(setting, setting.getValue());
        return new Past(values);
    }

    private void keep(Past past) {
        undo.push(past);
        while (undo.size() > UNDO_STEPS) undo.removeLast();
    }

    private void change(String what, Handle handle, Runnable edit) {
        long now = PreviewClient.nanos();
        if (!Objects.equals(what, lastChange) || now - lastChangeAt > SAME_CHANGE_NANOS) keep(remember());
        lastChange = what;
        lastChangeAt = now;
        edit.run();
        handle.puff.kick(1.1f);
    }

    private void turn(Handle handle, HudPiece.Knob knob, int by) {
        if (!knob.turns(by)) {
            handle.x.kick(by * 90);
            return;
        }
        change(handle.piece.name + knob.label(), handle, () -> knob.turn(by));
        sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 1.5f + 0.15f * by, 0.25f);
    }

    private void glide(Runnable edit) {
        float width = MinecraftUiRenderer.screenWidth(), height = MinecraftUiRenderer.screenHeight();
        List<UiBounds> from = handles.stream().map(handle -> handle.piece.bounds(width, height)).toList();
        edit.run();
        for (int i = 0; i < handles.size(); i++) {
            UiBounds to = handles.get(i).piece.bounds(width, height);
            handles.get(i).x.shift(from.get(i).centerX() - to.centerX());
            handles.get(i).y.shift(from.get(i).centerY() - to.centerY());
        }
    }

    private void reset(List<Handle> chosen) {
        keep(remember());
        lastChange = null;
        glide(() -> chosen.forEach(handle -> handle.piece.settings().forEach(Setting::reset)));
        sound(SoundEvents.CHISELED_BOOKSHELF_INSERT, 1.1f, 0.4f);
    }

    @SuppressWarnings("unchecked")
    private void undo() {
        if (undo.isEmpty()) return;
        Past past = undo.pop();
        lastChange = null;
        glide(() -> past.values().forEach((setting, value) -> ((Setting<Object>) setting).setValue(value)));
        sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 0.9f, 0.3f);
    }

    private void sound(SoundEvent event, float pitch, float volume) {
        if (UiMotion.enabled()) minecraft.getSoundManager().play(UiSound.create(event, pitch, volume));
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(click, outsideScreen);
        UiPointer at = UiPointer.at(click);
        for (Tool tool : List.copyOf(tools)) {
            if (!tool.box().contains(at)) continue;
            if (tool.tone() != UiKit.Tone.DISABLED) tool.press().run();
            return true;
        }
        float width = MinecraftUiRenderer.screenWidth(), height = MinecraftUiRenderer.screenHeight();
        chosen = handleAt(at, width, height);
        if (chosen == null) return true;
        held = chosen;
        moved = false;
        before = remember();
        UiBounds box = held.piece.bounds(width, height);
        gripX = at.x() - box.x();
        gripY = at.y() - box.y();
        held.puff.kick(0.9f);
        sound(SoundEvents.CHISELED_BOOKSHELF_PICKUP, 1.25f, 0.35f);
        return true;
    }

    @Override
    public boolean mouseDragged(@NotNull MouseButtonEvent click, double deltaX, double deltaY) {
        if (held == null) return super.mouseDragged(click, deltaX, deltaY);
        UiPointer at = UiPointer.at(click);
        float width = MinecraftUiRenderer.screenWidth(), height = MinecraftUiRenderer.screenHeight();
        UiBounds was = held.piece.bounds(width, height), room = held.piece.room(width, height);
        float left = Math.clamp(at.x() - gripX, room.x(), Math.max(room.x(), room.right() - was.width()));
        float top = Math.clamp(at.y() - gripY, room.y(), Math.max(room.y(), room.bottom() - was.height()));
        if (!moved && Math.abs(left - was.x()) + Math.abs(top - was.y()) < 1.5f) return true;
        moved = true;
        boolean free = (click.modifiers() & InputConstants.MOD_SHIFT) != 0;
        HudSnap snap = free ? new HudSnap(left, top, null, null) : HudSnap.of(
                new UiBounds(left, top, was.width(), was.height()), room, handles.stream()
                        .filter(handle -> handle != held && handle.piece.visible())
                        .map(handle -> handle.piece.bounds(width, height)).toList(), REACH);
        held.piece.place(snap.x(), snap.y(), width, height);
        UiBounds is = held.piece.bounds(width, height);
        boolean newAcross = !sameLine(across, snap.across()), newDown = !sameLine(down, snap.down());
        if (newAcross) held.x.shift(was.x() - is.x());
        if (newDown) held.y.shift(was.y() - is.y());
        if (newAcross && snap.across() != null || newDown && snap.down() != null) {
            boolean both = snap.across() != null && snap.down() != null;
            sound(SoundEvents.AMETHYST_BLOCK_CHIME, both ? 1.9f : 1.6f, 0.18f);
            if (both) burst(frame(is), 14, 18);
        }
        across = snap.across();
        down = snap.down();
        return true;
    }

    private static boolean sameLine(Guide a, Guide b) {
        return a == null ? b == null : b != null && a.at() == b.at();
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent click) {
        if (held == null || click.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseReleased(click);
        Handle dropped = held;
        held = null;
        across = null;
        down = null;
        if (moved) {
            keep(before);
            lastChange = null;
            SeqClient.configManager.save();
            UiBounds at = dropped.piece.bounds(MinecraftUiRenderer.screenWidth(), MinecraftUiRenderer.screenHeight());
            dropped.puff.kick(-1.8f);
            dropped.droppedAt = PreviewClient.nanos();
            burst(frame(at), 22, 26);
            sound(SoundEvents.CHISELED_BOOKSHELF_INSERT, 1, 0.45f);
        }
        moved = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        Handle handle = handleAt(UiPointer.at(mouseX, mouseY), MinecraftUiRenderer.screenWidth(), MinecraftUiRenderer.screenHeight());
        if (held != null || handle == null || handle.piece.knobs.isEmpty() || scrollY == 0) return true;
        chosen = handle;
        turn(handle, handle.piece.knobs.getFirst(), scrollY > 0 ? 1 : -1);
        return true;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        if (held != null) return true;
        int key = event.key();
        if (key == InputConstants.KEY_Z && (event.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0) {
            undo();
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            int step = (event.modifiers() & InputConstants.MOD_SHIFT) != 0 ? -1 : 1;
            int from = chosen == null ? (step > 0 ? -1 : 0) : handles.indexOf(chosen);
            chosen = handles.get(Math.floorMod(from + step, handles.size()));
            chosen.puff.kick(0.9f);
            return true;
        }
        if (chosen != null) {
            float far = (event.modifiers() & InputConstants.MOD_SHIFT) != 0 ? 10 : 1;
            switch (key) {
                case InputConstants.KEY_LEFT -> nudge(-far, 0);
                case InputConstants.KEY_RIGHT -> nudge(far, 0);
                case InputConstants.KEY_UP -> nudge(0, -far);
                case InputConstants.KEY_DOWN -> nudge(0, far);
                default -> {
                    return super.keyPressed(event);
                }
            }
            return true;
        }
        return super.keyPressed(event);
    }

    private void nudge(float x, float y) {
        float width = MinecraftUiRenderer.screenWidth(), height = MinecraftUiRenderer.screenHeight();
        HudPiece piece = chosen.piece;
        long now = PreviewClient.nanos();
        String what = piece.name + " nudge";
        if (!what.equals(lastChange) || now - lastChangeAt > SAME_CHANGE_NANOS) keep(remember());
        lastChange = what;
        lastChangeAt = now;
        glide(() -> {
            UiBounds at = piece.bounds(width, height);
            piece.place(at.x() + x, at.y() + y, width, height);
        });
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
}
