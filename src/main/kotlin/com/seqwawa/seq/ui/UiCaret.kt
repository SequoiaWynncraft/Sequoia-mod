package com.seqwawa.seq.ui

import com.seqwawa.seq.client.Clocks
import com.seqwawa.seq.managers.ThemeManager.color
import com.seqwawa.seq.ui.theme.UiColor.ACCENT_PRIMARY
import com.seqwawa.seq.utils.rendering.UiCanvas
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign
import com.seqwawa.seq.utils.rendering.UiRenderer
import java.awt.Color

class UiCaret {
    private var start = Clocks.monotonicMillis()

    fun reset() { start = Clocks.monotonicMillis() }

    fun draw(canvas: UiCanvas, box: UiBounds, value: String, size: Float, ink: Color, align: HorizontalAlign, editing: Boolean) {
        val width = box.width - 14
        if (width <= 0) return
        val visible = if (editing) UiKit.tail(value, width, size) else UiKit.fit(value, width, size, false)
        val center = align == HorizontalAlign.CENTER
        val x = if (center) box.centerX() else box.x + 6
        UiKit.label(canvas, visible, x, box.centerY(), size, ink, align, false)
        if (editing && (Clocks.monotonicMillis() - start) / 500 % 2 == 0L) {
            val length = UiRenderer.measureText(visible, UiRenderer.FONT, size).width()
            val caret = x + (if (center) length / 2 else length) + 1
            canvas.fillRect(caret, box.y + 4, 1f, box.height - 8, color(ACCENT_PRIMARY))
        }
    }
}
