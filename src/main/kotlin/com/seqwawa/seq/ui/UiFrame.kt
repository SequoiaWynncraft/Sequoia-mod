package com.seqwawa.seq.ui

import com.seqwawa.seq.managers.AssetManager
import com.seqwawa.seq.managers.ThemeManager.color
import com.seqwawa.seq.ui.theme.UiColor.*
import com.seqwawa.seq.utils.rendering.UiCanvas
import java.awt.Color

internal object UiFrame {
    const val MARGIN = 5f

    private fun window(canvas: UiCanvas) =
        UiBounds(0f, 0f, canvas.metrics().width(), canvas.metrics().height()).inset(MARGIN, MARGIN)

    @JvmStatic fun dimContent(canvas: UiCanvas, left: Float) {
        val box = window(canvas)
        canvas.save()
        canvas.scissor(left, box.y, box.right() - left, box.height)
        bands(canvas, box) { canvas.fillPath(color(BACKGROUND_MODAL_OVERLAY)) }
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
        canvas.fillRect(split - 1, box.y + 1, 1f, box.height - 2, color(ACCENT_SECONDARY))
        canvas.fillRect(split - 3, box.y - 1, 5f, 3f, color(ACCENT_PRIMARY))
        canvas.fillRect(split - 3, box.bottom() - 2, 5f, 3f, color(ACCENT_PRIMARY))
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

    private inline fun bands(canvas: UiCanvas, box: UiBounds, paint: () -> Unit) {
        val step = minOf(1f, minOf(box.width, box.height) / 40)
        canvas.save()
        for (i in 0 until arc.lastIndex step 2) {
            val y = arc[i] * step
            val h = (arc[i + 1] - arc[i]) * step
            val dx = arc[arc.lastIndex - i] * step
            canvas.beginPixelRect(box.x + dx, box.y + y, box.width - 2 * dx, h)
            paint()
            canvas.beginPixelRect(box.x + dx, box.bottom() - y - h, box.width - 2 * dx, h)
            paint()
        }
        val cap = arc.last() * step
        canvas.beginPixelRect(box.x, box.y + cap, box.width, box.height - 2 * cap)
        paint()
        canvas.restore()
    }

    private fun outline(canvas: UiCanvas, box: UiBounds) {
        val step = minOf(1f, minOf(box.width, box.height) / 40)
        canvas.beginPath()
        for (i in 0..3) {
            val x = if (i == 0 || i == 3) box.x else box.right()
            val y = if (i < 2) box.y else box.bottom()
            val dx = if (i == 0 || i == 3) step else -step
            val dy = if (i < 2) step else -step
            for (j in arc.indices) {
                val k = if (i % 2 == 0) j else arc.lastIndex - j
                val px = x + dx * arc[k]
                val py = y + dy * arc[arc.lastIndex - k]
                if (i == 0 && j == 0) canvas.moveTo(px, py) else canvas.lineTo(px, py)
            }
        }
        canvas.closePath()
    }

    internal inline fun frame(canvas: UiCanvas, box: UiBounds, edge: Color, paint: () -> Unit) {
        if (box.width <= 0 || box.height <= 0) return
        bands(canvas, box, paint)
        outline(canvas, box)
        canvas.strokePath(4f, color(BACKGROUND_BODY_OPAQUE))
        canvas.strokePath(2f, edge)
        if (minOf(box.width, box.height) < 40) return
        val gold = color(ACCENT_PRIMARY)
        val glint = color(ACCENT_PRIMARY_HOVER)
        val ruby = color(ACCENT_PRIMARY_DARK)
        for (i in 0..3) {
            val left = i % 2 == 0
            val top = i < 2
            canvas.save()
            canvas.translate(if (left) box.x else box.right(), if (top) box.y else box.bottom())
            canvas.scale(if (left) 1f else -1f, if (top) 1f else -1f)
            canvas.fillRect(14f, -1f, 6f, 2f, gold)
            canvas.fillRect(-1f, 14f, 2f, 6f, gold)
            canvas.fillRect(9f, 1f, 6f, 2f, gold)
            canvas.fillRect(1f, 9f, 2f, 6f, gold)
            canvas.fillRect(6f, 3f, 4f, 2f, glint)
            canvas.fillRect(3f, 6f, 2f, 4f, glint)
            canvas.fillRect(5f, 5f, 5f, 5f, gold)
            canvas.fillRect(6f, 6f, 3f, 3f, ruby)
            canvas.fillRect(6f, 6f, 1f, 1f, glint)
            canvas.restore()
        }
    }

    private val arc = intArrayOf(0, 2, 2, 4, 4, 6, 6, 9, 9, 14, 14)
}
