package com.seqwawa.seq.ui

import com.seqwawa.seq.config.Setting
import com.seqwawa.seq.ui.unlock.PreviewClient
import com.seqwawa.seq.utils.TextInputHelper
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer
import com.seqwawa.seq.utils.rendering.UiCanvas
import java.awt.Color
import kotlin.math.roundToInt
import net.minecraft.client.Minecraft

object UiMotion {
    private const val MISSED_FRAMES = 3
    private const val KEPT_FRAMES = 60
    private val setting = Setting.BooleanSetting("animate_menus", "ui", true).apply {
        setPresentation(
            "Animate menus",
            "Buttons press, lists unfold and pages ease in. Turn off to make every change instant.",
            null)
    }
    private val tracks = HashMap<Any, Track>()
    private var frame = 0L

    internal var layer = 0
    private var scrolls = 0

    private data class Spot(val kind: String, val layer: Int, val scrolls: Int, val x: Int, val y: Int)

    private class Track(var from: Int, var to: Int, var since: Long, var seen: Long, var nanos: Long) {
        fun share(now: Long): Float {
            val left = 1 - ((now - since) / nanos.toFloat()).coerceIn(0f, 1f)
            return 1 - left * left * left
        }
    }

    @JvmStatic fun setting() = setting

    @JvmStatic fun enabled() = frame > 0 && setting.value

    @JvmStatic fun nextFrame() {
        frame++
        if (frame % KEPT_FRAMES == 0L) tracks.values.removeIf { frame - it.seen > KEPT_FRAMES }
    }

    @JvmStatic fun scrolled() {
        scrolls++
    }

    @JvmStatic fun spot(kind: String, x: Float, y: Float): Any = Spot(kind, layer, scrolls, (x * 2).roundToInt(), (y * 2).roundToInt())

    private inline fun follow(key: Any, first: Int, target: Int, millis: Int, value: (Track, Float) -> Int): Int {
        val now = PreviewClient.nanos()
        val old = tracks[key]
        val track = if (old != null && frame - old.seen <= MISSED_FRAMES) old
            else Track(first, first, now, frame, 1).also { tracks[key] = it }
        track.seen = frame
        if (track.to != target) {
            track.from = value(track, track.share(now))
            track.to = target
            track.since = now
            track.nanos = millis * 1_000_000L
        }
        return value(track, track.share(now))
    }

    private fun number(key: Any, first: Float, target: Float, millis: Int): Float =
        Float.fromBits(follow(key, first.toRawBits(), target.toRawBits(), millis) { track, share ->
            val from = Float.fromBits(track.from)
            (from + (Float.fromBits(track.to) - from) * share).toRawBits()
        })

    @JvmStatic fun toward(key: Any, target: Float, millis: Int) =
        if (enabled()) number(key, target, target, millis) else target

    @JvmStatic fun appear(key: Any, millis: Int) = if (enabled()) number(key, 0f, 1f, millis) else 1f

    @JvmStatic fun tint(key: Any, target: Color, millis: Int): Color {
        if (!enabled()) return target
        val argb = follow(key, target.rgb, target.rgb, millis) { track, share -> blend(track.from, track.to, share) }
        return if (argb == target.rgb) target else Color(argb, true)
    }

    private fun blend(from: Int, to: Int, share: Float): Int {
        if (share >= 1f || from == to) return to
        var argb = 0
        for (shift in 24 downTo 0 step 8) {
            val a = from ushr shift and 255
            argb = argb or ((a + ((to ushr shift and 255) - a) * share).roundToInt() shl shift)
        }
        return argb
    }

    @JvmStatic fun press(x: Float, y: Float, hovered: Boolean): Float {
        if (!enabled()) return 0f
        val down = hovered && (PreviewClient.pressed ||
            MinecraftUiRenderer.previewPointer == null && TextInputHelper.leftMouseDown(Minecraft.getInstance()))
        return toward(spot("press", x, y), if (down) 1f else 0f, if (down) 40 else 150)
    }

    @JvmStatic fun enter(canvas: UiCanvas, key: Any, rise: Float, millis: Int) {
        val shown = appear(key, millis)
        if (shown >= 1f) return
        canvas.fade(shown)
        canvas.translate(0f, canvas.metrics().snap((1 - shown) * rise))
    }
}
