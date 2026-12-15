package com.seqwawa.seq.ui

import com.seqwawa.seq.managers.AssetManager
import com.seqwawa.seq.managers.ThemeManager.color
import com.seqwawa.seq.ui.theme.UiColor.*
import com.seqwawa.seq.utils.rendering.UiCanvas
import java.awt.Color

internal object UiFrame {
    const val MARGIN = 5f
    private const val PIXEL = 2f
    private val corner = intArrayOf(6, 4, 3, 2, 1, 1, 0, 0, 0)
    private val compact = intArrayOf(2, 1, 0)
    private val square = intArrayOf(0)

    private fun window(canvas: UiCanvas) =
        UiBounds(0f, 0f, canvas.metrics().width(), canvas.metrics().height()).inset(MARGIN, MARGIN)

    @JvmStatic fun dimContent(canvas: UiCanvas, left: Float) {
        val box = window(canvas)
        canvas.save()
        canvas.scissor(left, box.y, box.right() - left, box.height)
        frame(canvas, box, null) { canvas.fillPath(color(BACKGROUND_MODAL_OVERLAY)) }
        canvas.restore()
    }

    @JvmStatic fun hud(canvas: UiCanvas, header: Float) {
        val box = window(canvas)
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
        val box = window(canvas)
        val split = MenuSidebar.WIDTH
        val body = color(BACKGROUND_BODY)
        frame(canvas, box, color(ACCENT_SECONDARY)) {
            if (!preview) canvas.fillPath(color(BACKGROUND_OVERLAY))
            canvas.fillPath(if (preview) Color(body.red, body.green, body.blue, body.alpha * 2 / 5) else body)
            titleBand(canvas, box, header)
            canvas.save()
            canvas.scissor(box.x, box.y, split - box.x, box.height)
            val base = color(BACKGROUND_SIDEBAR)
            canvas.fillPath(base)
            canopy(canvas, UiBounds(box.x, box.y, split - box.x, artHeight), base)
            canvas.restore()
        }
        canvas.fillRect(split - PIXEL, box.y + PIXEL, PIXEL, box.height - 2 * PIXEL, color(ACCENT_SECONDARY))
    }

    @JvmStatic fun map(canvas: UiCanvas, panel: UiBounds, header: Float) {
        val box = panel.inset(MARGIN, MARGIN)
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

    internal inline fun frame(canvas: UiCanvas, box: UiBounds, edge: Color?, paint: () -> Unit) {
        val size = minOf(box.width, box.height)
        if (size <= 2 * PIXEL) return
        val steps = when {
            size >= corner.size * 2 * PIXEL -> corner
            size >= compact.size * 2 * PIXEL -> compact
            else -> square
        }
        canvas.save()
        val inside = box.inset(PIXEL, PIXEL)
        val radius = steps.first() * PIXEL
        for (row in 0 until steps.first()) {
            val x = steps[row] * PIXEL
            val y = row * PIXEL
            canvas.beginPixelRect(inside.x + x, inside.y + y, inside.width - 2 * x, PIXEL)
            paint()
            canvas.beginPixelRect(inside.x + x, inside.bottom() - y - PIXEL, inside.width - 2 * x, PIXEL)
            paint()
        }
        if (inside.width > 0 && inside.height > 2 * radius) {
            canvas.beginPixelRect(inside.x, inside.y + radius, inside.width, inside.height - 2 * radius)
            paint()
        }
        if (edge != null) {
            val ink = color(BACKGROUND_BODY_OPAQUE)
            rim(canvas, box.inset(-PIXEL, -PIXEL), steps, ink, ink)
            rim(canvas, box, steps, edge, if (steps === corner) color(ACCENT_PRIMARY) else edge)
        }
        canvas.restore()
    }

    private fun rim(canvas: UiCanvas, box: UiBounds, steps: IntArray, rail: Color, turn: Color) {
        val end = steps.size * PIXEL
        val width = box.width - 2 * end
        val height = box.height - 2 * end
        canvas.fillRect(box.x + end, box.y, width, PIXEL, rail)
        canvas.fillRect(box.x + end, box.bottom() - PIXEL, width, PIXEL, rail)
        canvas.fillRect(box.x, box.y + end, PIXEL, height, rail)
        canvas.fillRect(box.right() - PIXEL, box.y + end, PIXEL, height, rail)
        var stop = end
        for ((row, offset) in steps.withIndex()) {
            val start = offset * PIXEL
            val top = box.y + row * PIXEL
            val bottom = box.bottom() - (row + 1) * PIXEL
            canvas.fillRect(box.x + start, top, stop - start, PIXEL, turn)
            canvas.fillRect(box.right() - stop, top, stop - start, PIXEL, turn)
            canvas.fillRect(box.x + start, bottom, stop - start, PIXEL, turn)
            canvas.fillRect(box.right() - stop, bottom, stop - start, PIXEL, turn)
            stop = start + PIXEL
        }
    }
}
