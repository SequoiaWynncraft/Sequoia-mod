package com.seqwawa.seq.ui

import com.seqwawa.seq.managers.ThemeManager.color
import com.seqwawa.seq.managers.ThemeManager.currentTheme
import com.seqwawa.seq.ui.theme.RowInk
import com.seqwawa.seq.ui.theme.luminance
import com.seqwawa.seq.ui.theme.ratio
import com.seqwawa.seq.ui.theme.UiColor
import com.seqwawa.seq.ui.theme.UiColor.*
import com.seqwawa.seq.ui.unlock.PixelArt
import com.seqwawa.seq.utils.rendering.UiCanvas
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign
import com.seqwawa.seq.utils.rendering.UiCanvas.TextStyle
import com.seqwawa.seq.utils.rendering.UiCanvas.VerticalAlign
import com.seqwawa.seq.utils.rendering.UiRenderer
import java.awt.Color
import kotlin.math.roundToInt

object UiKit {
    const val CONTROL_HEIGHT = 22f
    const val CONTROL_TEXT = 10f
    const val GAP = 6f
    const val GROUP_HEIGHT = 29f

    enum class Tone { PRIMARY, SECONDARY, SELECTED, DANGER, DISABLED }

    @JvmStatic fun corner(round: Int) = UiFrame.corner(round)

    @JvmStatic fun surface(canvas: UiCanvas, box: UiBounds, fill: Color) {
        UiFrame.panel(canvas, box, fill, null)
    }

    @JvmStatic fun row(canvas: UiCanvas, box: UiBounds, layer: UiColor, selected: Boolean, hovered: Boolean): RowInk {
        val ink = currentTheme().rowInk(layer, selected || hovered)
        val hover = UiMotion.toward(UiMotion.spot("row", box.x, box.y), if (hovered) 1f else 0f, 130)
        val shown = if (selected) 1f else hover
        if (shown > 0) {
            val pixel = canvas.metrics().uiPixel()
            val left = PixelArt.snap(box.x, pixel)
            val top = PixelArt.snap(box.y, pixel)
            val area = UiBounds(left, top, PixelArt.snap(box.right(), pixel) - left, PixelArt.snap(box.bottom(), pixel) - top)
            surface(canvas, area, PixelArt.withAlpha(color(BACKGROUND_HIGHLIGHT), shown))
            if (hover > 0) UiFrame.outline(canvas, area, PixelArt.withAlpha(ink[CONTROL_BORDER], .45f * hover))
        }
        return ink
    }

    @JvmStatic fun choice(canvas: UiCanvas, box: UiBounds) {
        surface(canvas, box, choice())
        val metrics = canvas.metrics()
        canvas.fillRect(metrics.snap(box.x + 4), metrics.snap(box.y + 5), metrics.snap(2f), metrics.snap(box.height - 10), color(ACCENT_SECONDARY))
    }

    @JvmStatic fun choiceInk() = contrast(choice())

    private fun choice() = PixelArt.mix(color(ACCENT_SECONDARY), color(BACKGROUND_BODY_OPAQUE), .72f)

    @JvmStatic fun hover(canvas: UiCanvas, box: UiBounds, hovered: Boolean) {
        val shown = UiMotion.toward(UiMotion.spot("hover", box.x, box.y), if (hovered) 1f else 0f, 130)
        if (shown > 0) surface(canvas, box, PixelArt.withAlpha(color(ACCENT_SECONDARY), .13f * shown))
    }

    @JvmStatic fun notice(canvas: UiCanvas, message: String, centerX: Float, bottom: Float, room: Float) {
        val width = minOf(room, UiRenderer.measureText(message, UiRenderer.FONT, 11f).width() + 18)
        val box = UiBounds(centerX - width / 2, bottom - 21, width, 21f)
        canvas.save()
        UiMotion.enter(canvas, listOf("notice", message), 5f, 160)
        UiFrame.panel(canvas, box, color(BACKGROUND_POPUP), quiet(color(ACCENT_SECONDARY)))
        label(canvas, fit(message, width - 16, 11f, false), box.centerX(), box.centerY(), 11f, color(TEXT_PRIMARY),
            HorizontalAlign.CENTER, false)
        canvas.restore()
    }

