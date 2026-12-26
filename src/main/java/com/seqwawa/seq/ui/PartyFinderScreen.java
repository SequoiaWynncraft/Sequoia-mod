package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.PartyCard.CARD_PADDING;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.accessors.PartyAccessor;
import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.AssetManager;
import com.seqwawa.seq.managers.ThemeManager;
import com.seqwawa.seq.managers.PartyListing;
import com.seqwawa.seq.managers.PartyMember;
import com.seqwawa.seq.model.Activity;
import com.seqwawa.seq.model.Listing;
import com.seqwawa.seq.model.PartyJoinPolicy;
import com.seqwawa.seq.model.PartyRegion;
import com.seqwawa.seq.model.PartyStatus;
import com.seqwawa.seq.ui.UiKit.Tone;
import com.seqwawa.seq.ui.theme.RowInk;
import com.seqwawa.seq.utils.TextInputFilters;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.MinecraftUiRenderer;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public class PartyFinderScreen extends SequoiaPanelScreen implements PartyAccessor {

    private static final String[] RAID_TYPES = {
        "Nest of the Grootslangs",
        "Nexus of Light",
        "The Canyon Colossus",
        "The Nameless Anomaly",
        "The Wartorn Palace",
        "Prelude to Annihilation",
    };
    private static final PartyRegion[] PARTY_REGIONS = {
        PartyRegion.NA, PartyRegion.EU, PartyRegion.AS,
    };

    private static final float SIDEBAR_WIDTH = SequoiaSidebarNavigation.WIDTH;
    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    private static final float PADDING = SequoiaUiStyle.CONTENT_PADDING;
    private static final float SEARCH_BAR_HEIGHT = UiKit.CONTROL_HEIGHT;
    private static final float SEARCH_BAR_MARGIN = PADDING;
    private static final float HEADER_BUTTON_SPACING = UiKit.GAP;
    private static final float HEADER_BUTTON_HORIZONTAL_PADDING = 8;
    private static final float HEADER_ROLE_DROPDOWN_MIN_W = 80;
    private static final float HEADER_ROLE_DROPDOWN_TRAILING_SPACE = 24;
    private static final float SCROLL_SPEED = 28;

    private static final float MEMBER_ROW_HEIGHT = 26;
    private static final float CLASS_ICON_SIZE = 14;
    private static final float BUTTON_HEIGHT = UiKit.CONTROL_HEIGHT;
    private static final float JOIN_BUTTON_WIDTH = 64;

    private static final float MODAL_WIDTH = 300;
    private static final float MODAL_HEIGHT = 200;
    private static final float PARTY_MODAL_HEIGHT = 294;
    private static final float RAID_CIRCLE_SIZE = 36;
    private static final float RAID_CIRCLE_SPACING = 12;
    private static final float MODAL_DROPDOWN_H = UiKit.CONTROL_HEIGHT;
    private static final float MODAL_BUTTON_W = 80;
    private static final float MODAL_BUTTON_H = UiKit.CONTROL_HEIGHT;
    private static final float MODAL_BUTTON_HORIZONTAL_PADDING = 10;
    private static final float REGION_BUTTON_W = 40;
    private static final float REGION_BUTTON_SPACING = 8;
    private static final float JOIN_POLICY_BUTTON_W = 88;
    private static final float JOIN_POLICY_BUTTON_SPACING = 8;

    private static final float FILTER_BUTTON_W = 70;
    private static final int FILTER_ROWS = RAID_TYPES.length + 1;
    private static final long STATUS_BANNER_DURATION_MS = 3500L;

    private static final float LEADER_ACTION_BUTTON_HEIGHT = UiKit.CONTROL_HEIGHT;
    private static final float LEADER_ACTION_BUTTON_SPACING = 4;

    private static final float TITLE_FONT_SIZE = 17;
    private static final float HEADER_BUTTON_SIZE = UiKit.CONTROL_TEXT;
    private static final float MEMBER_FONT_SIZE = 12;
    private static final float SEARCH_FONT_SIZE = UiKit.CONTROL_TEXT;
    private static final float ROLE_FONT_SIZE = 11;
    private static final float RAID_LABEL_SIZE = 9;
    private static final float MODAL_TITLE_SIZE = 16;
    private static final float MODAL_LABEL_SIZE = 12;

    private static final float GAZ_EARS_RISE = PartyCard.ART * 0.55f;
    private static final String GAZ_EARS_ASSET = "gaz_ears";
    private static final String GAZ_EARS_UUID = "66efb975-31b4-499e-9b46-a34980edd8ee";
    private static final String LEA_UUID = "7792daec-00d8-49ce-b44e-fe97c5ec4e75";
    private static final String NEXUS_OF_LIGHT = "Nexus of Light";
    private static final String NEXUS_OF_LEA = "Nexus of Lea";
    private static final String[] ROLES = {"DPS", "Healer", "Tank", "Other"};
    private static final PartyJoinPolicy[] JOIN_POLICIES = {PartyJoinPolicy.OPEN, PartyJoinPolicy.INVITE_ONLY};

    private final boolean openCreateModalOnInit;
    private final ScrollPane scroll = new ScrollPane();
    private final TextField search = new TextField();
    private final TimedBanner statusBanner = new TimedBanner(Clocks::monotonicMillis);

    private enum Overlay { NONE, ROLE, MANAGE, INVITE, FILTER }

    private Overlay overlay = Overlay.NONE;
    private String selectedRole;
    private enum Management {
        EDIT, INVITE_ALL, SCAN, CHANGE_STATUS, DELIST;

        static final List<Management> ACTIONS = List.of(values());

        String label(OpenClose status) {
            return switch (this) {
                case EDIT -> "Edit party";
                case INVITE_ALL -> "Invite all";
                case SCAN -> "Scan party";
                case CHANGE_STATUS -> status.label;
                case DELIST -> "Delist party";
            };
        }
    }

    private PartyModalFor modalFor;
    private TextField inviteUsername;
    private Set<String> modalSelectedRaids;
    private int modalReservedSlots;
    private PartyRegion modalSelectedRegion;
    private PartyJoinPolicy modalJoinPolicy;
    private String reservedSlotsInput;

    private final RaidFilter filter = new RaidFilter();
    private final List<MemberButton> renderedMemberActionBounds = new ArrayList<>();
    private final List<JoinButton> renderedJoinButtonBounds = new ArrayList<>();
    private List<PartyListing> measuredParties;
    private UiStack<PartyListing> cards;
    private boolean cardsUnfolding;
    private List<UiStack.Row<PartyListing>> renderedCards = List.of();
    private HeaderControlsLayout drawnHeader;
    private LeaderControls drawnLeaderControls;

    static final class RaidFilter {
        private final Set<String> selected = new HashSet<>();

        void toggle(int index) {
            if (index == 0) {
                selected.clear();
            } else {
                String raid = RAID_TYPES[index - 1];
                if (!selected.add(raid)) selected.remove(raid);
                if (selected.size() == RAID_TYPES.length) selected.clear();
            }
        }

        boolean checked(int index) {
            return index == 0 ? selected.isEmpty() : selected.contains(RAID_TYPES[index - 1]);
        }

        boolean matches(List<String> tags) {
            return selected.isEmpty() || !Collections.disjoint(selected, tags);
        }

        String label() {
            return switch (selected.size()) {
                case 0 -> "All raids";
                case 1 -> PartyListing.displayNameToBackendName(selected.iterator().next());
                default -> selected.size() + " raids";
            };
        }
    }

    private enum MemberAction {
        PROMOTE,
        KICK
    }

    private record MemberButton(MemberAction action, long listingId, String memberUuid, UiBounds bounds) {}

    private record JoinButton(long listingId, boolean leave, UiBounds bounds) {}

    enum OpenClose {
        CLOSE("Close party"),
        OPEN("Open party"),
        AUTO_CLOSED("Auto-closed");

        final String label;

        OpenClose(String label) {
            this.label = label;
        }

        static OpenClose of(Listing listing) {
            if (listing != null && listing.isAutoCapacityClosed()) return AUTO_CLOSED;
            return listing != null && listing.status() == PartyStatus.CLOSED ? OPEN : CLOSE;
        }
    }

    record LeaderControls(long listingId, OpenClose openClose) {
        static LeaderControls of(Listing listing, boolean lead) {
            return lead && listing != null ? new LeaderControls(listing.id(), OpenClose.of(listing)) : null;
        }

        static LeaderControls clicked(LeaderControls drawn, Listing current, boolean lead) {
            LeaderControls now = of(current, lead);
            return drawn != null && now != null && now.listingId() == drawn.listingId() ? drawn : null;
        }

        static OpenClose openCloseClicked(LeaderControls drawn, Listing current, boolean lead) {
            return drawn != null && drawn.equals(of(current, lead)) ? drawn.openClose() : null;
        }
    }

    record PartyModalFor(Long listingId) {
        static final PartyModalFor CREATE = new PartyModalFor(null);

        static PartyModalFor of(Listing current, boolean lead) {
            if (current == null) return CREATE;
            return lead ? new PartyModalFor(current.id()) : null;
        }

        static PartyModalFor still(PartyModalFor opened, Listing current, boolean lead) {
            return opened != null && opened.equals(of(current, lead)) ? opened : null;
        }

        boolean updates() {
            return listingId != null;
        }
    }

    record HeaderControlsLayout(
            UiBounds searchBar,
            UiBounds manageButton,
            UiBounds inviteButton,
            UiBounds newPartyButton,
            UiBounds roleDropdown,
            UiBounds filterButton,
            UiBounds title,
            float height) {}

    private record PartyModal(float x, float y) {
        UiBounds box() {
            return new UiBounds(x, y, MODAL_WIDTH, PARTY_MODAL_HEIGHT);
        }

        UiBounds raidCircle(int index) {
            float totalCirclesW = RAID_TYPES.length * RAID_CIRCLE_SIZE + (RAID_TYPES.length - 1) * RAID_CIRCLE_SPACING;
            float circleStartX = x + (MODAL_WIDTH - totalCirclesW) / 2f;
            return new UiBounds(circleStartX + index * (RAID_CIRCLE_SIZE + RAID_CIRCLE_SPACING), y + 38,
                    RAID_CIRCLE_SIZE, RAID_CIRCLE_SIZE);
        }

        float reservedLabelY() {
            return y + 38 + RAID_CIRCLE_SIZE + 16;
        }

        UiBounds reservedField() {
            return new UiBounds(x + MODAL_WIDTH / 2 - 22, reservedLabelY() + 12, 44, BUTTON_HEIGHT);
        }

        UiBounds slotButton(boolean increase) {
            UiBounds field = reservedField();
            float left = increase ? field.right() + UiKit.GAP : field.x() - UiKit.GAP - BUTTON_HEIGHT;
            return new UiBounds(left, field.y(), BUTTON_HEIGHT, BUTTON_HEIGHT);
        }

        float regionLabelY() {
            return reservedField().y() + MODAL_DROPDOWN_H + 18;
        }

        UiBounds region(int index) {
            float totalRegionButtonsW =
                    PARTY_REGIONS.length * REGION_BUTTON_W + (PARTY_REGIONS.length - 1) * REGION_BUTTON_SPACING;
            float regionStartX = x + (MODAL_WIDTH - totalRegionButtonsW) / 2f;
            return new UiBounds(regionStartX + index * (REGION_BUTTON_W + REGION_BUTTON_SPACING), regionLabelY() + 12,
                    REGION_BUTTON_W, MODAL_DROPDOWN_H);
        }

        float joinPolicyLabelY() {
            return regionLabelY() + 12 + MODAL_DROPDOWN_H + 16;
        }

        UiBounds joinPolicy(int index) {
            float total = JOIN_POLICIES.length * JOIN_POLICY_BUTTON_W
                    + (JOIN_POLICIES.length - 1) * JOIN_POLICY_BUTTON_SPACING;
            float startX = x + (MODAL_WIDTH - total) / 2f;
            return new UiBounds(startX + index * (JOIN_POLICY_BUTTON_W + JOIN_POLICY_BUTTON_SPACING),
                    joinPolicyLabelY() + 12, JOIN_POLICY_BUTTON_W, MODAL_DROPDOWN_H);
        }

        UiBounds createButton(float width) {
            return new UiBounds(x + (MODAL_WIDTH - width) / 2f, y + PARTY_MODAL_HEIGHT - MODAL_BUTTON_H - 14,
                    width, MODAL_BUTTON_H);
        }
    }

    public PartyFinderScreen(Screen parent) {
        this(parent, false);
    }

    public PartyFinderScreen(Screen parent, boolean openCreateModalOnInit) {
        super(Component.literal("Party Finder"), parent, SequoiaSidebarNavigation.Destination.PARTY_FINDER);
        this.openCreateModalOnInit = openCreateModalOnInit;
    }

    @Override
    protected void init() {
        super.init();
        party().actions().refreshData();
        if (openCreateModalOnInit && party().getJoinedPartyIndex() < 0 && !party().isPartyLeader()) {
            openPartyModal(false);
        }
    }

    @Override
    protected void draw(UiCanvas canvas) {
        float screenWidth = canvas.metrics().width();
        float screenHeight = canvas.metrics().height();
        String fontName = UiRenderer.FONT;

        float panelX = SIDEBAR_WIDTH;
        float panelWidth = screenWidth - SIDEBAR_WIDTH;
        HeaderControlsLayout headerLayout = computeHeaderControlsLayout(panelX, panelWidth, fontName);
        drawnHeader = headerLayout;
        Listing joined = party().getCurrentListing();
        if (overlay == Overlay.MANAGE && LeaderControls.clicked(drawnLeaderControls, joined, party().isPartyLeader()) == null)
            overlay = Overlay.NONE;
        drawnLeaderControls = LeaderControls.of(joined, party().isPartyLeader());
        float headerHeight = headerLayout.height();

        drawMenu(canvas, headerHeight);
        renderHeaderControls(canvas, headerLayout);

        UiKit.rule(canvas, panelX + PADDING, headerHeight - 2, panelWidth - 2 * PADDING - 6);
        float contentY = headerHeight + 1;
        float contentHeight = screenHeight - contentY - PADDING;

        renderedMemberActionBounds.clear();
        renderedJoinButtonBounds.clear();

        canvas.save();
        canvas.scissor(panelX, contentY, panelWidth, contentHeight);
        renderedCards = layoutCards(panelX, panelWidth, contentY, contentHeight);
        if (renderedCards.isEmpty()) {
            float x = panelX + panelWidth / 2;
            float y = contentY + contentHeight / 2;
            boolean filtered = !search.text().isEmpty() || !filter.checked(0);
            UiKit.label(canvas, filtered ? "No matching parties" : "No parties listed", x, y - 10, 16,
                    color(TEXT_PRIMARY), UiCanvas.HorizontalAlign.CENTER, true);
            UiKit.label(canvas, filtered ? "Try a different search or filter." : "Create a party or check back later.",
                    x, y + 12, 12, color(TEXT_MUTED), UiCanvas.HorizontalAlign.CENTER, false);
        }
        boolean overList = overlay == Overlay.NONE && modalFor == null
                && pointer.y() >= contentY && pointer.y() < contentY + contentHeight;
        for (var card : renderedCards) {
            UiBounds box = card.bounds();
            boolean hovered = overList && box.contains(pointer) && pointer.y() < box.bottom();
            renderPartyCard(canvas, fontName, card, joined, hovered);
            PartyListing party = card.item();
            float open = unfolded(party);
            if (open <= 0) continue;
            canvas.save();
            if (open < 1) {
                float from = Math.max(contentY, box.y());
                canvas.scissor(panelX, from, panelWidth, Math.min(contentY + contentHeight, box.bottom()) - from);
            }
            int actions = renderedMemberActionBounds.size(), joins = renderedJoinButtonBounds.size();
            renderPartyDetails(canvas, fontName, party,
                    new UiBounds(box.x(), box.y(), box.width(), PartyCard.HEIGHT + detailsHeight(party)), joined, hovered);
            canvas.restore();
            if (open < 1) {
                renderedMemberActionBounds.subList(actions, renderedMemberActionBounds.size()).clear();
                renderedJoinButtonBounds.subList(joins, renderedJoinButtonBounds.size()).clear();
            }
        }
        canvas.restore();

        scroll.draw(canvas, scrollTrack(panelX, panelWidth, contentY, contentHeight));

        if (hasModal()) {
            UiFrame.dimContent(canvas, panelX);
        }
        if (modalFor != null) {
            var dialog = partyDialog(panelX, panelWidth, screenHeight);
            dialog.draw(canvas, () -> renderPartyModal(canvas, fontName, dialog.local(pointer)));
        } else if (overlay == Overlay.ROLE) {
            renderRoleDropdownMenu(canvas, headerLayout.roleDropdown());
        } else if (overlay == Overlay.MANAGE) {
            renderManagement(canvas, managementMenu(headerLayout, screenHeight));
        }
        if (overlay == Overlay.INVITE) {
            renderInviteModal(canvas, fontName, panelX, panelWidth, screenHeight);
        } else if (overlay == Overlay.FILTER) {
            renderRaidFilter(canvas, raidMenu(headerLayout.filterButton(), screenHeight));
        }

        renderStatusBanner(canvas, panelX, panelWidth, screenHeight);
    }

    private List<UiStack.Row<PartyListing>> layoutCards(float panelX, float panelWidth, float contentY, float contentHeight) {
        List<PartyListing> parties = party().getParties();
        boolean unfolding = false;
        for (var listing : parties) {
            float open = unfolded(listing);
            unfolding |= open > 0 && open < 1;
        }
        if (parties != measuredParties || unfolding || cardsUnfolding || !search.text().isEmpty()) {
            String query = search.text().strip().toLowerCase(Locale.ROOT);
            List<PartyListing> shown = parties.stream()
                    .filter(p -> filter.matches(p.getRaidTags()) && p.matchesSearch(query)).toList();
            cards = new UiStack<>(shown, PartyFinderScreen::cardHeight, 0, 0);
            measuredParties = query.isEmpty() ? parties : null;
        }
        cardsUnfolding = unfolding;
        UiBounds view = new UiBounds(panelX + PADDING, contentY, panelWidth - PADDING * 2 - 6, contentHeight);
        return cards.visible(scroll, view, GAZ_EARS_RISE);
    }

    static int memberRows(List<PartyMember> members) {
        int rows = 0;
        boolean reserved = false;
        for (var member : members) {
            if (member.isUnassigned()) reserved = true;
            else rows++;
        }
        return rows + (reserved ? 1 : 0);
    }

    private static float cardHeight(PartyListing party) {
        return PartyCard.HEIGHT + Math.round(detailsHeight(party) * unfolded(party));
    }

    private static float detailsHeight(PartyListing party) {
        return Math.max(1, memberRows(party.members)) * MEMBER_ROW_HEIGHT + CARD_PADDING;
    }

    private static float unfolded(PartyListing party) {
        return UiMotion.toward(List.of("party", party.id), party.expanded ? 1 : 0, 200);
    }

    private static UiBounds scrollTrack(float panelX, float panelWidth, float contentY, float contentHeight) {
        return new UiBounds(panelX + panelWidth - PADDING, contentY, 3, contentHeight);
    }

    @Override
    public void tick() {
        super.tick();
        statusBanner.show(party().consumeLatestPartyError(), STATUS_BANNER_DURATION_MS);
    }

    private void showStatusBanner(String message) {
        statusBanner.show(message, STATUS_BANNER_DURATION_MS);
    }

    private void renderStatusBanner(UiCanvas canvas, float panelX, float panelWidth, float screenHeight) {
        String message = statusBanner.message();
        if (message == null) {
            return;
        }

        UiKit.notice(canvas, message, panelX + panelWidth / 2, screenHeight - 12, panelWidth - 20);
    }

    private void renderHeaderControls(UiCanvas canvas, HeaderControlsLayout layout) {
        UiBounds title = layout.title();
        UiKit.title(canvas, "Party Finder", title.x(), title.centerY(), TITLE_FONT_SIZE, UiCanvas.HorizontalAlign.LEFT);
        search.draw(canvas, layout.searchBar(), SEARCH_FONT_SIZE, "Search parties", true);
        if (layout.manageButton() != null) {
            button(canvas, layout.inviteButton(), "Invite", Tone.PRIMARY);
            UiBounds manage = layout.manageButton();
            DropdownMenu.trigger(canvas, manage.x(), manage.y(), manage.width(), manage.height(),
                    "Manage", overlay == Overlay.MANAGE, true, pointer.x(), pointer.y());
        } else {
            button(canvas, layout.newPartyButton(), "New party", party().getJoinedPartyIndex() >= 0 ? Tone.DISABLED : Tone.PRIMARY);
        }
        UiBounds trigger = layout.filterButton();
        DropdownMenu.trigger(canvas, trigger.x(), trigger.y(), trigger.width(), trigger.height(),
                filter.label(), overlay == Overlay.FILTER, true, pointer.x(), pointer.y());
        renderRoleDropdownButton(canvas, layout.roleDropdown());
    }

    private void button(UiCanvas canvas, UiBounds box, String label, Tone tone) {
        UiKit.action(canvas, box, label, box.contains(pointer), tone);
    }

    private HeaderControlsLayout drawnHeader(float panelWidth) {
        return hitTestedHeader(drawnHeader, () ->
                computeHeaderControlsLayout(SIDEBAR_WIDTH, panelWidth, UiRenderer.FONT));
    }

    static HeaderControlsLayout hitTestedHeader(HeaderControlsLayout drawn, Supplier<HeaderControlsLayout> now) {
        return drawn != null ? drawn : now.get();
    }

    private HeaderControlsLayout computeHeaderControlsLayout(float panelX, float panelWidth, String fontName) {
        boolean leader = party().isPartyLeader();
        return computeHeaderControlsLayout(panelX, panelWidth, paddedHeaderButtonWidth(leader ? "Invite" : "New party"),
                leader ? paddedHeaderButtonWidth("Manage") + 14 : 0, roleDropdownWidth(fontName),
                textWidth("Party Finder", UiRenderer.BOLD, TITLE_FONT_SIZE) + 8);
    }

    static HeaderControlsLayout computeHeaderControlsLayout(
            float panelX, float panelWidth, float actionWidth, float manageWidth, float preferredRoleWidth,
            float titleWidth) {
        float searchX = panelX + SEARCH_BAR_MARGIN;
        float searchY = (HEADER_HEIGHT - SEARCH_BAR_HEIGHT) / 2f;
        float rightEdge = panelX + panelWidth - SEARCH_BAR_MARGIN;
        float availableWidth = Math.max(0, rightEdge - searchX);
        float gap = HEADER_BUTTON_SPACING;
        var flow = new UiFlow(new UiBounds(searchX, searchY, availableWidth, SEARCH_BAR_HEIGHT), gap);
        UiBounds title = flow.place(titleWidth);
        if (flow.remaining() < 76 + gap + FILTER_BUTTON_W) flow.breakLine();
        UiBounds searchBar = flow.place(SequoiaUiStyle.searchWidth(flow.remaining() - gap - FILTER_BUTTON_W));
        UiBounds filter = flow.place(FILTER_BUTTON_W);
        float roleWidth = Math.min(preferredRoleWidth, Math.max(50f, panelWidth * 0.3f));
        boolean leader = manageWidth > 0;
        UiBounds primary = flow.place(actionWidth, leader ? manageWidth : roleWidth);
        UiBounds manage = leader ? flow.place(manageWidth) : null;
        UiBounds role = flow.place(roleWidth);
        return new HeaderControlsLayout(searchBar, manage, leader ? primary : null, leader ? null : primary,
                role, filter, title, flow.bottom() + searchY);
    }

    private static float paddedHeaderButtonWidth(String label) {
        return (float) Math.ceil(textWidth(label, UiRenderer.FONT, HEADER_BUTTON_SIZE))
                + HEADER_BUTTON_HORIZONTAL_PADDING * 2;
    }

    private static float roleDropdownWidth(String fontName) {
        float widestLabel = textWidth("Your role", fontName, HEADER_BUTTON_SIZE);
        for (String role : ROLES) {
            widestLabel = Math.max(widestLabel, textWidth(role, fontName, HEADER_BUTTON_SIZE));
        }
        return Math.max(
                HEADER_ROLE_DROPDOWN_MIN_W,
                (float) Math.ceil(widestLabel) + HEADER_BUTTON_HORIZONTAL_PADDING + HEADER_ROLE_DROPDOWN_TRAILING_SPACE);
    }

    private void renderRoleDropdownButton(UiCanvas canvas, UiBounds bounds) {
        DropdownMenu.trigger(canvas, bounds.x(), bounds.y(), bounds.width(), bounds.height(),
                selectedRole != null ? selectedRole : "Your role", overlay == Overlay.ROLE, true, pointer.x(), pointer.y());
    }

    private void renderRoleDropdownMenu(UiCanvas canvas, UiBounds roleDropdown) {
        DropdownMenu.list(canvas, roleDropdown.x(), roleDropdown.y() + SEARCH_BAR_HEIGHT, roleDropdown.width(),
                DropdownMenu.ROW_HEIGHT, java.util.Arrays.asList(ROLES), i -> ROLES[i].equals(selectedRole),
                0, ROLES.length, pointer.x(), pointer.y());
    }

    private static UiBounds managementMenu(HeaderControlsLayout header, float height) {
        UiBounds button = header.manageButton();
        float width = Math.min(110, button.right() - SIDEBAR_WIDTH);
        float h = Math.min(Management.ACTIONS.size() * DropdownMenu.ROW_HEIGHT, height);
        return new UiBounds(button.right() - width, Math.min(button.bottom() + 2, height - h), width, h);
    }

    private void renderManagement(UiCanvas canvas, UiBounds menu) {
        float h = menu.height() / Management.ACTIONS.size();
        menu.fill(canvas, color(BACKGROUND_POPUP));
        for (Management action : Management.ACTIONS) {
            UiBounds row = new UiBounds(menu.x(), menu.y() + action.ordinal() * h, menu.width(), h);
            boolean disabled = action == Management.CHANGE_STATUS && drawnLeaderControls.openClose() == OpenClose.AUTO_CLOSED;
            if (row.contains(pointer)) row.fill(canvas, color(CONTROL_INPUT_HOVER));
            DropdownMenu.label(canvas, row.x() + 8, row.centerY(), row.width() - 16, action.label(drawnLeaderControls.openClose()),
                    color(disabled ? TEXT_DISABLED : action == Management.DELIST ? STATUS_DANGER_BORDER : TEXT_PRIMARY));
        }
    }

    private void manage(Management action) {
        Listing current = party().getCurrentListing();
        LeaderControls leader = LeaderControls.clicked(drawnLeaderControls, current, party().isPartyLeader());
        if (leader == null) return;
        switch (action) {
            case EDIT -> openPartyModal(true);
            case INVITE_ALL -> {
                showStatusBanner("Preparing party invites...");
                party().reply(party().game().inviteAllCurrentMembers(), (result, error) -> {
                    if (result != null) showStatusBanner(result.message());
                });
            }
            case SCAN -> showStatusBanner(party().game().scanCurrentWynnParty().message());
            case CHANGE_STATUS -> {
                OpenClose clicked = LeaderControls.openCloseClicked(leader, current, true);
                if (clicked == OpenClose.AUTO_CLOSED) {
                    showStatusBanner("Party is auto-closed at capacity and will reopen when a slot frees.");
                } else if (clicked == OpenClose.OPEN) {
                    party().actions().reopenParty(leader.listingId());
                } else if (clicked == OpenClose.CLOSE) {
                    party().actions().closeParty(leader.listingId());
                }
            }
            case DELIST -> party().actions().delistParty(leader.listingId());
        }
    }

    private static boolean onHeader(UiBounds box, UiPointer at) {
        return box.contains(at) && at.y() < box.y() + PartyCard.HEIGHT;
    }

    private void renderPartyCard(UiCanvas canvas, String font, UiStack.Row<PartyListing> card, Listing joined, boolean hovered) {
        PartyListing party = card.item();
        UiBounds box = card.bounds();
        boolean isJoined = joined != null && joined.id() == party.id;
        var ink = UiKit.row(canvas, box.inset(0, canvas.metrics().uiPixel()), BACKGROUND_BODY, isJoined, hovered);
        List<String> tags = getRenderedRaidTags(party);
        float left = box.x() + CARD_PADDING;
        drawRaidIconCircle(canvas, font, left, box.y() + (PartyCard.HEIGHT - PartyCard.ART) / 2,
                PartyCard.ART, tags, hasEasterEggMember(party, GAZ_EARS_UUID));
        PartyCard.header(canvas, box, party, getPartyCardLabel(party), isJoined, ink);
    }

    private void renderPartyDetails(
            UiCanvas canvas, String font, PartyListing party, UiBounds box, Listing joined, boolean hovered) {
        boolean isJoined = joined != null && joined.id() == party.id;
        var ink = ThemeManager.currentTheme().rowInk(BACKGROUND_BODY, isJoined || hovered);
        float left = box.x() + CARD_PADDING;
        boolean managing = isJoined && party().isPartyLeader();
        boolean actionable = !managing && (isJoined || joined == null && party.isJoinable());
        float memberY = box.y() + PartyCard.HEIGHT;
        float width = box.width() - CARD_PADDING * 2;
        int reserved = 0;
        for (PartyMember member : party.members) {
            if (member.isUnassigned()) {
                reserved++;
                continue;
            }
            boolean besideJoin = actionable && memberY + MEMBER_ROW_HEIGHT >= box.bottom() - CARD_PADDING;
            renderMemberRow(canvas, font, left, memberY, besideJoin ? width - JOIN_BUTTON_WIDTH - 8 : width,
                    member, party.id, managing, ink);
            memberY += MEMBER_ROW_HEIGHT;
        }
        if (reserved > 0) {
            float cy = memberY + MEMBER_ROW_HEIGHT / 2;
            float room = width - PartyCard.LABEL_OFFSET - (actionable ? JOIN_BUTTON_WIDTH + 8 : 0);
            UiKit.icon(canvas, UiKit.Icon.LOCK, left + PartyCard.ART / 2, cy, 12, ink.get(CONTROL_WARNING));
            String label = room < 98 ? reserved + " reserved" : reserved == 1 ? "1 spot reserved" : reserved + " spots reserved";
            UiKit.label(canvas, UiKit.fit(label, room, 11, false), left + PartyCard.LABEL_OFFSET, cy, 11,
                    ink.get(TEXT_MUTED), UiCanvas.HorizontalAlign.LEFT, false);
        }
        if (!actionable) return;

        UiBounds button = new UiBounds(box.right() - CARD_PADDING - JOIN_BUTTON_WIDTH,
                box.bottom() - CARD_PADDING - (MEMBER_ROW_HEIGHT + BUTTON_HEIGHT) / 2f, JOIN_BUTTON_WIDTH, BUTTON_HEIGHT);
        renderedJoinButtonBounds.add(new JoinButton(party.id, isJoined, button));
        UiKit.action(canvas, button, isJoined ? "Leave" : "Join", button.contains(pointer),
                isJoined ? Tone.DANGER : Tone.PRIMARY);
    }

    private void renderMemberRow(
            UiCanvas canvas,
            String fontName,
            float x,
            float y,
            float w,
            PartyMember member,
            long listingId,
            boolean amLeaderOfThisParty,
            RowInk ink) {
        float rowX = x + PartyCard.LABEL_OFFSET;
        float centerY = y + MEMBER_ROW_HEIGHT / 2f;

        boolean showLeaderActions =
                amLeaderOfThisParty && !member.isLeader && !member.isReserved && !member.isObserved;

        if (member.isLeader || member.isReserved) {
            UiKit.icon(canvas, member.isLeader ? UiKit.Icon.CROWN : UiKit.Icon.LOCK,
                    x + PartyCard.ART / 2, centerY, 13, ink.get(CONTROL_WARNING));
        }

        float actionButtonsWidth = showLeaderActions
                ? renderLeaderMemberActions(canvas, x, y, w, listingId, member.playerUUID) + 8 : 0;
        UiImage icon = getMemberClassIcon(member);
        String role = member.isReserved || member.isObserved ? "" : member.role;
        float memberSuffixWidth = 8 + (icon == null ? 0 : CLASS_ICON_SIZE + 6) + textWidth(role, fontName, ROLE_FONT_SIZE);
        String memberName = UiKit.fit(member.displayName(), x + w - actionButtonsWidth - memberSuffixWidth - rowX,
                MEMBER_FONT_SIZE, false);
        drawText(
                canvas,
                fontName,
                MEMBER_FONT_SIZE,
                ink.get(TEXT_SECONDARY),
                rowX,
                centerY,
                memberName,
                UiCanvas.HorizontalAlign.LEFT);

        float nameW = textWidth(memberName, fontName, MEMBER_FONT_SIZE);

        rowX += nameW + 8;
        if (icon != null) {
            float iconY = y + (MEMBER_ROW_HEIGHT - CLASS_ICON_SIZE) / 2f;
            drawImage(canvas, icon, rowX, iconY, CLASS_ICON_SIZE, CLASS_ICON_SIZE, 255);
            rowX += CLASS_ICON_SIZE + 6;
        }

        if (!role.isEmpty()) {
            drawText(canvas, fontName, ROLE_FONT_SIZE, ink.get(TEXT_MUTED), rowX, centerY, role, UiCanvas.HorizontalAlign.LEFT);
        }
    }

    private float renderLeaderMemberActions(
            UiCanvas canvas,
            float rowX,
            float rowY,
            float rowWidth,
            long listingId,
            String memberUuid) {
        float promoteButtonWidth = paddedHeaderButtonWidth("Promote");
        float kickButtonWidth = paddedHeaderButtonWidth("Kick");
        float buttonY = rowY + (MEMBER_ROW_HEIGHT - LEADER_ACTION_BUTTON_HEIGHT) / 2f;
        float kickX = rowX + rowWidth - kickButtonWidth;
        float promoteX = kickX - LEADER_ACTION_BUTTON_SPACING - promoteButtonWidth;
        drawMemberButton(canvas, new MemberButton(MemberAction.PROMOTE, listingId, memberUuid,
                new UiBounds(promoteX, buttonY, promoteButtonWidth, LEADER_ACTION_BUTTON_HEIGHT)), "Promote", Tone.SECONDARY);
        drawMemberButton(canvas, new MemberButton(MemberAction.KICK, listingId, memberUuid,
                new UiBounds(kickX, buttonY, kickButtonWidth, LEADER_ACTION_BUTTON_HEIGHT)), "Kick", Tone.DANGER);
        return rowX + rowWidth - promoteX;
    }

    private void drawMemberButton(UiCanvas canvas, MemberButton button, String label, Tone tone) {
        button(canvas, button.bounds(), label, tone);
        renderedMemberActionBounds.add(button);
    }

    private static float modalActionButtonWidth(String label, String fontName) {
        return Math.max(
                MODAL_BUTTON_W,
                (float) Math.ceil(textWidth(label, fontName, MODAL_LABEL_SIZE))
                        + MODAL_BUTTON_HORIZONTAL_PADDING * 2);
    }

    private static void drawSlotButton(UiCanvas canvas, UiPointer pointer, UiBounds button, boolean increase, boolean enabled) {
        UiKit.field(canvas, button, false, button.contains(pointer), enabled, false);
        UiKit.icon(canvas, increase ? UiKit.Icon.PLUS : UiKit.Icon.MINUS, button.centerX(), button.centerY(), 10,
                color(enabled ? TEXT_PRIMARY : TEXT_DISABLED));
    }

    private void drawRaidIconCircle(
            UiCanvas canvas,
            String fontName,
            float x,
            float y,
            float size,
            List<String> raidTags,
            boolean drawGazEarsOverlay) {
        float cx = x + size / 2f;
        float cy = y + size / 2f;
        float radius = size / 2f - 1;

        if (raidTags.isEmpty()) {
            return;
        }

        if (raidTags.size() == 1 && PartyListing.displayNameToAssetKey(canonicalizeRaidTag(raidTags.get(0))) == null) {
            drawText(
                    canvas,
                    fontName,
                    RAID_LABEL_SIZE,
                    color(TEXT_PRIMARY),
                    cx,
                    cy,
                    raidTags.get(0),
                    UiCanvas.HorizontalAlign.CENTER);
            return;
        }

        int count = raidTags.size();
        List<String> renderTags = raidTags;
        if (count == 3) {
            int nolIndex = indexOfCanonicalNexusOfLight(raidTags);
            if (nolIndex > 0) {
                List<String> reordered = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    reordered.add(raidTags.get((nolIndex + i) % count));
                }
                renderTags = reordered;
            }
        }

        float anglePerSlice = (float) ((2.0 * Math.PI) / count);
        float startAngle;
        if (count == 2) {
            startAngle = (float) (-Math.PI / 4.0);
        } else if (count == 3) {
            startAngle = (float) (-5.0 * Math.PI / 6.0);
        } else if (count == 4) {
            startAngle = (float) (-Math.PI / 4.0);
        } else {
            startAngle = (float) (-Math.PI / 2.0);
        }

        for (int i = 0; i < count; i++) {
            String tag = renderTags.get(i);
            String assetKey = PartyListing.displayNameToAssetKey(canonicalizeRaidTag(tag));
            UiImage raidIcon = AssetManager.get(assetKey);

            float sliceStart = startAngle + i * anglePerSlice;
            float sliceEnd = sliceStart + anglePerSlice;

            if (count == 1) {
                if (raidIcon != null) {
                    canvas.save();
                    canvas.beginPath();
                    canvas.circle(cx, cy, radius);
                    canvas.fillCurrentPathWithImage(raidIcon, x, y, size, size, 1.0f);
                    canvas.closePath();
                    canvas.restore();
                } else {
                    drawText(
                            canvas,
                            fontName,
                            RAID_LABEL_SIZE,
                            color(TEXT_PRIMARY),
                            cx,
                            cy,
                            tag,
                            UiCanvas.HorizontalAlign.CENTER);
                }
            } else if (count == 2) {
                float edgeX1 = cx + radius * (float) Math.cos(sliceStart);
                float edgeY1 = cy + radius * (float) Math.sin(sliceStart);

                canvas.save();
                canvas.beginPath();
                canvas.moveTo(edgeX1, edgeY1);
                canvas.arc(cx, cy, radius, sliceStart, sliceEnd, UiCanvas.ArcDirection.CLOCKWISE);
                canvas.closePath();

                if (raidIcon != null) {
                    canvas.fillCurrentPathWithImage(raidIcon, x, y, size, size, 1.0f);
                } else {
                    canvas.fillPath(color(ACCENT_PRIMARY));
                }
                canvas.restore();
            } else {
                canvas.save();
                canvas.beginPath();
                canvas.moveTo(cx, cy);
                canvas.arc(cx, cy, radius, sliceStart, sliceEnd, UiCanvas.ArcDirection.CLOCKWISE);
                canvas.closePath();

                if (raidIcon != null) {
                    canvas.fillCurrentPathWithImage(raidIcon, x, y, size, size, 1.0f);
                } else {
                    canvas.fillPath(color(ACCENT_PRIMARY));
                }
                canvas.restore();
            }
        }

        if (count >= 2) {
            if (count == 2) {
                float splitAngle = startAngle;
                float dx = radius * (float) Math.cos(splitAngle);
                float dy = radius * (float) Math.sin(splitAngle);
                canvas.strokeLine(cx - dx, cy - dy, cx + dx, cy + dy, 1.25f, color(ACCENT_PRIMARY_DARK));
            } else {
                for (int i = 0; i < count; i++) {
                    float splitAngle = startAngle + i * anglePerSlice;
                    float edgeX = cx + radius * (float) Math.cos(splitAngle);
                    float edgeY = cy + radius * (float) Math.sin(splitAngle);
                    canvas.strokeLine(cx, cy, edgeX, edgeY, 1.25f, color(ACCENT_PRIMARY_DARK));
                }
            }
        }

        if (drawGazEarsOverlay) {
            UiImage gazEars = AssetManager.get(GAZ_EARS_ASSET);
            if (gazEars != null) {
                drawImage(canvas, gazEars, x + size * 0.1f, y - GAZ_EARS_RISE, size, size, 255);
            }
        }
    }

    private static UiDialog partyDialog(float panelX, float panelWidth, float screenHeight) {
        return new UiDialog(new UiBounds(panelX, 0, panelWidth, screenHeight), MODAL_WIDTH, PARTY_MODAL_HEIGHT);
    }

    private String createLabel() {
        return modalFor.updates() ? "Update party" : "Create party";
    }

    private static void drawPrimaryButton(UiCanvas canvas, UiPointer pointer, UiBounds button, String label) {
        UiKit.action(canvas, button, label, button.contains(pointer), Tone.PRIMARY);
    }

    private static void drawModalFrame(UiCanvas canvas, UiBounds box, String title, float titleOffset) {
        UiKit.frame(canvas, box, color(BACKGROUND_BODY_OPAQUE), color(ACCENT_SECONDARY));
        UiKit.label(canvas, title, box.centerX(), box.y() + titleOffset, MODAL_TITLE_SIZE, color(TEXT_PRIMARY),
                UiCanvas.HorizontalAlign.CENTER, true);
    }

    private void renderPartyModal(UiCanvas canvas, String fontName, UiPointer at) {
        var modal = new PartyModal(0, 0);
        UiBounds box = modal.box();
        drawModalFrame(canvas, box,
                modalFor.updates() ? "Manage party" : "Create party", 18);

        for (int i = 0; i < RAID_TYPES.length; i++) {
            String rt = RAID_TYPES[i];
            UiBounds circle = modal.raidCircle(i);
            float iconX = circle.x();
            float iconY = circle.y();
            float rcx = iconX + RAID_CIRCLE_SIZE / 2f;
            float rcy = iconY + RAID_CIRCLE_SIZE / 2f;
            boolean selected = modalSelectedRaids.contains(rt);

            if (selected) {
                canvas.fillCircle(rcx, rcy, RAID_CIRCLE_SIZE / 2f - 2, color(ACCENT_PRIMARY));
            }

            String assetKey = PartyListing.displayNameToAssetKey(rt);
            UiImage raidIcon = AssetManager.get(assetKey);
            if (raidIcon != null) {
                float imgInset = 4;
                drawImage(canvas, raidIcon, iconX + imgInset, iconY + imgInset, RAID_CIRCLE_SIZE - imgInset * 2,
                        RAID_CIRCLE_SIZE - imgInset * 2, selected ? 255 : 160);
            } else {
                drawText(canvas, fontName, RAID_LABEL_SIZE, selected ? color(TEXT_PRIMARY) : color(TEXT_MUTED), rcx,
                        rcy, rt, UiCanvas.HorizontalAlign.CENTER);
            }
        }

        drawText(canvas, fontName, MODAL_LABEL_SIZE, color(TEXT_MUTED), box.centerX(),
                modal.reservedLabelY(), "Reserved slots", UiCanvas.HorizontalAlign.CENTER);

        UiBounds field = modal.reservedField();
        boolean focused = reservedSlotsInput != null;
        UiKit.field(canvas, field, focused, field.contains(at));
        drawText(canvas, fontName, MODAL_LABEL_SIZE, color(TEXT_PRIMARY), field.centerX(), field.centerY(),
                focused ? reservedSlotsInput : String.valueOf(modalReservedSlots),
                UiCanvas.HorizontalAlign.CENTER);

        int limit = reservedSlotLimit(modalSelectedRaids, modalFor, party().getCurrentListing());
        drawSlotButton(canvas, at, modal.slotButton(false), false, modalReservedSlots > 0);
        drawSlotButton(canvas, at, modal.slotButton(true), true, modalReservedSlots < limit);

        drawText(canvas, fontName, MODAL_LABEL_SIZE, color(TEXT_MUTED), box.centerX(),
                modal.regionLabelY(), "Region", UiCanvas.HorizontalAlign.CENTER);
        for (int i = 0; i < PARTY_REGIONS.length; i++) {
            drawChoice(canvas, at, modal.region(i), PARTY_REGIONS[i].name(), modalSelectedRegion == PARTY_REGIONS[i]);
        }

        drawText(canvas, fontName, MODAL_LABEL_SIZE, color(TEXT_MUTED), box.centerX(),
                modal.joinPolicyLabelY(), "Who can join?", UiCanvas.HorizontalAlign.CENTER);
        for (int i = 0; i < JOIN_POLICIES.length; i++) {
            drawChoice(canvas, at, modal.joinPolicy(i), joinPolicyLabel(JOIN_POLICIES[i]),
                    modalJoinPolicy == JOIN_POLICIES[i]);
        }

        String createLabel = createLabel();
        UiBounds create = modal.createButton(modalActionButtonWidth(createLabel, fontName));
        drawPrimaryButton(canvas, at, create, createLabel);
    }

    private static void drawChoice(UiCanvas canvas, UiPointer pointer, UiBounds bounds, String label, boolean selected) {
        UiKit.action(canvas, bounds, label, bounds.contains(pointer), selected ? Tone.SELECTED : Tone.SECONDARY);
    }

    static UiBounds raidMenu(UiBounds trigger, float height) {
        float width = Math.min(166, trigger.right() - SIDEBAR_WIDTH);
        float top = trigger.bottom() + 5;
        float h = Math.min(FILTER_ROWS * DropdownMenu.ROW_HEIGHT, Math.max(14 * FILTER_ROWS, height - top - UiFrame.MARGIN));
        return new UiBounds(trigger.right() - width, Math.min(top, height - h), width, h);
    }

    private void renderRaidFilter(UiCanvas canvas, UiBounds menu) {
        float h = menu.height() / FILTER_ROWS;
        DropdownMenu.unfold(canvas, menu, () -> {
            for (int i = 0; i < FILTER_ROWS; i++) {
                float y = menu.y() + i * h;
                String name = i == 0 ? "All raids" : RAID_TYPES[i - 1];
                boolean checked = filter.checked(i);
                DropdownMenu.row(canvas, menu.x(), y, menu.width(), h,
                        UiKit.fit(name, menu.width() - 26, DropdownMenu.FONT_SIZE, false), checked,
                        DropdownMenu.contains(pointer.x(), pointer.y(), menu.x(), y, menu.width(), h));
                if (checked) UiKit.icon(canvas, UiKit.Icon.CHECK, menu.right() - 10, y + h / 2, 11, color(ACCENT_PRIMARY));
            }
        });
    }

    private UiImage getMemberClassIcon(PartyMember member) {
        return AssetManager.get(member.classIconKey());
    }

    private static boolean hasEasterEggMember(PartyListing party, String uuid) {
        if (SeqClient.easterEggsSetting == null || !SeqClient.easterEggsSetting.getValue() || party == null) {
            return false;
        }
        for (PartyMember member : party.members) {
            if (member != null && uuid.equalsIgnoreCase(member.playerUUID)) return true;
        }
        return false;
    }

    private List<String> getRenderedRaidTags(PartyListing party) {
        List<String> raidTags = party.getRaidTags();
        if (!hasEasterEggMember(party, LEA_UUID)) {
            return raidTags;
        }

        List<String> rendered = new ArrayList<>(raidTags.size());
        for (String raidTag : raidTags) {
            rendered.add(getRenderedRaidTag(raidTag));
        }
        return rendered;
    }

    private String getRenderedRaidTag(String raidTag) {
        return NEXUS_OF_LIGHT.equals(raidTag) ? NEXUS_OF_LEA : raidTag;
    }

    private String canonicalizeRaidTag(String raidTag) {
        return NEXUS_OF_LEA.equals(raidTag) ? NEXUS_OF_LIGHT : raidTag;
    }

    private String getPartyCardLabel(PartyListing party) {
        String label = party.activityLabel;
        if (!hasEasterEggMember(party, LEA_UUID)) {
            return label;
        }
        return label.replace(NEXUS_OF_LIGHT, NEXUS_OF_LEA);
    }

    private int indexOfCanonicalNexusOfLight(List<String> raidTags) {
        for (int i = 0; i < raidTags.size(); i++) {
            if (NEXUS_OF_LIGHT.equals(canonicalizeRaidTag(raidTags.get(i)))) {
                return i;
            }
        }
        return -1;
    }

    private static void drawText(
            UiCanvas canvas,
            String fontName,
            float fontSize,
            Color textColor,
            float x,
            float y,
            String text,
            UiCanvas.HorizontalAlign horizontalAlign) {
        drawText(
                canvas,
                fontName,
                fontSize,
                textColor,
                x,
                y,
                text,
                horizontalAlign,
                UiCanvas.VerticalAlign.MIDDLE);
    }

    private static void drawText(
            UiCanvas canvas,
            String fontName,
            float fontSize,
            Color textColor,
            float x,
            float y,
            String text,
            UiCanvas.HorizontalAlign horizontalAlign,
            UiCanvas.VerticalAlign verticalAlign) {
        canvas.drawText(
                text,
                x,
                y,
                new UiCanvas.TextStyle(fontName, fontSize, textColor, horizontalAlign, verticalAlign));
    }

    private static float textWidth(String text, String fontName, float fontSize) {
        return UiRenderer.measureText(text, fontName, fontSize).width();
    }

    private static void drawImage(
            UiCanvas canvas,
            UiImage asset,
            float x,
            float y,
            float width,
            float height,
            int alpha) {
        if (asset != null) {
            canvas.drawImage(asset, x, y, width, height, Math.max(0, Math.min(255, alpha)) / 255f);
        }
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(click, outsideScreen);

        UiPointer at = UiPointer.at(click);
        float screenWidth = MinecraftUiRenderer.screenWidth();
        float screenHeight = MinecraftUiRenderer.screenHeight();
        float panelX = SIDEBAR_WIDTH;
        float panelWidth = screenWidth - SIDEBAR_WIDTH;

        if (overlay == Overlay.FILTER) {
            UiBounds menu = raidMenu(drawnHeader.filterButton(), screenHeight);
            int index = DropdownMenu.optionAt(at.x(), at.y(), menu.x(), menu.y(), menu.width(),
                    menu.height() / FILTER_ROWS, FILTER_ROWS, 0);
            if (index < 0) {
                overlay = Overlay.NONE;
            } else {
                filter.toggle(index);
                measuredParties = null;
                scroll.reset();
            }
            return true;
        }
        if (overlay == Overlay.INVITE) {
            return handleInviteModalClick(at, inviteModal(panelX, panelWidth, screenHeight));
        }
        if (modalFor != null) {
            return handlePartyModalClick(partyDialog(panelX, panelWidth, screenHeight).local(at), new PartyModal(0, 0));
        }
        if (overlay == Overlay.MANAGE) {
            overlay = Overlay.NONE;
            UiBounds menu = managementMenu(drawnHeader, screenHeight);
            int index = DropdownMenu.optionAt(at.x(), at.y(), menu.x(), menu.y(), menu.width(),
                    menu.height() / Management.ACTIONS.size(), Management.ACTIONS.size(), 0);
            if (index >= 0) manage(Management.ACTIONS.get(index));
            return true;
        }
        if (overlay == Overlay.ROLE) {
            UiBounds roleDropdown = drawnHeader.roleDropdown();
            int index = DropdownMenu.optionAt(at.x(), at.y(), roleDropdown.x(), roleDropdown.y() + SEARCH_BAR_HEIGHT,
                    roleDropdown.width(), DropdownMenu.ROW_HEIGHT, ROLES.length, 0);
            overlay = Overlay.NONE;
            if (index >= 0) {
                selectedRole = ROLES[index].equals(selectedRole) ? null : ROLES[index];
                if (selectedRole != null) party().actions().setRole(selectedRole);
            }
            return true;
        }

        if (clickSidebar(at)) return true;

        HeaderControlsLayout headerLayout = drawnHeader(panelWidth);
        if (search.clickSearch(headerLayout.searchBar(), at, scroll::reset)) return true;

        if (party().isPartyLeader()) {
            Listing current = party().getCurrentListing();
            LeaderControls leader = LeaderControls.clicked(drawnLeaderControls, current, true);
            if (contains(headerLayout.manageButton(), at)) {
                if (leader != null) overlay = Overlay.MANAGE;
                return true;
            }
            if (contains(headerLayout.inviteButton(), at)) {
                if (leader != null) openInviteModal();
                return true;
            }
        } else if (contains(headerLayout.newPartyButton(), at)) {
            if (party().getJoinedPartyIndex() < 0) {
                openPartyModal(false);
            }
            return true;
        }

        if (headerLayout.roleDropdown().contains(at)) {
            overlay = Overlay.ROLE;
            return true;
        }

        if (headerLayout.filterButton().contains(at)) {
            overlay = Overlay.FILTER;
            return true;
        }

        float contentY = headerLayout.height() + 1;
        float contentHeight = screenHeight - contentY - PADDING;
        if (scroll.startDrag(at, scrollTrack(panelX, panelWidth, contentY, contentHeight).inset(-2, 0))) {
            return true;
        }

        if (at.x() < panelX || at.y() < contentY || at.y() > contentY + contentHeight)
            return super.mouseClicked(click, outsideScreen);

        for (MemberButton button : renderedMemberActionBounds) {
            if (button.bounds().contains(at)) {
                if (button.action() == MemberAction.PROMOTE) {
                    party().actions().promoteMemberById(button.listingId(), button.memberUuid());
                } else {
                    party().actions().kickMemberById(button.listingId(), button.memberUuid());
                }
                return true;
            }
        }

        for (JoinButton button : renderedJoinButtonBounds) {
            if (button.bounds().contains(at)) {
                if (button.leave()) {
                    party().actions().leavePartyById(button.listingId());
                } else {
                    party().actions().joinPartyById(button.listingId(), selectedRole);
                }
                return true;
            }
        }

        for (var card : renderedCards) {
            PartyListing listing = card.item();
            if (onHeader(card.bounds(), at)) {
                party().setExpanded(listing.id, !listing.expanded);
                return true;
            }
        }

        return super.mouseClicked(click, outsideScreen);
    }

    private static boolean contains(UiBounds bounds, UiPointer at) {
        return bounds != null && bounds.contains(at);
    }

    private void openPartyModal(boolean managing) {
        Listing current = party().getCurrentListing();
        PartyModalFor opened = PartyModalFor.of(current, party().isPartyLeader());
        if (opened == null || opened.updates() != managing) return;

        if (overlay == Overlay.INVITE) overlay = Overlay.NONE;
        modalFor = opened;
        modalSelectedRaids = raidTags(current);
        modalSelectedRegion = current == null || current.region() == null ? PartyRegion.NA : current.region();
        modalJoinPolicy = current == null ? PartyJoinPolicy.DEFAULT_CREATE_POLICY : current.resolvedJoinPolicy();
        modalReservedSlots = current == null ? 0 : current.reservedSlotCount();
        reservedSlotsInput = null;
    }

    private static Set<String> raidTags(Listing listing) {
        Set<String> raidTags = new LinkedHashSet<>();
        if (listing == null) {
            return raidTags;
        }

        for (Activity activity : listing.resolvedActivities()) {
            if (activity == null || activity.name() == null || activity.name().isBlank()) {
                continue;
            }
            raidTags.add(PartyListing.backendNameToDisplayName(activity.name().trim()));
        }

        return raidTags;
    }

    private static String joinPolicyLabel(PartyJoinPolicy joinPolicy) {
        return joinPolicy == PartyJoinPolicy.INVITE_ONLY ? "Invite only" : "Open";
    }

    private void openInviteModal() {
        overlay = Overlay.INVITE;
        inviteUsername = new TextField();
        inviteUsername.focus();
    }

    private static UiBounds inviteModal(float panelX, float panelWidth, float screenHeight) {
        return new UiBounds(panelX + (panelWidth - MODAL_WIDTH) / 2f, (screenHeight - MODAL_HEIGHT) / 2f,
                MODAL_WIDTH, MODAL_HEIGHT);
    }

    private static UiBounds inviteInput(UiBounds modal) {
        return new UiBounds(modal.x() + (MODAL_WIDTH - 180) / 2f, modal.y() + 64 + 12, 180, MODAL_DROPDOWN_H);
    }

    private static UiBounds inviteSendButton(UiBounds modal) {
        return new UiBounds(modal.x() + (MODAL_WIDTH - MODAL_BUTTON_W) / 2f, modal.y() + MODAL_HEIGHT - MODAL_BUTTON_H - 14,
                MODAL_BUTTON_W, MODAL_BUTTON_H);
    }

    private void renderInviteModal(
            UiCanvas canvas, String fontName, float panelX, float panelWidth, float screenHeight) {
        UiBounds modal = inviteModal(panelX, panelWidth, screenHeight);
        drawModalFrame(canvas, modal, "Invite Player", 22);
        drawText(canvas, fontName, MODAL_LABEL_SIZE, color(TEXT_MUTED), modal.centerX(), modal.y() + 64, "Username",
                UiCanvas.HorizontalAlign.CENTER);

        inviteUsername.draw(canvas, inviteInput(modal), MODAL_LABEL_SIZE, "Enter username", false);
        drawPrimaryButton(canvas, pointer, inviteSendButton(modal), "Send");
    }

    private boolean handleInviteModalClick(UiPointer at, UiBounds modal) {
        if (inviteInput(modal).contains(at)) {
            inviteUsername.focus();
        } else {
            inviteUsername.blur();
            if (!modal.contains(at)) overlay = Overlay.NONE;
            else if (inviteSendButton(modal).contains(at)) submitInviteFromModal();
        }
        return true;
    }

    private void submitInviteFromModal() {
        String username = inviteUsername.text().trim();
        if (username.isEmpty()) {
            showStatusBanner("Enter a username to invite.");
            return;
        }
        party().actions().createInvite(username);
        overlay = Overlay.NONE;
        inviteUsername.blur();
    }

    private boolean handlePartyModalClick(UiPointer at, PartyModal modal) {
        if (!modal.box().contains(at)) {
            modalFor = null;
            reservedSlotsInput = null;
            return true;
        }

        for (int i = 0; i < RAID_TYPES.length; i++) {
            String rt = RAID_TYPES[i];
            if (modal.raidCircle(i).contains(at)) {
                if (!modalSelectedRaids.remove(rt)) {
                    if ("Prelude to Annihilation".equals(rt)) modalSelectedRaids.clear();
                    else modalSelectedRaids.remove("Prelude to Annihilation");
                    modalSelectedRaids.add(rt);
                }
                setReservedSlots(modalReservedSlots);
                return true;
            }
        }

        boolean up = modal.slotButton(true).contains(at);
        if (up || modal.slotButton(false).contains(at)) {
            commitReservedSlotsInput();
            setReservedSlots(modalReservedSlots + (up ? 1 : -1));
            return true;
        }
        if (modal.reservedField().contains(at)) {
            reservedSlotsInput = String.valueOf(modalReservedSlots);
            return true;
        }
        commitReservedSlotsInput();

        for (int i = 0; i < PARTY_REGIONS.length; i++) {
            if (modal.region(i).contains(at)) {
                modalSelectedRegion = PARTY_REGIONS[i];
                return true;
            }
        }
        for (int i = 0; i < JOIN_POLICIES.length; i++) {
            if (modal.joinPolicy(i).contains(at)) {
                modalJoinPolicy = JOIN_POLICIES[i];
                return true;
            }
        }

        String createLabel = createLabel();
        if (modal.createButton(modalActionButtonWidth(createLabel, UiRenderer.FONT)).contains(at)) {
            submitPartyFromModal();
        }
        return true;
    }

    private void submitPartyFromModal() {
        if (PartyModalFor.still(modalFor, party().getCurrentListing(), party().isPartyLeader()) == null) {
            modalFor = null;
            showStatusBanner("Your party changed. Open Manage Party again.");
            return;
        }
        boolean updatingParty = modalFor.updates();
        Set<String> selectedRaids = raidsToSend(modalSelectedRaids, modalFor, party().getCurrentListing());
        if (selectedRaids.isEmpty()) {
            showStatusBanner(updatingParty
                    ? "No raid selected and no current raid could be reused."
                    : "Select at least one raid before creating a party.");
            return;
        }
        if (selectedRaids.contains("Prelude to Annihilation") && selectedRaids.size() > 1) {
            showStatusBanner("Anni cannot be selected alongside other raids.");
            return;
        }

        setReservedSlots(modalReservedSlots);
        List<String> activityNames = new ArrayList<>(selectedRaids);
        if (updatingParty) {
            party().actions().updateParty(modalFor.listingId(),
                    activityNames, selectedRole, modalReservedSlots, modalSelectedRegion, modalJoinPolicy);
        } else {
            party().actions().createParty(
                    activityNames, selectedRole, modalReservedSlots, modalSelectedRegion, modalJoinPolicy);
        }
        modalFor = null;
        scroll.reset();
    }

    private void commitReservedSlotsInput() {
        if (reservedSlotsInput == null) return;
        String input = reservedSlotsInput;
        reservedSlotsInput = null;
        if (!input.isEmpty()) setReservedSlots(Integer.parseInt(input));
    }

    static Set<String> raidsToSend(Set<String> picked, PartyModalFor modalFor, Listing current) {
        return picked.isEmpty() && modalFor != null && modalFor.updates() ? raidTags(current) : picked;
    }

    static int reservedSlotLimit(Set<String> picked, PartyModalFor modalFor, Listing current) {
        return raidsToSend(picked, modalFor, current).contains("Prelude to Annihilation") ? 9 : 3;
    }

    private void setReservedSlots(int count) {
        int limit = reservedSlotLimit(modalSelectedRaids, modalFor, party().getCurrentListing());
        modalReservedSlots = Math.max(0, Math.min(limit, count));
        if (reservedSlotsInput != null) reservedSlotsInput = String.valueOf(modalReservedSlots);
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent click) {
        scroll.release();
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        float screenHeight = MinecraftUiRenderer.screenHeight();
        float panelWidth = MinecraftUiRenderer.screenWidth() - SIDEBAR_WIDTH;
        float contentY = drawnHeader(panelWidth).height() + 1;
        UiBounds track = scrollTrack(SIDEBAR_WIDTH, panelWidth, contentY, screenHeight - contentY - PADDING);
        return scroll.drag(UiPointer.at(click), track) || super.mouseDragged(click, deltaX, deltaY);
    }

    private boolean hasModal() {
        return modalFor != null || overlay == Overlay.INVITE;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (modalFor == null && overlay == Overlay.NONE) {
            scroll.scrollBy(-(float) scrollY * SCROLL_SPEED);
        }
        return true;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent keyEvent) {
        int keyCode = keyEvent.key();
        if (keyCode == InputConstants.KEY_ESCAPE && overlay != Overlay.NONE) {
            if (overlay == Overlay.INVITE) inviteUsername.blur();
            overlay = Overlay.NONE;
            return true;
        }
        if (overlay == Overlay.FILTER) return true;
        if (overlay == Overlay.INVITE) {
            switch (keyCode) {
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> submitInviteFromModal();
                case InputConstants.KEY_BACKSPACE -> inviteUsername.backspace();
            }
            return true;
        }
        if (modalFor != null) {
            if (reservedSlotsInput != null) {
                switch (keyCode) {
                    case InputConstants.KEY_ESCAPE, InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> commitReservedSlotsInput();
                    case InputConstants.KEY_BACKSPACE -> {
                        if (!reservedSlotsInput.isEmpty()) {
                            reservedSlotsInput = reservedSlotsInput.substring(0, reservedSlotsInput.length() - 1);
                        }
                    }
                    case InputConstants.KEY_UP -> setReservedSlots(modalReservedSlots + 1);
                    case InputConstants.KEY_DOWN -> setReservedSlots(modalReservedSlots - 1);
                }
            } else if (keyCode == InputConstants.KEY_ESCAPE) {
                modalFor = null;
            }
            return true;
        }
        if (search.searchKey(keyEvent, scroll::reset)) {
            overlay = Overlay.NONE;
            return true;
        }
        return super.keyPressed(keyEvent);
    }

    @Override
    public boolean charTyped(@NotNull CharacterEvent characterEvent) {
        String typedText = TextInputHelper.getTypedText(characterEvent);
        if (overlay == Overlay.FILTER) return true;
        if (hasModal()) {
            if (typedText == null || typedText.length() != 1) return true;
            char ch = typedText.charAt(0);
            if (overlay == Overlay.INVITE) {
                if (TextInputFilters.isMinecraftUsernameCharacter(ch) && inviteUsername.text().length() < 16) {
                    inviteUsername.type(typedText);
                }
            } else if (reservedSlotsInput != null
                    && ch >= '0' && ch <= '9' && reservedSlotsInput.length() < 2) {
                reservedSlotsInput += typedText;
            }
            return true;
        }
        if (!search.focused()) return super.charTyped(characterEvent);
        if (search.type(typedText)) scroll.reset();
        return true;
    }
}
