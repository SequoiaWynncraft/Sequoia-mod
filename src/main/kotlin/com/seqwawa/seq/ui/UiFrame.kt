package com.seqwawa.seq.ui

import com.seqwawa.seq.managers.AssetManager
import com.seqwawa.seq.managers.ThemeManager.color
import com.seqwawa.seq.ui.theme.UiColor.*
import com.seqwawa.seq.utils.rendering.UiCanvas
import java.awt.Color

internal object UiFrame {
    const val MARGIN = 5f
    private val corner = intArrayOf(6, 6, 4, 4, 2, 2, 0, 0, 0, 0)
    private val control = intArrayOf(4, 4, 2, 2, 0)
    private val compact = intArrayOf(2, 2, 0)
    private val tiny = intArrayOf(1, 0)
    private val square = intArrayOf(0)

    @JvmStatic fun cornerInset(canvas: UiCanvas) =
        canvas.metrics().snap(MARGIN) + (corner.first() + 1) * canvas.metrics().uiPixel()

    private fun UiCanvas.window(area: UiBounds = UiBounds(0f, 0f, metrics().width(), metrics().height())): UiBounds {
        val margin = metrics().snap(MARGIN)
        return area.inset(margin, margin)
    }

    @JvmStatic fun dimContent(canvas: UiCanvas, left: Float) {
        val box = canvas.window()
        canvas.save()
        canvas.scissor(left, box.y, box.right() - left, box.height)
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
        canvas.fillRect(split - pixel, box.y + pixel, pixel, box.height - 2 * pixel, color(ACCENT_SECONDARY))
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

    private fun steps(box: UiBounds, pixel: Float, large: Boolean): IntArray {
        val half = minOf(box.width, box.height) / (2 * pixel)
        val maxCut = (half - 1) / 2
        return when {
            large && half >= corner.size -> corner
            maxCut >= control.first() -> control
            maxCut >= compact.first() -> compact
            maxCut >= tiny.first() -> tiny
            else -> square
        }
    }

    fun bevelInset(box: UiBounds, pixel: Float) = (steps(box, pixel, false).first() + 1) * pixel

    fun panel(canvas: UiCanvas, box: UiBounds, fill: Color, edge: Color?) {
        if (box.width <= 0 || box.height <= 0) return
        val pixel = canvas.metrics().uiPixel()
        if (edge != null && minOf(box.width, box.height) <= 2 * pixel) return box.fill(canvas, edge)
        val steps = steps(box, pixel, false)
        val inside = if (edge == null) box else box.inset(pixel, pixel)
        canvas.save()
        bands(canvas, inside, steps, pixel) { canvas.fillPath(fill) }
        if (edge != null) rim(canvas, box, steps, pixel, edge, edge)
        canvas.restore()
    }

    fun focus(canvas: UiCanvas, box: UiBounds, ink: Color) {
        val pixel = canvas.metrics().uiPixel()
        val steps = steps(box, pixel, false)
        rim(canvas, box, steps, pixel, null, ink)
    }

    internal inline fun frame(canvas: UiCanvas, box: UiBounds, edge: Color?, paint: () -> Unit) {
        val pixel = canvas.metrics().uiPixel()
        if (minOf(box.width, box.height) <= 2 * pixel) return
        val steps = steps(box, pixel, true)
        canvas.save()
        bands(canvas, box.inset(pixel, pixel), steps, pixel, paint)
        if (edge != null) {
            val ink = color(BACKGROUND_BODY_OPAQUE)
            rim(canvas, box.inset(-pixel, -pixel), steps, pixel, ink, ink)
            rim(canvas, box, steps, pixel, edge, if (steps === corner) color(ACCENT_PRIMARY) else edge)
        }
        canvas.restore()
    }

    private inline fun bands(canvas: UiCanvas, inside: UiBounds, steps: IntArray, pixel: Float, paint: () -> Unit) {
        val radius = steps.first() * pixel
        var row = 0
        while (steps[row] > 0) {
            val start = row
            while (steps[row] == steps[start]) row++
            val x = steps[start] * pixel
            val height = (row - start) * pixel
            canvas.beginPixelRect(inside.x + x, inside.y + start * pixel, inside.width - 2 * x, height)
            paint()
            canvas.beginPixelRect(inside.x + x, inside.bottom() - row * pixel, inside.width - 2 * x, height)
            paint()
        }
        if (inside.width > 0 && inside.height > 2 * radius) {
            canvas.beginPixelRect(inside.x, inside.y + radius, inside.width, inside.height - 2 * radius)
            paint()
        }
    }

    private fun rim(canvas: UiCanvas, box: UiBounds, steps: IntArray, pixel: Float, rail: Color?, turn: Color) {
        val rows = if (rail == turn) 1..steps.first() else steps.indices
        val vertical = (rows.last + 1) * pixel
        if (rail != null) {
            val horizontal = vertical - rows.first * pixel
            val width = box.width - 2 * horizontal
            val height = box.height - 2 * vertical
            canvas.fillRect(box.x + horizontal, box.y, width, pixel, rail)
            canvas.fillRect(box.x + horizontal, box.bottom() - pixel, width, pixel, rail)
            canvas.fillRect(box.x, box.y + vertical, pixel, height, rail)
            canvas.fillRect(box.right() - pixel, box.y + vertical, pixel, height, rail)
        }
        var stop = if (rail == null) minOf(vertical + 3 * pixel, box.width / 2) else vertical
        for (row in rows) {
            val start = steps[row] * pixel
            val top = box.y + row * pixel
            val bottom = box.bottom() - (row + 1) * pixel
            canvas.fillRect(box.x + start, top, stop - start, pixel, turn)
            canvas.fillRect(box.right() - stop, top, stop - start, pixel, turn)
            canvas.fillRect(box.x + start, bottom, stop - start, pixel, turn)
            canvas.fillRect(box.right() - stop, bottom, stop - start, pixel, turn)
            stop = start + pixel
        }
    }
}
