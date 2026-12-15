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
    private val lightY = luminance(light)
    private val darkY = luminance(dark)
    private val direction = if (ratio(lightY, 1.0) >= ratio(darkY, 0.0)) 1 else -1

    operator fun get(token: UiColor) = readable(colors.getValue(token))
    fun rank(rgb: Int) = readable(Color(rgb))

    fun selectedLabel(): Color {
        val accent = colors.getValue(ACCENT_SECONDARY)
        return if (fits(accent, 7.0)) accent else readable(colors.getValue(TEXT_PRIMARY), 7.0)
    }

    private fun fits(ink: Color, target: Double) =
        luminance(ink.over(light)) + .05 >= target * (lightY + .05) ||
            darkY + .05 >= target * (luminance(ink.over(dark)) + .05)

    private fun readable(ink: Color, target: Double = 4.5): Color {
        if (fits(ink, target)) return ink
        val minLight = (lightY + .05) * target - .05
        val maxDark = (darkY + .05) / target - .05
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
