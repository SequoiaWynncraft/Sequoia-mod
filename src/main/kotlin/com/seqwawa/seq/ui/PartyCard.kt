package com.seqwawa.seq.ui

import com.seqwawa.seq.managers.AssetManager
import com.seqwawa.seq.managers.PartyListing
import com.seqwawa.seq.managers.ThemeManager.color
import com.seqwawa.seq.model.PartyJoinPolicy
import com.seqwawa.seq.model.PartyStatus
import com.seqwawa.seq.ui.UiKit.fit
import com.seqwawa.seq.ui.UiKit.icon
import com.seqwawa.seq.ui.UiKit.label
import com.seqwawa.seq.ui.theme.UiColor
import com.seqwawa.seq.ui.theme.UiColor.*
import com.seqwawa.seq.utils.rendering.UiCanvas
import com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.*
import com.seqwawa.seq.utils.rendering.UiRenderer

internal object PartyCard {
    const val HEIGHT = 58f
    const val ART = 40f
    private const val CLASS_SIZE = 14f
    private const val CLASS_STEP = CLASS_SIZE + 3
    private const val CLASS_GAP = 11f

    private enum class Badge(val caption: String, val bg: UiColor, val ink: UiColor) {
        OPEN("Open", STATUS_SUCCESS_BACKGROUND, STATUS_SUCCESS_BORDER),
        INVITE("Invite", STATUS_WARNING_BACKGROUND, STATUS_WARNING_BORDER),
        FULL("Full", STATUS_DANGER_BACKGROUND, STATUS_DANGER_BORDER),
        CLOSED("Closed", ACCENT_DISABLED, TEXT_MUTED)
    }

    private fun badge(party: PartyListing) = when (party.status) {
        PartyStatus.OPEN -> if (party.joinPolicy == PartyJoinPolicy.INVITE_ONLY) Badge.INVITE else Badge.OPEN
        PartyStatus.FULL -> Badge.FULL
        else -> Badge.CLOSED
    }

    @JvmStatic fun header(canvas: UiCanvas, box: UiBounds, party: PartyListing, title: String, joined: Boolean) {
        val cy = box.y + HEIGHT / 2
        val start = box.x + ART + 21
        val end = box.right() - 13
        val compact = box.width < 320
        val state = badge(party)
        val pill = UiBounds(end - 72, cy - 9, 54f, 18f)
        if (!compact) {
            UiKit.surface(canvas, pill, color(state.bg))
            canvas.fillCircle(pill.x + 9, cy, 2.3f, color(state.ink))
            label(canvas, state.caption, pill.x + 16, cy, 10f, color(state.ink), LEFT, true)
        } else {
            label(canvas, state.caption, end - 14, cy + 10, 10f, color(state.ink), RIGHT, true)
        }
        icon(canvas, if (party.expanded) UiKit.Icon.UP else UiKit.Icon.DOWN, end, cy, 14f, color(TEXT_MUTED))
        val slots = if (compact) end - 14 else pill.x - 12
        val count = "${party.occupiedSlots}/${party.maxSize}"
        val size = if (compact) 12f else 14f
        val titleRoom = slots - start - UiRenderer.measureText(count, UiRenderer.BOLD, 12f).width() - 10
        val heading = if (compact && party.getRaidTags().size == 1 && UiRenderer.measureText(title, UiRenderer.BOLD, size).width() > titleRoom)
            PartyListing.displayNameToBackendName(party.getRaidTags().first()) else title
        label(canvas, fit(heading, titleRoom, size, true), start, cy - 9, size, color(TEXT_PRIMARY), LEFT, true)
        label(canvas, count, slots, if (compact) cy - 9 else cy, 12f, color(TEXT_SECONDARY), RIGHT, true)

        val sub = cy + 10
        val region = party.location
        val ink = color(if (joined) ACCENT_PRIMARY else TEXT_MUTED)
        icon(canvas, UiKit.Icon.WORLD, start + 5, sub, 11f, ink)
        label(canvas, region, start + 14, sub, 10.5f, ink, LEFT, false)
        val leader = party.leader ?: return
        val by = start + 25 + UiRenderer.measureText(region, UiRenderer.FONT, 10.5f).width()
        val limit = if (compact) end - 56 else slots - 36
        if (limit - by < 24) return
        val nameX = by + 15
        val room = limit - nameX
        val classes = if (party.expanded) 0 else party.members.count { !it.isReserved }
        val icons = if (classes == 0) 0f else CLASS_GAP + CLASS_SIZE + (classes - 1) * CLASS_STEP
        val who = fit(leader.displayName(), minOf(room, maxOf(32f, room - icons)), 10.5f, false)
        icon(canvas, UiKit.Icon.CROWN, by + 5, sub, 11f, color(CONTROL_WARNING))
        label(canvas, who, nameX, sub, 10.5f, color(TEXT_MUTED), LEFT, false)

        if (classes == 0) return
        var left = nameX + CLASS_GAP + UiRenderer.measureText(who, UiRenderer.FONT, 10.5f).width()
        for (member in party.members) {
            if (left + CLASS_SIZE > limit) break
            val image = AssetManager.get(member.classIconKey()) ?: continue
            canvas.drawImage(image, left, sub - CLASS_SIZE / 2, CLASS_SIZE, CLASS_SIZE, 1f)
            left += CLASS_STEP
        }
    }
}