    @JvmStatic fun outline(canvas: UiCanvas, box: UiBounds, ink: Color) = UiFrame.outline(canvas, box, ink)

    @JvmStatic fun panel(canvas: UiCanvas, box: UiBounds, fill: Color, edge: Color) {
        UiFrame.panel(canvas, box, fill, quiet(edge))
    }

    private fun quiet(edge: Color) = PixelArt.mix(edge, color(BACKGROUND_BODY_OPAQUE), .5f)

    private fun deep(fill: Color): Color {
        val (hue, saturation, brightness) = Color.RGBtoHSB(fill.red, fill.green, fill.blue, null)
        return Color.getHSBColor(hue, minOf(1f, saturation * 2), brightness * .72f)
    }

    @JvmStatic fun frame(canvas: UiCanvas, box: UiBounds, fill: Color, edge: Color) {
        val pixel = canvas.metrics().uiPixel()
        UiFrame.frame(canvas, box.inset(pixel, pixel), edge) { canvas.fillPath(fill) }
    }

    @JvmStatic fun rule(canvas: UiCanvas, x: Float, y: Float, width: Float) {
        val metrics = canvas.metrics()
        val p = metrics.uiPixel()
        val left = metrics.snap(x)
        val right = metrics.snap(x + width)
        val top = metrics.snap(y)
        canvas.fillRect(left, top, right - left, p, color(ACCENT_DIVIDER))
    }

    @JvmStatic fun raidPanel(canvas: UiCanvas, box: UiBounds, asset: String?, hovered: Boolean, joined: Boolean) {
        val fill = color(if (hovered) BACKGROUND_CONTENT_FOCUSED else BACKGROUND_CONTENT)
        val edge = when (asset) {
            "notg" -> FRAME_GROOTSLANGS
            "tna" -> FRAME_ANOMALY
            "tcc" -> FRAME_COLOSSUS
            "nol" -> FRAME_NEXUS
            "twp" -> FRAME_PALACE
            "annihilation" -> FRAME_ANNIHILATION
            else -> ACCENT_SECONDARY
        }
        if (joined) frame(canvas, box, fill, color(CONTROL_WARNING))
        else panel(canvas, box, fill, color(if (hovered) CONTROL_BORDER else edge))
    }

    @JvmStatic @JvmOverloads fun field(canvas: UiCanvas, box: UiBounds, focused: Boolean, hovered: Boolean,
                                       enabled: Boolean = true, invalid: Boolean = false) {
        val fill = if (!enabled) ACCENT_DISABLED else if (hovered) CONTROL_INPUT_HOVER else CONTROL_INPUT
        val edge = when {
            invalid -> color(STATUS_DANGER_BORDER)
            !enabled -> color(ACCENT_DIVIDER)
            focused -> color(ACCENT_PRIMARY)
            hovered -> color(CONTROL_BORDER)
            else -> quiet(color(ACCENT_SECONDARY))
        }
        UiFrame.panel(canvas, box, UiMotion.tint(UiMotion.spot("field", box.x, box.y), color(fill), 130),
            UiMotion.tint(UiMotion.spot("field edge", box.x, box.y), edge, 130))
        if (enabled) UiFrame.sunken(canvas, box, shade)
    }

    @JvmStatic @JvmOverloads fun heading(canvas: UiCanvas, box: UiBounds, title: String, count: Int?,
                                         collapsed: Boolean, hovered: Boolean, filtered: Boolean = false,
                                         preview: Boolean = false) {
        val group = count != null
        val hover = UiMotion.toward(UiMotion.spot("heading", box.x, box.y), if (hovered) 1f else 0f, 130)
        if (hover > 0 || group && !collapsed) {
            val open = color(BACKGROUND_CONTENT)
            val fill = UiMotion.tint(UiMotion.spot("heading fill", box.x, box.y), when {
                hovered -> color(BACKGROUND_CONTENT_FOCUSED)
                group && !collapsed -> open
                else -> PixelArt.withAlpha(open, 0f)
            }, 130)
            surface(canvas, box, if (preview) PixelArt.withAlpha(fill, .4f) else fill)
            if (hover > 0) UiFrame.outline(canvas, box, PixelArt.withAlpha(color(CONTROL_BORDER), .45f * hover))
        }
        val size = if (group) 12f else 11f
        val showCount = group && box.width >= 230
        if (!filtered) {
            icon(canvas, if (collapsed) Icon.CURSOR else Icon.DOWN, box.x + 12, box.centerY(),
                size - 1, color(if (collapsed) TEXT_MUTED else ACCENT_PRIMARY))
        }
        val room = box.width - if (showCount) 68 else 42
        label(canvas, fit(title, room, size, true), box.x + if (filtered) 12 else 25, box.centerY(), size,
            color(if (group && collapsed) TEXT_PRIMARY else ACCENT_PRIMARY), HorizontalAlign.LEFT, true)
        if (showCount) label(canvas, count.toString(), box.right() - 14, box.centerY(), CONTROL_TEXT,
            color(TEXT_MUTED), HorizontalAlign.RIGHT, false)
    }

