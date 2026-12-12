package com.seqwawa.seq.ui

import com.seqwawa.seq.utils.rendering.UiCanvas
import java.awt.Color

@JvmRecord
data class UiBounds(val x: Float, val y: Float, val width: Float, val height: Float) {
    fun right() = x + width
    fun bottom() = y + height
    fun centerX() = x + width / 2
    fun centerY() = y + height / 2

    fun contains(px: Float, py: Float) =
        width > 0 && height > 0 && px >= x && px <= right() && py >= y && py <= bottom()
    operator fun contains(pointer: UiPointer) = contains(pointer.x, pointer.y)

    fun inset(dx: Float, dy: Float) = UiBounds(x + dx, y + dy, width - dx * 2, height - dy * 2)
    fun fill(canvas: UiCanvas, color: Color) = canvas.fillRect(x, y, width, height, color)
    fun stroke(canvas: UiCanvas, thickness: Float, color: Color) = canvas.strokeRect(x, y, width, height, thickness, color)
}
