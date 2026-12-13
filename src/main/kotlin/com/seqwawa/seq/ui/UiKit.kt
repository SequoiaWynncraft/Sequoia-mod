package com.seqwawa.seq.ui

import com.seqwawa.seq.managers.ThemeManager.color
import com.seqwawa.seq.ui.theme.UiColor.*
import com.seqwawa.seq.utils.rendering.UiCanvas
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign
import com.seqwawa.seq.utils.rendering.UiCanvas.TextStyle
import com.seqwawa.seq.utils.rendering.UiCanvas.VerticalAlign
import com.seqwawa.seq.utils.rendering.UiRenderer
import java.awt.Color
import kotlin.math.pow

object UiKit {
    enum class Tone { PRIMARY, SECONDARY, DANGER, DISABLED }

    @JvmStatic fun surface(canvas: UiCanvas, box: UiBounds, fill: Color) {
        canvas.fillSteppedRect(box.x, box.y, box.width, box.height, 1f, fill, null)
    }

    @JvmStatic @JvmOverloads fun panel(canvas: UiCanvas, box: UiBounds, fill: Color, edge: Color, pixel: Float = 1f) {
        canvas.fillSteppedRect(box.x, box.y, box.width, box.height, pixel, fill, edge)
    }

    @JvmStatic fun frame(canvas: UiCanvas, box: UiBounds, fill: Color, edge: Color) {
        panel(canvas, box, fill, edge, 2f)
        trim(canvas, box)
    }

    @JvmStatic fun trim(canvas: UiCanvas, box: UiBounds) {
        if (box.width < 48 || box.height < 48) return
        val shadow = color(BACKGROUND_BODY_OPAQUE)
        val bronze = color(ACCENT_SECONDARY)
        val gold = color(ACCENT_PRIMARY)
        val glint = color(ACCENT_PRIMARY_HOVER)
        val inset = color(ACCENT_PRIMARY_DARK)
        for (i in 0..3) {
            val left = i % 2 == 0
            val top = i < 2
            canvas.save()
            canvas.translate(if (left) box.x else box.right(), if (top) box.y else box.bottom())
            canvas.scale(if (left) 1f else -1f, if (top) 1f else -1f)
            if (left) canvas.fillRect(7f, 2f, box.width - 14, 1f, shadow)
            if (top) canvas.fillRect(2f, 7f, 1f, box.height - 14, shadow)
            canvas.fillRect(3f, 3f, 7f, 7f, shadow)
            canvas.fillRect(6f, 0f, 13f, 2f, gold)
            canvas.fillRect(0f, 6f, 2f, 13f, gold)
            canvas.fillRect(4f, 2f, 10f, 2f, bronze)
            canvas.fillRect(2f, 4f, 2f, 10f, bronze)
            canvas.fillRect(4f, 2f, 3f, 7f, gold)
            canvas.fillRect(2f, 4f, 7f, 3f, gold)
            canvas.fillRect(4f, 4f, 3f, 3f, inset)
            canvas.fillRect(4f, 4f, 1f, 1f, glint)
            canvas.fillRect(20f, 0f, 2f, 3f, glint)
            canvas.fillRect(0f, 20f, 3f, 2f, glint)
            canvas.restore()
        }
    }

    @JvmStatic fun rule(canvas: UiCanvas, x: Float, y: Float, width: Float) {
        canvas.fillRect(x, y, width, 1f, color(ACCENT_DIVIDER))
        if (width < 32) return
        val edge = color(ACCENT_SECONDARY)
        canvas.fillRect(x, y, 13f, 1f, edge)
        canvas.fillRect(x + width - 13, y, 13f, 1f, edge)
        val tip = color(ACCENT_PRIMARY)
        canvas.fillRect(x + 2, y - 1, 3f, 3f, tip)
        canvas.fillRect(x + width - 5, y - 1, 3f, 3f, tip)
    }

