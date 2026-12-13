package com.seqwawa.seq.ui

import com.seqwawa.seq.managers.ThemeManager.color
import com.seqwawa.seq.ui.theme.UiColor.*
import com.seqwawa.seq.utils.rendering.UiCanvas
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign
import com.seqwawa.seq.utils.rendering.UiCanvas.TextStyle
import com.seqwawa.seq.utils.rendering.UiCanvas.VerticalAlign
import com.seqwawa.seq.utils.rendering.UiRenderer
import java.awt.Color

object UiKit {
    enum class Tone { PRIMARY, SECONDARY, DANGER, DISABLED }

    @JvmStatic fun surface(canvas: UiCanvas, box: UiBounds, fill: Color) {
        canvas.fillSteppedRect(box.x, box.y, box.width, box.height, 1f, fill, null)
    }

    @JvmStatic @JvmOverloads fun panel(canvas: UiCanvas, box: UiBounds, fill: Color, edge: Color, pixel: Float = 1f) {
        canvas.fillSteppedRect(box.x, box.y, box.width, box.height, pixel, fill, edge)
    }

    @JvmStatic fun field(canvas: UiCanvas, box: UiBounds, focused: Boolean, hovered: Boolean) {
        panel(canvas, box, color(if (hovered) CONTROL_INPUT_HOVER else CONTROL_INPUT),
            color(if (focused) ACCENT_PRIMARY else ACCENT_DIVIDER))
    }

    @JvmStatic fun caption(canvas: UiCanvas, text: String, x: Float, y: Float, size: Float, ink: Color, align: HorizontalAlign) {
        val offset = size / 10
        label(canvas, text, x + offset, y + offset, size, Color(7, 6, 18, 192), align, false)
        label(canvas, text, x, y, size, ink, align, false)
    }

    @JvmStatic fun action(canvas: UiCanvas, box: UiBounds, text: String, hovered: Boolean, tone: Tone, size: Float) {
        val background = color(when (tone) {
            Tone.PRIMARY -> if (hovered) ACCENT_PRIMARY_HOVER else ACCENT_PRIMARY
            Tone.SECONDARY -> if (hovered) CONTROL_INPUT_HOVER else CONTROL_INPUT_SECONDARY
            Tone.DANGER -> if (hovered) CONTROL_DANGER_HOVER else CONTROL_DANGER
            Tone.DISABLED -> ACCENT_DISABLED
        })
        if (hovered && tone == Tone.SECONDARY) panel(canvas, box, background, color(CONTROL_BORDER))
        else surface(canvas, box, background)
        val ink = when (tone) {
            Tone.DISABLED -> color(TEXT_DISABLED)
            Tone.SECONDARY -> color(TEXT_PRIMARY)
            else -> contrast(background)
        }
        val bold = tone == Tone.PRIMARY
        label(canvas, fit(text, box.width - 6, size, bold), box.centerX(), box.centerY(), size, ink, HorizontalAlign.CENTER, bold)
    }

    @JvmStatic fun contrast(fill: Color): Color =
        if (fill.red * 299 + fill.green * 587 + fill.blue * 114 >= 151000) color(BACKGROUND_BODY_OPAQUE) else color(TEXT_PRIMARY)

    @JvmStatic fun label(canvas: UiCanvas, text: String, x: Float, y: Float, size: Float, ink: Color, align: HorizontalAlign, bold: Boolean) {
        if (text.isNotEmpty()) canvas.drawText(text, x, y, TextStyle(face(bold), size, ink, align, VerticalAlign.MIDDLE))
    }

    private fun face(bold: Boolean) = if (bold) UiRenderer.BOLD else UiRenderer.FONT

    @JvmStatic fun fit(text: String, width: Float, size: Float, bold: Boolean) =
        shorten(text, width, size, face(bold), false)

    @JvmStatic fun tail(text: String, width: Float, size: Float) =
        shorten(text, width, size, UiRenderer.FONT, true)

    private fun shorten(text: String, width: Float, size: Float, font: String, tail: Boolean): String {
        if (width <= 0 || text.isEmpty()) return ""
        fun fits(s: String) = UiRenderer.measureText(s, font, size).width() <= width
        if (fits(text)) return text
        fun part(n: Int) = if (tail) text.substring(text.offsetByCodePoints(text.length, -n))
            else text.substring(0, text.offsetByCodePoints(0, n)) + "…"
        if (!tail && !fits("…")) return ""
        var low = 0
        var high = text.codePointCount(0, text.length)
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (fits(part(mid))) low = mid else high = mid - 1
        }
        return part(low)
    }

    enum class Icon(vararg val rows: String) {
        PLUS("..#..", "..#..", "#####", "..#..", "..#.."),
        MINUS("#####"),
        DOWN("#...#", ".#.#.", "..#.."),
        UP("..#..", ".#.#.", "#...#"),
        RIGHT("#..", ".#.", "..#", ".#.", "#.."),
        LEFT("..#", ".#.", "#..", ".#.", "..#"),
        CHECK(".....#", "....#.", "#..#..", ".##..."),
        CLOSE("#...#", ".#.#.", "..#..", ".#.#.", "#...#"),
        CROWN("#..#..#", "##.#.##", "#######", "#######"),
        EXTERNAL(".####", "...##", "..#.#", ".#..#", "#...."),
        INGREDIENTS(".###.", "#...#", "...#.", "..#..", ".....", "..#..")
    }

    @JvmStatic fun icon(canvas: UiCanvas, icon: Icon, cx: Float, cy: Float, size: Float, tint: Color) {
        val scale = canvas.metrics().pixelRatio()
        val p = maxOf(1f, kotlin.math.round(size * scale / 8)) / scale
        val x = kotlin.math.round((cx - icon.rows[0].length * p / 2) * scale) / scale
        val y = kotlin.math.round((cy - icon.rows.size * p / 2) * scale) / scale
        icon.rows.forEachIndexed { row, bits ->
            var start = bits.indexOf('#')
            while (start >= 0) {
                val end = bits.indexOf('.', start).let { if (it < 0) bits.length else it }
                canvas.fillRect(x + start * p, y + row * p, (end - start) * p, p, tint)
                start = bits.indexOf('#', end)
            }
        }
    }
}