    @JvmStatic fun title(canvas: UiCanvas, text: String, x: Float, y: Float, size: Float, align: HorizontalAlign) {
        val offset = size / 10
        label(canvas, text, x + offset, y + offset, size, color(BACKGROUND_BODY_OPAQUE), align, true)
        label(canvas, text, x, y, size, color(ACCENT_PRIMARY), align, true)
    }

    @JvmStatic fun action(canvas: UiCanvas, box: UiBounds, text: String, hovered: Boolean, tone: Tone) {
        val background = when (tone) {
            Tone.PRIMARY -> color(if (hovered) ACCENT_PRIMARY_HOVER else ACCENT_PRIMARY)
            Tone.SECONDARY -> if (hovered) color(CONTROL_INPUT_HOVER)
                else PixelArt.mix(color(CONTROL_INPUT_SECONDARY), color(CONTROL_INPUT_HOVER), .45f)
            Tone.SELECTED -> color(if (hovered) ACCENT_PRIMARY_DARK_HOVER else ACCENT_PRIMARY_DARK)
            Tone.DANGER -> color(if (hovered) CONTROL_DANGER_HOVER else CONTROL_DANGER)
            Tone.DISABLED -> color(ACCENT_DISABLED)
        }
        val edge = when {
            tone == Tone.DISABLED -> quiet(color(ACCENT_DIVIDER))
            tone == Tone.SELECTED -> color(ACCENT_SECONDARY)
            tone == Tone.PRIMARY -> deep(background)
            hovered -> color(CONTROL_BORDER)
            tone == Tone.DANGER -> quiet(color(STATUS_DANGER_BORDER))
            else -> quiet(color(ACCENT_SECONDARY))
        }
        val ink = when (tone) {
            Tone.DISABLED -> color(TEXT_DISABLED)
            Tone.SELECTED -> legible(color(ACCENT_PRIMARY), background)
            else -> contrast(background)
        }
        button(canvas, box, text, background, edge, ink, tone, hovered)
    }

    @JvmStatic fun mapAction(canvas: UiCanvas, box: UiBounds, text: String, hovered: Boolean, active: Boolean, enabled: Boolean) {
        val background = color(when {
            !enabled -> MAP_CONTROL_INACTIVE
            active -> MAP_CONTROL_ACTIVE
            hovered -> MAP_CONTROL_HOVER
            else -> MAP_CONTROL
        })
        val edge = when {
            !enabled -> quiet(color(ACCENT_DIVIDER))
            hovered || active -> color(MAP_BORDER)
            else -> quiet(color(MAP_BORDER))
        }
        val ink = color(if (!enabled) MAP_SUBTEXT else if (active) MAP_TITLE else MAP_TEXT)
        val tone = if (!enabled) Tone.DISABLED else if (active) Tone.SELECTED else Tone.SECONDARY
        button(canvas, box, text, background, edge, legible(ink, background), tone, hovered)
    }

