package com.seqwawa.seq.ui

import com.seqwawa.seq.managers.ThemeManager.color
import com.seqwawa.seq.ui.theme.UiColor.*
import com.seqwawa.seq.utils.rendering.UiCanvas
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign
import com.seqwawa.seq.utils.rendering.UiCanvas.TextStyle
import com.seqwawa.seq.utils.rendering.UiCanvas.VerticalAlign
import com.seqwawa.seq.utils.rendering.UiRenderer
import java.awt.Color

object UiKit {
    enum class Tone { PRIMARY, SECONDARY, DANGER, DISABLED }

    @JvmStatic fun surface(canvas: UiCanvas, box: UiBounds, fill: Color) {
        if (box.width <= 0 || box.height <= 0) return
        canvas.fillRoundedRect(box.x, box.y, box.width, box.height, minOf(6f, box.height / 3, box.width / 3), fill)
    }

    @JvmStatic fun field(canvas: UiCanvas, box: UiBounds, focused: Boolean, hovered: Boolean) {
        surface(canvas, box, color(if (focused) ACCENT_PRIMARY else ACCENT_DIVIDER))
        surface(canvas, box.inset(1f, 1f), color(if (hovered) CONTROL_INPUT_HOVER else CONTROL_INPUT))
    }

    @JvmStatic fun action(canvas: UiCanvas, box: UiBounds, text: String, hovered: Boolean, tone: Tone, size: Float) {
        val background = color(when (tone) {
            Tone.PRIMARY -> if (hovered) ACCENT_PRIMARY_HOVER else ACCENT_PRIMARY
            Tone.SECONDARY -> if (hovered) CONTROL_INPUT_HOVER else CONTROL_INPUT
            Tone.DANGER -> if (hovered) CONTROL_DANGER_HOVER else CONTROL_DANGER
            Tone.DISABLED -> ACCENT_DISABLED
        })
        surface(canvas, box, background)
        val ink = when (tone) {
            Tone.DISABLED -> color(TEXT_DISABLED)
            Tone.SECONDARY -> color(TEXT_PRIMARY)
            else -> contrast(background)
        }
        label(canvas, fit(text, box.width - 6, size, true), box.centerX(), box.centerY(), size, ink, HorizontalAlign.CENTER, true)
    }

    @JvmStatic fun contrast(fill: Color): Color =
        if (fill.red * 299 + fill.green * 587 + fill.blue * 114 >= 151000) color(BACKGROUND_BODY_OPAQUE) else color(TEXT_PRIMARY)

    @JvmStatic fun label(canvas: UiCanvas, text: String, x: Float, y: Float, size: Float, ink: Color, align: HorizontalAlign, bold: Boolean) {
        if (text.isNotEmpty()) canvas.drawText(text, x, y, TextStyle(face(bold), size, ink, align, VerticalAlign.MIDDLE))
    }

    private fun face(bold: Boolean) = if (bold) UiRenderer.BOLD else UiRenderer.FONT

    @JvmStatic fun fit(text: String, width: Float, size: Float, bold: Boolean) =
        shorten(text, width, size, face(bold), false)

    @JvmStatic fun tail(text: String, width: Float, size: Float) =
        shorten(text, width, size, UiRenderer.FONT, true)

    private fun shorten(text: String, width: Float, size: Float, font: String, tail: Boolean): String {
        if (width <= 0 || text.isEmpty()) return ""
        fun fits(s: String) = UiRenderer.measureText(s, font, size).width() <= width
        if (fits(text)) return text
        fun part(n: Int) = if (tail) text.substring(text.offsetByCodePoints(text.length, -n))
            else text.substring(0, text.offsetByCodePoints(0, n)) + "…"
        if (!tail && !fits("…")) return ""
        var low = 0
        var high = text.codePointCount(0, text.length)
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (fits(part(mid))) low = mid else high = mid - 1
        }
        return part(low)
    }

    enum class Icon(val glyph: String) {
        PARTY_FINDER("\ue472"),
        SETTINGS("\ue299"),
        ACHIEVEMENTS("\ue376"),
        CONNECTION("\ue145"),
        INGREDIENTS("\ue0da"),
        MAP("\ue113"),
        MEMBERS("\ue467"),
        QUESTS("\ue463"),
        WAR("\ue0d6"),
        GITHUB("\ue0e9"),
        SEARCH("\ue154"),
        PLUS("\ue140"),
        MINUS("\ue11f"),
        DOWN("\ue071"),
        UP("\ue074"),
        RIGHT("\ue073"),
        LEFT("\ue072"),
        CHECK("\ue070"),
        PALETTE("\ue1dc"),
        ADD_USER("\ue1a1"),
        CLOSE("\ue1b1"),
        CROWN("\ue1d5"),
        WORLD("\ue0eb"),
        EXTERNAL("\ue051"),
        LEAF("\ue2dd"),
        TEAM("\ue1a3"),
        SPARKLE("\ue482"),
    }

    @JvmStatic fun icon(canvas: UiCanvas, icon: Icon, cx: Float, cy: Float, size: Float, tint: Color) {
        canvas.drawText(icon.glyph, cx, cy, TextStyle(UiRenderer.ICONS, size, tint, HorizontalAlign.CENTER, VerticalAlign.MIDDLE))
    }
}
