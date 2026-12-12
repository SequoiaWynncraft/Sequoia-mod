package com.seqwawa.seq.ui

class UiFlow(private val line: UiBounds, private val gap: Float) {
    private var x = line.x
    private var y = line.y

    fun remaining() = maxOf(0f, line.right() - x)
    fun bottom() = y + line.height

    fun breakLine() {
        x = line.x
        y += line.height + gap
    }

    @JvmOverloads fun place(width: Float, followedBy: Float = 0f): UiBounds {
        val w = width.coerceIn(0f, line.width)
        val pair = w + gap + followedBy
        val required = if (followedBy > 0 && pair <= line.width) pair else w
        if (x > line.x && required > remaining()) breakLine()
        val slot = UiBounds(x, y, w, line.height)
        x = slot.right() + gap
        return slot
    }
}