    private fun button(canvas: UiCanvas, box: UiBounds, text: String, background: Color, edge: Color, ink: Color, tone: Tone,
                       hovered: Boolean) {
        val raised = tone != Tone.DISABLED && tone != Tone.SELECTED
        val fill = UiMotion.tint(UiMotion.spot("button", box.x, box.y), background, 120)
        val sunk = (UiMotion.press(box.x, box.y, hovered && tone != Tone.DISABLED) * 2).roundToInt()
        val drop = sunk * canvas.metrics().uiPixel()
        val face = UiBounds(box.x, box.y + drop, box.width, box.height - drop)
        UiFrame.panel(canvas, face, fill, UiMotion.tint(UiMotion.spot("button edge", box.x, box.y), edge, 120))
        if (raised) UiFrame.raised(canvas, face, light, if (tone == Tone.PRIMARY) deep(fill) else shade, 2 - sunk)
        label(canvas, fit(text, box.width - 8, CONTROL_TEXT, false), box.centerX(), box.centerY() + drop / 2,
            CONTROL_TEXT, UiMotion.tint(UiMotion.spot("button ink", box.x, box.y), ink, 120), HorizontalAlign.CENTER, false)
    }

    private val light = Color(255, 246, 221, 38)
    private val shade = Color(8, 4, 18, 83)

    @JvmStatic fun contrast(fill: Color): Color {
        val bg = luminance(fill)
        val dark = color(BACKGROUND_BODY_OPAQUE)
        val pale = color(TEXT_PRIMARY)
        val a = ratio(bg, luminance(dark))
        val b = ratio(bg, luminance(pale))
        if (maxOf(a, b) >= 4.5) return if (a > b) dark else pale
        return if (ratio(bg, 0.0) > ratio(bg, 1.0)) Color.BLACK else Color.WHITE
    }

    @JvmStatic fun legible(ink: Color, fill: Color) =
        if (ratio(luminance(ink), luminance(fill)) >= 4.5) ink else contrast(fill)

    @JvmStatic fun shadowed(canvas: UiCanvas, text: String, x: Float, y: Float, style: TextStyle) {
        val drop = canvas.metrics().snap(style.size() / 9).coerceAtLeast(canvas.metrics().uiPixel())
        val shade = Color(0, 0, 0, style.color().alpha * 7 / 10)
        canvas.drawText(text, x + drop, y + drop, TextStyle(style.font(), style.size(), shade, style.horizontalAlign(), style.verticalAlign()))
        canvas.drawText(text, x, y, style)
    }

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

    enum class Icon(vararg val rows: String) {
        PLUS("...#...", "...#...", "...#...", "#######", "...#...", "...#...", "...#..."),
        MINUS("#######"),
        DOWN("#.....#", ".#...#.", "..#.#..", "...#..."),
        UP("...#...", "..#.#..", ".#...#.", "#.....#"),
        CURSOR("#...", "##..", "###.", "####", "###.", "##..", "#..."),
        RIGHT("#...", ".#..", "..#.", "...#", "..#.", ".#..", "#..."),
        LEFT("...#", "..#.", ".#..", "#...", ".#..", "..#.", "...#"),
        CHECK(".......#", "......#.", ".....#..", "#...#...", ".#.#....", "..#....."),
        UNDO("..#....", ".##....", "######.", ".##...#", "..#...#", "......#", "...###."),
        REDO("....#..", "....##.", ".######", "#...##.", "#...#..", "#......", ".###..."),
        CLOSE("#.....#", ".#...#.", "..#.#..", "...#...", "..#.#..", ".#...#.", "#.....#"),
        LOCK("..###..", ".#...#.", ".#...#.", "#######", "###.###", "###.###", "#######", ".#####."),
        CROWN(".....#.....", "#...###...#", "##.#####.##", "###########", ".#########.", ".#########."),
        EXTERNAL(".#####", "....##", "...#.#", "..#..#", ".#...#", "#....."),
        INGREDIENTS(".###.", "#...#", "...#.", "..#..", ".....", "..#..")
    }

    @JvmStatic fun icon(canvas: UiCanvas, icon: Icon, cx: Float, cy: Float, size: Float, tint: Color) {
        val metrics = canvas.metrics()
        val p = metrics.uiPixel() * (size / CONTROL_TEXT).roundToInt().coerceAtLeast(1)
        val x = metrics.snap(cx - icon.rows[0].length * p / 2)
        val y = metrics.snap(cy - icon.rows.size * p / 2)
        icon.rows.forEachIndexed { row, bits ->
            var start = bits.indexOf('#')
            while (start >= 0) {
                val end = bits.indexOf('.', start).let { if (it < 0) bits.length else it }
                canvas.fillRect(x + start * p, y + row * p, (end - start) * p, p, tint)
                start = bits.indexOf('#', end)
            }
        }
    }
}