    @JvmStatic fun raidPanel(canvas: UiCanvas, box: UiBounds, asset: String?, hovered: Boolean, joined: Boolean) {
        val fill = color(if (hovered) BACKGROUND_CONTENT_FOCUSED else BACKGROUND_CONTENT)
        val edge = when (asset) {
            "notg" -> FRAME_GROOTSLANGS
            "tna" -> FRAME_ANOMALY
            "tcc" -> FRAME_COLOSSUS
            "nol" -> FRAME_NEXUS
            "twp" -> FRAME_PALACE
            "annihilation" -> FRAME_ANNIHILATION
            else -> ACCENT_SECONDARY
        }
        if (joined) frame(canvas, box, fill, color(CONTROL_WARNING))
        else panel(canvas, box, fill, color(if (hovered) CONTROL_BORDER else edge), 2f)
    }

    @JvmStatic fun field(canvas: UiCanvas, box: UiBounds, focused: Boolean, hovered: Boolean) {
        panel(canvas, box, color(if (hovered) CONTROL_INPUT_HOVER else CONTROL_INPUT),
            color(if (focused) ACCENT_PRIMARY else if (hovered) ACCENT_PRIMARY_HOVER else CONTROL_BORDER))
    }

    @JvmStatic fun title(canvas: UiCanvas, text: String, x: Float, y: Float, size: Float, align: HorizontalAlign) {
        val offset = size / 10
        label(canvas, text, x + offset, y + offset, size, color(BACKGROUND_BODY_OPAQUE), align, true)
        label(canvas, text, x, y, size, color(ACCENT_PRIMARY), align, true)
    }

    @JvmStatic fun action(canvas: UiCanvas, box: UiBounds, text: String, hovered: Boolean, tone: Tone, size: Float) {
        val background = color(when (tone) {
            Tone.PRIMARY -> if (hovered) ACCENT_PRIMARY_HOVER else ACCENT_PRIMARY
            Tone.SECONDARY -> if (hovered) CONTROL_INPUT_HOVER else CONTROL_INPUT_SECONDARY
            Tone.DANGER -> if (hovered) CONTROL_DANGER_HOVER else CONTROL_DANGER
            Tone.DISABLED -> ACCENT_DISABLED
        })
        val edge = when {
            tone == Tone.DISABLED -> ACCENT_DIVIDER
            hovered -> TEXT_PRIMARY
            tone == Tone.PRIMARY -> ACCENT_PRIMARY_HOVER
            tone == Tone.DANGER -> STATUS_DANGER_BORDER
            else -> CONTROL_BORDER
        }
        panel(canvas, box, background, color(edge))
        if (box.height >= 16 && box.width > 10 && tone != Tone.DISABLED) {
            canvas.fillRect(box.x + 4, box.y + 1, box.width - 8, 1f, light)
            canvas.fillRect(box.x + 4, box.bottom() - 3, box.width - 8, 2f, shade)
        }
        val ink = if (tone == Tone.DISABLED) color(TEXT_DISABLED) else contrast(background)
        val bold = tone == Tone.PRIMARY
        label(canvas, fit(text, box.width - 6, size, bold), box.centerX(), box.centerY(), size, ink, HorizontalAlign.CENTER, bold)
    }

    private val light = Color(255, 246, 221, 52)
    private val shade = Color(8, 4, 18, 83)
    private val linear = DoubleArray(256) {
        val c = it / 255.0
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(c: Color) = 0.2126 * linear[c.red] + 0.7152 * linear[c.green] + 0.0722 * linear[c.blue]
    private fun ratio(a: Double, b: Double) = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)

    @JvmStatic fun contrast(fill: Color): Color {
        val bg = luminance(fill)
        val dark = color(BACKGROUND_BODY_OPAQUE)
        val pale = color(TEXT_PRIMARY)
        val a = ratio(bg, luminance(dark))
        val b = ratio(bg, luminance(pale))
        if (maxOf(a, b) >= 4.5) return if (a > b) dark else pale
        return if (ratio(bg, 0.0) > ratio(bg, 1.0)) Color.BLACK else Color.WHITE
    }

    @JvmStatic fun legible(ink: Color, fill: Color) =
        if (ratio(luminance(ink), luminance(fill)) >= 4.5) ink else contrast(fill)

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
        CURSOR("#...", "##..", "###.", "####", "###.", "##..", "#..."),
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
