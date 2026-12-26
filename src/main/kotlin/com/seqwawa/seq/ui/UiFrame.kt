package com.seqwawa.seq.ui

import com.seqwawa.seq.managers.AssetManager
import com.seqwawa.seq.managers.ThemeManager.color
import com.seqwawa.seq.ui.theme.UiColor.*
import com.seqwawa.seq.utils.rendering.UiCanvas
import java.awt.Color

internal object UiFrame {
    const val MARGIN = 5f
    private const val WINDOW = 5
    private const val CONTROL = 3
    private val rounds = arrayOf(
        intArrayOf(), intArrayOf(1), intArrayOf(2, 1), intArrayOf(3, 1, 1),
        intArrayOf(4, 2, 1, 1), intArrayOf(5, 3, 2, 1, 1), intArrayOf(6, 4, 3, 2, 1, 1))

    fun corner(round: Int) = rounds[round].copyOf()

    @JvmStatic fun cornerInset(canvas: UiCanvas) =
        canvas.metrics().snap(MARGIN) + (WINDOW + 2) * canvas.metrics().uiPixel()

    private fun UiCanvas.window(area: UiBounds = UiBounds(0f, 0f, metrics().width(), metrics().height())): UiBounds {
        val margin = metrics().snap(MARGIN)
        return area.inset(margin, margin)
    }

    @JvmStatic fun dimContent(canvas: UiCanvas, left: Float) {
        val box = canvas.window()
        canvas.save()
        canvas.scissor(left, box.y, box.right() - left, box.height)
        canvas.fade(UiMotion.appear("dim", 170))
        frame(canvas, box, null) { canvas.fillPath(color(BACKGROUND_MODAL_OVERLAY)) }
        canvas.restore()
    }

    @JvmStatic fun hud(canvas: UiCanvas, header: Float) {
        val box = canvas.window()
        frame(canvas, box, color(ACCENT_SECONDARY)) {
            canvas.fillPath(color(BACKGROUND_BODY))
            titleBand(canvas, box, header)
        }
    }

    private fun titleBand(canvas: UiCanvas, box: UiBounds, header: Float) {
        val title = color(BACKGROUND_HEADER)
        canvas.fillCurrentPathWithVerticalGradient(box.y, header + MARGIN, title, Color(title.rgb and 0xffffff, true))
    }

    @JvmStatic fun menu(canvas: UiCanvas, header: Float, artHeight: Float, preview: Boolean) {
        val box = canvas.window()
        val split = canvas.metrics().snap(MenuSidebar.WIDTH)
        val pixel = canvas.metrics().uiPixel()
        val body = color(BACKGROUND_BODY)
        frame(canvas, box, color(ACCENT_SECONDARY)) {
            if (!preview) canvas.fillPath(color(BACKGROUND_OVERLAY))
            canvas.fillPath(if (preview) Color(body.red, body.green, body.blue, body.alpha * 2 / 5) else body)
            titleBand(canvas, box, header)
            canvas.save()
            canvas.scissor(box.x, box.y, split - box.x, box.height)
            val base = color(BACKGROUND_SIDEBAR)
            val art = UiBounds(box.x, box.y, split - box.x, artHeight)
            canvas.fillCurrentPathWithVerticalGradient(art.bottom(), art.height, Color(base.rgb), base)
            canopy(canvas, art, base)
            canvas.restore()
        }
        canvas.fillRect(split - pixel, box.y + 2 * pixel, pixel, box.height - 4 * pixel, color(ACCENT_DIVIDER))
    }

    @JvmStatic fun map(canvas: UiCanvas, panel: UiBounds, header: Float) {
        val box = canvas.window(panel)
        frame(canvas, box, color(MAP_BORDER)) {
            canvas.fillPath(color(MAP_SIDEBAR))
            canvas.save()
            canvas.scissor(box.x, box.y, box.width, header - box.y)
            val base = color(MAP_HEADER)
            canvas.fillPath(base)
            canopy(canvas, UiBounds(box.x, box.y, box.width, header - box.y), base)
            canvas.restore()
        }
    }

    private fun canopy(canvas: UiCanvas, area: UiBounds, base: Color) {
        val image = AssetManager.get("autumn") ?: return
        val tint = color(BACKGROUND_CANOPY)
        if (tint.alpha == 255) return
        val h = maxOf(area.width * image.height() / image.width(), area.height * 1.85f)
        val w = h * image.width() / image.height()
        canvas.scissor(area.x, area.y, area.width, area.height)
        canvas.fillCurrentPathWithImage(image, area.centerX() - w / 2, area.y, w, h, 1f)
        canvas.fillCurrentPathWithVerticalGradient(area.y, area.height, tint, Color(base.rgb))
    }

    private fun round(box: UiBounds, pixel: Float, most: Int) =
        ((minOf(box.width, box.height) / (2 * pixel) - 1) / 2).toInt().coerceIn(0, most)

