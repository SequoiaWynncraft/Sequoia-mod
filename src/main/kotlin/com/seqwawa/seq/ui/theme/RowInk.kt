package com.seqwawa.seq.ui.theme

import com.seqwawa.seq.ui.theme.UiColor.*
import java.awt.Color
import kotlin.math.pow

private val linear = DoubleArray(256) {
    val c = it / 255.0
    if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
}

internal fun luminance(c: Color) = luminance(c.red, c.green, c.blue)
private fun luminance(r: Int, g: Int, b: Int) = 0.2126 * linear[r] + 0.7152 * linear[g] + 0.0722 * linear[b]
internal fun ratio(a: Double, b: Double) = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)

private fun Color.over(base: Color): Color {
    if (alpha == 255) return this
    fun blend(fg: Int, bg: Int) = (fg * alpha + bg * (255 - alpha) + 127) / 255
    return Color(blend(red, base.red), blend(green, base.green), blend(blue, base.blue))
}

class RowInk(private val colors: Map<UiColor, Color>, layer: UiColor, highlighted: Boolean) {
    private fun backdrop(scene: Color, layer: UiColor, highlighted: Boolean): Color {
        val body = colors.getValue(BACKGROUND_BODY).over(colors.getValue(BACKGROUND_OVERLAY).over(scene))
        val base = if (layer == BACKGROUND_SIDEBAR) colors.getValue(layer).over(body) else body
        return if (highlighted) colors.getValue(BACKGROUND_HIGHLIGHT).over(base) else base
    }

    private val light = backdrop(Color.WHITE, layer, highlighted)
    private val dark = backdrop(Color.BLACK, layer, highlighted)
    private val minLight = (luminance(light) + .05) * 4.5 - .05
    private val maxDark = (luminance(dark) + .05) / 4.5 - .05
    private val direction = if (ratio(luminance(light), 1.0) >= ratio(luminance(dark), 0.0)) 1 else -1

    operator fun get(token: UiColor) = readable(colors.getValue(token))
    fun rank(rgb: Int) = readable(Color(rgb))

    private fun readable(ink: Color): Color {
        if (luminance(ink.over(light)) >= minLight || luminance(ink.over(dark)) <= maxDark) return ink
        fun channel(value: Int, shift: Int) = (value + direction * shift).coerceIn(0, 255)
        var lo = 0
        var hi = 255
        while (lo < hi) {
            val mid = (lo + hi) / 2
            val l = luminance(channel(ink.red, mid), channel(ink.green, mid), channel(ink.blue, mid))
            if (l >= minLight || l <= maxDark) hi = mid else lo = mid + 1
        }
        return Color(channel(ink.red, lo), channel(ink.green, lo), channel(ink.blue, lo))
    }
}
