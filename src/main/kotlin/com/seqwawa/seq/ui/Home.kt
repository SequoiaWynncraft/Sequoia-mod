package com.seqwawa.seq.ui

import com.seqwawa.seq.managers.AssetManager
import com.seqwawa.seq.managers.ThemeManager.color
import com.seqwawa.seq.ui.theme.UiColor.*
import com.seqwawa.seq.utils.rendering.UiCanvas
import com.seqwawa.seq.utils.rendering.UiCanvas.ArcDirection.CLOCKWISE
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.*
import com.seqwawa.seq.utils.rendering.UiCanvas.VerticalAlign.MIDDLE
import com.seqwawa.seq.utils.rendering.UiRenderer
import java.awt.Color
import kotlin.math.PI

internal class Home {
    private val destinations = SequoiaSidebarNavigation.mainMenuDestinations()
    private val menu = UiMenu(destinations)
    private var layout = Layout(0f, 0f)

    inner class Layout(val width: Float, val height: Float) {
        val scale = minOf(width / 532f, height / 300f, 1.5f).coerceAtLeast(0f)
        val x = width / 2f - 266f * scale
        val y = height / 2f - 150f * scale
        private val step = minOf(31f, 186f / destinations.size)
        val rows = destinations.indices.map { index ->
            UiBounds(x + 287f * scale, y + (85f + step * index) * scale, 188f * scale, (step - 1f) * scale)
        }
    }

    fun fit(width: Float, height: Float): Layout {
        if (layout.width != width || layout.height != height) layout = Layout(width, height)
        return layout
    }

    fun move(backwards: Boolean) = menu.move(backwards)
    fun focused() = menu.focused()
    fun hit(at: UiPointer) = menu.at(at, layout.rows::get)

    fun draw(canvas: UiCanvas, pointer: UiPointer) {
        val width = canvas.metrics().width()
        val height = canvas.metrics().height()
        val layout = fit(width, height)
        if (layout.scale <= 0f) return
        val active = menu.highlight(pointer, layout.rows::get)
        val s = layout.scale
        val ink = color(TEXT_PRIMARY)
        val jade = color(ACCENT_PRIMARY)
        val night = color(BACKGROUND_BODY_OPAQUE)

        canvas.fillRect(0f, 0f, width, height, night)
        canvas.fillHorizontalGradient(0f, 0f, width * .74f, height, jade.alpha(24), jade.alpha(0))
        canvas.save()
        canvas.translate(layout.x, layout.y)
        canvas.scale(s, s)
        for (r in 108..132 step 12) canvas.strokeCircle(149f, 158f, r.toFloat(), .5f, jade.alpha(21))
        canvas.window(jade, ink)
        canvas.restore()

        val first = layout.rows.first()
        canvas.drawText("Sequoia", first.centerX(), layout.y + 48f * s,
            UiCanvas.TextStyle(UiRenderer.BOLD, 43f * s, ink, CENTER, MIDDLE))
        val label = UiCanvas.TextStyle(UiRenderer.FONT, 14f * s, ink, LEFT, MIDDLE)
        val rule = jade.alpha(50)
        val top = first.y - 3f * s
        canvas.strokeLine(first.x, top, first.right(), top, .75f * s, jade.alpha(145))

        destinations.forEachIndexed { index, dest ->
            val row = layout.rows[index]
            val hover = active == dest
            val cy = row.centerY()
            if (hover) {
                row.fill(canvas, jade.alpha(33))
                canvas.fillRect(row.x, row.y, 2f * s, row.height, jade)
            }
            UiKit.icon(canvas, dest.icon, row.x + 17f * s, cy, 15f * s, jade)
            canvas.drawText(dest.label(), row.x + 35f * s, cy, label)
            val arrow = row.right() - (if (hover) 10f else 14f) * s
            UiKit.icon(canvas, UiKit.Icon.RIGHT, arrow, cy, 12f * s, if (hover) jade else ink.alpha(115))
            canvas.strokeLine(row.x, row.bottom(), row.right(), row.bottom(), .65f * s, rule)
        }
    }

    private fun UiCanvas.window(jade: Color, ink: Color) {
        arch(0f)
        fillPath(color(ACCENT_PRIMARY_DARK))
        AssetManager.get("seqmod_bg")?.takeIf { it.width() > 0 && it.height() > 0 }?.let { art ->
            val height = 201f * art.height() / art.width()
            fillCurrentPathWithImage(art, 59f, 268f - height, 201f, height, .94f)
        }
        strokePath(1f, ink.alpha(170))
        arch(5f)
        strokePath(.8f, jade.alpha(135))
        fillCircle(149f, 26f, 10f, color(BACKGROUND_BODY_OPAQUE))
        UiKit.icon(this, UiKit.Icon.SPARKLE, 149f, 26f, 17f, jade)
        UiKit.icon(this, UiKit.Icon.SPARKLE, 172f, 63f, 9f, ink)
        fillCircle(189f, 73f, 1.2f, ink)
        fillCircle(158f, 75f, .8f, ink)
    }

    private fun UiCanvas.arch(outset: Float) {
        val pi = PI.toFloat()
        val radius = 180f + outset
        val angle = kotlin.math.acos(90f / radius)
        beginPath()
        moveTo(59f - outset, 260f)
        arc(239f, 188f, radius, pi, pi + angle, CLOCKWISE)
        arc(59f, 188f, radius, -angle, 0f, CLOCKWISE)
        lineTo(239f + outset, 260f)
        lineTo(231f, 268f + outset)
        lineTo(67f, 268f + outset)
        closePath()
    }

    private fun Color.alpha(value: Int) = Color(red, green, blue, value)
}
