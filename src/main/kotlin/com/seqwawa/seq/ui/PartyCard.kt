package com.seqwawa.seq.ui

import com.seqwawa.seq.ui.theme.RowInk
import com.seqwawa.seq.managers.AssetManager
import com.seqwawa.seq.managers.PartyListing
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
    const val HEIGHT = 39f
    const val CARD_PADDING = 10f
    const val ART = 24f
    const val LABEL_OFFSET = ART + 8f
    private const val CLASS_SIZE = 14f
    private const val CLASS_STEP = CLASS_SIZE + 3
    private const val CLASS_GAP = 11f

    private enum class Badge(val caption: String, val ink: UiColor) {
        OPEN("Open", STATUS_SUCCESS_BORDER),
        INVITE("Invite", STATUS_WARNING_BORDER),
        FULL("Full", STATUS_DANGER_BORDER),
        CLOSED("Closed", TEXT_MUTED)
    }

    private fun badge(party: PartyListing) = when (party.status) {
        PartyStatus.OPEN -> if (party.joinPolicy == PartyJoinPolicy.INVITE_ONLY) Badge.INVITE else Badge.OPEN
        PartyStatus.FULL -> Badge.FULL
        else -> Badge.CLOSED
    }

    @JvmStatic fun header(canvas: UiCanvas, box: UiBounds, party: PartyListing, title: String, joined: Boolean, row: RowInk) {
        val cy = box.y + HEIGHT / 2
        val start = box.x + CARD_PADDING + LABEL_OFFSET
        val end = box.right() - 13
        val compact = box.width < 345
        val stacked = box.width < 480
        val state = badge(party)
        val count = "${party.occupiedSlots}/${party.maxSize}"
        val slots = if (compact) end - 14 else end - 64
        val region = if (stacked) start else slots - 66
        val leader = if (stacked) start + 24 else region - 157
        val titleRoom = (if (stacked) slots - 33 else leader - 8) - start
        val heading = if (compact && party.getRaidTags().size == 1 && UiRenderer.measureText(title, UiRenderer.FONT, 12f).width() > titleRoom)
            PartyListing.displayNameToBackendName(party.getRaidTags().first()) else title
        val ink = row[if (joined) ACCENT_PRIMARY else TEXT_PRIMARY]
        if (joined) icon(canvas, UiKit.Icon.CURSOR, box.x + 5, cy, 10f, row[ACCENT_SECONDARY])
        label(canvas, fit(heading, titleRoom, 12f, false), start, if (stacked) cy - 8 else cy, 12f, ink, LEFT, false)
        label(canvas, count, slots, if (compact) cy - 8 else cy, 11f, row[TEXT_SECONDARY], RIGHT, false)
        label(canvas, state.caption, end - 16, if (compact) cy + 8 else cy, 10.5f, row[state.ink], RIGHT, false)
        icon(canvas, if (party.expanded) UiKit.Icon.UP else UiKit.Icon.DOWN, end, cy, 12f, row[TEXT_MUTED])

        val sub = if (stacked) cy + 8 else cy
        label(canvas, party.location, region, sub, 10.5f, row[TEXT_SECONDARY], LEFT, false)
        val limit = if (compact) end - 56 else if (stacked) slots - 36 else region - 10
        val room = limit - leader
        if (party.expanded) {
            if (joined) label(canvas, fit("Your party", room, 10.5f, false), leader, sub, 10.5f, row[ACCENT_PRIMARY], LEFT, false)
            return
        }
        val partyLeader = party.leader ?: return
        val classes = party.members.size
        val icons = if (classes == 0) 0f else CLASS_GAP + CLASS_SIZE + (classes - 1) * CLASS_STEP
        val who = fit(partyLeader.displayName(), minOf(room, maxOf(32f, room - icons)), 10.5f, false)
        label(canvas, who, leader, sub, 10.5f, row[TEXT_MUTED], LEFT, false)

        if (classes == 0) return
        var left = leader + CLASS_GAP + UiRenderer.measureText(who, UiRenderer.FONT, 10.5f).width()
        for (member in party.members) {
            if (left + CLASS_SIZE > limit) break
            if (member.isReserved) {
                icon(canvas, UiKit.Icon.LOCK, left + CLASS_SIZE / 2, sub, 12f, row[CONTROL_WARNING])
            } else {
                val image = AssetManager.get(member.classIconKey()) ?: continue
                canvas.drawImage(image, left, sub - CLASS_SIZE / 2, CLASS_SIZE, CLASS_SIZE, 1f)
            }
            left += CLASS_STEP
        }
    }
}