    fun panel(canvas: UiCanvas, box: UiBounds, fill: Color, edge: Color?) {
        if (box.width <= 0 || box.height <= 0) return
        val pixel = canvas.metrics().uiPixel()
        val round = round(box, pixel, CONTROL)
        if (edge == null) return shape(canvas, box, round, pixel, fill)
        if (minOf(box.width, box.height) <= 2 * pixel) return box.fill(canvas, edge)
        shape(canvas, box.inset(pixel, pixel), maxOf(0, round - 1), pixel, fill)
        rim(canvas, box, round, pixel, edge)
    }

    fun raised(canvas: UiCanvas, box: UiBounds, light: Color, lip: Color, rows: Int) {
        val pixel = canvas.metrics().uiPixel()
        if (minOf(box.width, box.height) < 12 * pixel) return
        val steps = rounds[maxOf(0, round(box, pixel, CONTROL) - 1)]
        val inside = box.inset(pixel, pixel)
        line(canvas, inside, steps, 0, inside.y, pixel, light)
        for (row in 0 until rows) line(canvas, inside, steps, row, inside.bottom() - (row + 1) * pixel, pixel, lip)
    }

    fun sunken(canvas: UiCanvas, box: UiBounds, shade: Color) {
        val pixel = canvas.metrics().uiPixel()
        if (minOf(box.width, box.height) < 12 * pixel) return
        val steps = rounds[maxOf(0, round(box, pixel, CONTROL) - 1)]
        val inside = box.inset(pixel, pixel)
        for (row in 0..1) line(canvas, inside, steps, row, inside.y + row * pixel, pixel, shade)
    }

    private fun line(canvas: UiCanvas, box: UiBounds, steps: IntArray, row: Int, y: Float, pixel: Float, ink: Color) {
        val inset = steps.getOrElse(row) { 0 } * pixel
        canvas.fillRect(box.x + inset, y, box.width - 2 * inset, pixel, ink)
    }

    fun outline(canvas: UiCanvas, box: UiBounds, ink: Color) {
        val pixel = canvas.metrics().uiPixel()
        rim(canvas, box, round(box, pixel, CONTROL), pixel, ink)
    }

    internal inline fun frame(canvas: UiCanvas, box: UiBounds, edge: Color?, paint: () -> Unit) {
        val pixel = canvas.metrics().uiPixel()
        if (minOf(box.width, box.height) <= 4 * pixel) return
        val round = round(box, pixel, WINDOW)
        canvas.save()
        trace(canvas, box.inset(pixel, pixel), maxOf(0, round - 1), pixel)
        paint()
        if (edge != null) {
            rim(canvas, box.inset(-pixel, -pixel), minOf(round + 1, rounds.lastIndex), pixel, color(BACKGROUND_BODY_OPAQUE))
            rim(canvas, box, round, pixel, edge)
            rim(canvas, box.inset(pixel, pixel), maxOf(0, round - 1), pixel,
                Color(edge.red, edge.green, edge.blue, edge.alpha * 3 / 10))
        }
        canvas.restore()
    }

    private fun shape(canvas: UiCanvas, box: UiBounds, round: Int, pixel: Float, fill: Color) {
        canvas.save()
        trace(canvas, box, round, pixel)
        canvas.fillPath(fill)
        canvas.restore()
    }

    private fun trace(canvas: UiCanvas, box: UiBounds, round: Int, pixel: Float) {
        canvas.beginPath()
        val steps = rounds[round]
        var row = 0
        while (row < steps.size) {
            val start = row
            while (row < steps.size && steps[row] == steps[start]) row++
            val x = steps[start] * pixel
            val height = (row - start) * pixel
            canvas.rect(box.x + x, box.y + start * pixel, box.width - 2 * x, height)
            canvas.rect(box.x + x, box.bottom() - row * pixel, box.width - 2 * x, height)
        }
        val radius = steps.size * pixel
        if (box.width > 0 && box.height > 2 * radius) {
            canvas.rect(box.x, box.y + radius, box.width, box.height - 2 * radius)
        }
    }

    private fun rim(canvas: UiCanvas, box: UiBounds, round: Int, pixel: Float, ink: Color) {
        val steps = rounds[round]
        val radius = maxOf(1, steps.size) * pixel
        val inset = steps.getOrElse(0) { 0 } * pixel
        canvas.fillRect(box.x + inset, box.y, box.width - 2 * inset, pixel, ink)
        canvas.fillRect(box.x + inset, box.bottom() - pixel, box.width - 2 * inset, pixel, ink)
        canvas.fillRect(box.x, box.y + radius, pixel, box.height - 2 * radius, ink)
        canvas.fillRect(box.right() - pixel, box.y + radius, pixel, box.height - 2 * radius, ink)
        for (row in 1 until steps.size) {
            val start = steps[row] * pixel
            val span = maxOf(1, steps[row - 1] - steps[row]) * pixel
            val top = box.y + row * pixel
            val bottom = box.bottom() - (row + 1) * pixel
            canvas.fillRect(box.x + start, top, span, pixel, ink)
            canvas.fillRect(box.right() - start - span, top, span, pixel, ink)
            canvas.fillRect(box.x + start, bottom, span, pixel, ink)
            canvas.fillRect(box.right() - start - span, bottom, span, pixel, ink)
        }
    }
}
