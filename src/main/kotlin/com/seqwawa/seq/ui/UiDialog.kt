package com.seqwawa.seq.ui

import com.seqwawa.seq.utils.rendering.UiCanvas

class UiDialog(area: UiBounds, private val width: Float, private val height: Float) {
    private val scale = minOf(1f, area.width / (width + 12), area.height / (height + 12)).coerceAtLeast(.01f)
    private val x = area.centerX() - width * scale / 2
    private val y = area.centerY() - height * scale / 2

    fun local(at: UiPointer) = UiPointer((at.x - x) / scale, (at.y - y) / scale)

    fun draw(canvas: UiCanvas, contents: Runnable) {
        canvas.save()
        UiMotion.layer++
        try {
            val shown = UiMotion.appear("dialog", 170)
            val size = .94f + .06f * shown
            canvas.fade(minOf(1f, shown * 1.8f))
            canvas.translate(x + width * scale * (1 - size) / 2, y + height * scale * (1 - size) / 2)
            canvas.scale(scale * size, scale * size)
            contents.run()
        } finally {
            UiMotion.layer--
            canvas.restore()
        }
    }
}
