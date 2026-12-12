package com.seqwawa.seq.ui

import com.seqwawa.seq.utils.rendering.UiCanvas

class UiDialog(area: UiBounds, width: Float, height: Float) {
    private val scale = minOf(1f, area.width / (width + 12), area.height / (height + 12)).coerceAtLeast(.01f)
    private val x = area.centerX() - width * scale / 2
    private val y = area.centerY() - height * scale / 2

    fun local(at: UiPointer) = UiPointer((at.x - x) / scale, (at.y - y) / scale)

    fun draw(canvas: UiCanvas, contents: Runnable) {
        canvas.save()
        try {
            canvas.translate(x, y)
            canvas.scale(scale, scale)
            contents.run()
        } finally {
            canvas.restore()
        }
    }
}
