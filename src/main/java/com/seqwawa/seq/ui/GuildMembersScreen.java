package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;
import static com.seqwawa.seq.utils.rendering.UiCanvas.HorizontalAlign.*;

import com.seqwawa.seq.client.Clocks;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.GuildPresenceManager;
import com.seqwawa.seq.managers.GuildRaidActivityTracker;
import com.seqwawa.seq.managers.PlayerHeadCache;
import com.seqwawa.seq.managers.RaidProfileStore;
import com.seqwawa.seq.model.GuildMemberPresence;
import com.seqwawa.seq.model.GuildMemberStats;
import com.seqwawa.seq.model.KnownGuildMember;
import com.seqwawa.seq.model.MemberFilter;
import com.seqwawa.seq.model.MemberSort;
import com.seqwawa.seq.model.PartyFinderSpot;
import com.seqwawa.seq.model.PremadeAvailability;
import com.seqwawa.seq.model.PremadeParty;
import com.seqwawa.seq.model.RaidCatalog;
import com.seqwawa.seq.model.RaidPerformance;
import com.seqwawa.seq.model.RaidTeamProfile;
import com.seqwawa.seq.model.RaidType;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.awt.Color;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;

public class GuildMembersScreen extends Screen {

    private static final float SIDEBAR_WIDTH = SequoiaSidebarNavigation.WIDTH;
    private static final float HEADER_HEIGHT = SequoiaUiStyle.HEADER_HEIGHT;
    private static final float HEADER_CONTROL_H = SequoiaUiStyle.HEADER_CONTROL_HEIGHT;
    private static final float HEADER_CONTROL_GAP = 6;
    private static final float TAB_STRIP_HEIGHT = 30;
    private static final float FILTER_BAR_HEIGHT = 30;
    private static final float COLUMN_HEADER_HEIGHT = 22;
    private static final float COLUMN_LABEL_GAP = 6;
    private static final float PADDING = SequoiaUiStyle.CONTENT_PADDING;
    private static final float ROW_HEIGHT = 34;
    private static final float ROW_SPACING = 3;
    private static final float SCROLLBAR_WIDTH = 4;
    private static final float SCROLL_SPEED = 14;

    private static final float COL_HEAD = 8;
    private static final float COL_NAME = 32;
    private static final float COL_WORLD = 172;
    private static final float COL_ONLINE = 220;
    private static final float COL_STATUS = 270;
    private static final float COL_EVIDENCE = 358;

    private static final float HEAD_SIZE = 18;

    private static final float ACTION_BUTTON_W = 54;
    private static final float ACTION_BUTTON_H = 20;
    private static final float ACTION_BUTTON_GAP = 5;
    private static final float ACTIONS_ZONE_W = 70;
    private static final float REFRESH_BUTTON_W = 64;
    private static final float PROFILE_BUTTON_W = 76;

    private static final float BUSY_CHIP_W = 62;
    private static final float BUSY_CHIP_H = 18;
    private static final float PF_CHIP_MAX_W = 80;
    private static final float CHIP_H = 14;
    private static final float CHIP_GAP = 4;
    private static final int MAX_VISIBLE_CHIPS = 3;

    private static final float FILTER_CHIP_H = HEADER_CONTROL_H;
    private static final float RAID_DROPDOWN_W = 96;
    private static final String MOD_TAG = "Mod";
    private static final String ALL_RAIDS = "All raids";
    private static final float FILTER_CHIP_GAP = 4;

    private static final float TAB_WIDTH = 92;
    private static final float FRIEND_BUTTON_W = 62;
    private static final float PREMADE_BUTTON_W = 72;
    private static final float NEW_PARTY_BUTTON_W = 88;

    private static final float MODAL_WIDTH = 580;
    private static final float MODAL_LEFT_SHARE = 0.45f;
    private static final float MODAL_TWO_COLUMN_MIN = 480;
    private static final float MODAL_COLUMN_GAP = 18;
    private static final float MODAL_SECTION_GAP = 12;
    private static final float MODAL_HEADER_H = 46;
    private static final float MEMBER_HEAD_SIZE = 32;
    private static final float SECTION_TITLE_H = 18;
    private static final float TILE_H = 32;
    private static final float TILE_GAP = 4;
    private static final float INFO_LINE_H = 16;
    private static final float RAID_LINE_H = 17;
    private static final float RAID_NAME_W = 40;
    private static final float RAID_COUNT_W = 44;
    private static final float FRIEND_TOGGLE_W = 104;
    private static final float PREMADE_MODAL_WIDTH = 470;
    private static final float PREMADE_SEAT_H = 22;
    private static final float MODAL_PADDING = 18;
    private static final float MODAL_HEAD_SIZE = 28;
    private static final float NOTE_INPUT_H = 22;

    private static final float TITLE_FONT_SIZE = 18;
    private static final float ROW_FONT_SIZE = 12;
    private static final float SMALL_FONT_SIZE = 10;
    private static final float TINY_FONT_SIZE = 9;

    private static final long STATUS_BANNER_DURATION_MS = 3500L;
    private static final float STATUS_BANNER_H = 24;
    private static final float STATUS_BANNER_MIN_W = 260;

    private final Screen parent;

    private boolean firstRunCheckPending;

    private boolean dataRequested;

    private UiPointer pointer = UiPointer.ORIGIN;
    private float uiHeight;
    private int searchCursorBlink;
    private final ScrollPane scroll = new ScrollPane();

    private Tab tab = Tab.MEMBERS;
    private MemberFilter filter = MemberFilter.none();
    private MemberSort sort = MemberSort.NAME;
    private boolean sortDescending;
    private boolean raidDropdownOpen;
    private String searchInput = "";
    private boolean searchFocused;

    private GuildMemberPresence selectedMember;
    private String noteInput = "";
    private boolean noteFocused;

    private PremadeParty selectedPremade;

    private final TimedBanner statusBanner = new TimedBanner(Clocks::monotonicMillis);

    private final List<ActionHitbox> actionHitboxes = new ArrayList<>();
    private final List<TabHitbox> tabHitboxes = new ArrayList<>();
    private final List<FriendHitbox> friendHitboxes = new ArrayList<>();
    private final List<PremadeHitbox> premadeHitboxes = new ArrayList<>();
    private final List<PartyFinderHitbox> partyFinderHitboxes = new ArrayList<>();
    private final List<SortHitbox> sortHitboxes = new ArrayList<>();
    private UiBounds premadeInviteBounds;
    private boolean premadeInviteEnabled;
    private UiBounds premadeEditBounds;
    private UiBounds newPartyBounds;
    private UiBounds friendToggleBounds;
    private UiBounds refreshButtonBounds;
    private UiBounds profileButtonBounds;
    private UiBounds raidDropdownBounds;
    private UiBounds aurasFilterBounds;
    private UiBounds freeFilterBounds;
    private UiBounds searchBounds;
    private UiBounds noteBounds;
    private UiBounds modalCloseBounds;
    private UiBounds modalBounds;
    private UiBounds listViewport;

    private List<GuildMemberPresence> onlineThisFrame = List.of();

    private List<GuildMemberPresence> visibleThisFrame = List.of();

    private PartyFinderSpot myPartyThisFrame;

    public GuildMembersScreen(Screen parent) {
        super(Component.literal(SequoiaSidebarNavigation.Destination.MEMBERS.label()));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        if (dataRequested) {
            return;
        }
        dataRequested = true;
        presence().refresh(false);
        profiles().refreshIfStale();
        presence().refreshPartyFinder();
        firstRunCheckPending = !profiles().hasLoadedProfiles();
    }

    @Override
    public void tick() {
        super.tick();
        if (!firstRunCheckPending || !profiles().hasLoadedProfiles()) {
            return;
        }
        firstRunCheckPending = false;
        if (profiles().needsSetup() && selectedMember == null && selectedPremade == null && SeqClient.mc.screen == this) {
            SeqClient.mc.setScreen(new RaidProfileSetupScreen(parent, true));
        }
    }

    private static GuildPresenceManager presence() {
        return GuildPresenceManager.getInstance();
    }

    private static RaidProfileStore profiles() {
        return RaidProfileStore.getInstance();
    }

    private static RaidCatalog catalog() {
        return profiles().catalog();
    }

    private RaidType filteredRaid() {
        return filter.raid(catalog());
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        pointer = UiPointer.at(mouseX, mouseY);
        actionHitboxes.clear();
        tabHitboxes.clear();
        friendHitboxes.clear();
        premadeHitboxes.clear();
        partyFinderHitboxes.clear();
        sortHitboxes.clear();

        UiRenderer.renderScreen(this, canvas -> {
            float screenWidth = canvas.metrics().width();
            float screenHeight = canvas.metrics().height();

            uiHeight = screenHeight;
            SequoiaUiStyle.drawPanelFrame(canvas, HEADER_HEIGHT);
            SequoiaSidebarNavigation.render(canvas, SequoiaSidebarNavigation.Destination.MEMBERS, pointer,
                    SequoiaSidebarNavigation.Foot.profileCard(screenHeight));

            float contentX = SIDEBAR_WIDTH + PADDING;
            float contentWidth = Math.max(0, screenWidth - contentX - PADDING);

            onlineThisFrame = presence().onlineMembers();
            visibleThisFrame = presence().membersForDisplay(onlineThisFrame, filter, sort, sortDescending);
            myPartyThisFrame = presence().myPartyFinderSpot();

            renderHeader(canvas, contentX, contentWidth);
            renderTabStrip(canvas, contentX, contentWidth);

            float contentY = HEADER_HEIGHT + TAB_STRIP_HEIGHT;
            if (tab == Tab.MEMBERS) {
                renderFilterBar(canvas, contentX, contentWidth, contentY);
                renderColumnHeader(canvas, contentX, contentWidth, contentY + FILTER_BAR_HEIGHT);
                contentY += FILTER_BAR_HEIGHT + COLUMN_HEADER_HEIGHT;
            } else if (tab == Tab.PREMADES) {
                renderPremadeBar(canvas, contentX, contentWidth, contentY);
                contentY += FILTER_BAR_HEIGHT;
            }
            float contentHeight = Math.max(0, screenHeight - contentY - PADDING);

            listViewport = new UiBounds(contentX, contentY, contentWidth, contentHeight);
            canvas.save();
            canvas.scissor(contentX, contentY, contentWidth, contentHeight);
            switch (tab) {
                case MEMBERS -> renderMembersTab(canvas, contentX, contentY, contentWidth, contentHeight);
                case FRIENDS -> renderFriendsTab(canvas, contentX, contentY, contentWidth, contentHeight);
                case PREMADES -> renderPremadesTab(canvas, contentX, contentY, contentWidth, contentHeight);
            }
            canvas.restore();

            scroll.draw(canvas, new UiBounds(contentX + contentWidth - SCROLLBAR_WIDTH, contentY,
                    SCROLLBAR_WIDTH, contentHeight));

            if (tab == Tab.MEMBERS) {
                renderRaidDropdown(canvas);
            }

            premadeInviteBounds = null;
            premadeEditBounds = null;
            premadeInviteEnabled = false;
            if (selectedMember != null) {
                renderDetailModal(canvas, screenWidth, screenHeight);
            } else if (selectedPremade != null) {
                noteBounds = null;
                renderPremadeModal(canvas, screenWidth, screenHeight);
            } else {
                modalBounds = null;
                modalCloseBounds = null;
                noteBounds = null;
            }

            renderStatusBanner(canvas, screenWidth, screenHeight);
        });
    }

    private void renderTabStrip(UiCanvas canvas, float x, float width) {
        float tabWidth = Math.min(TAB_WIDTH, width / Tab.values().length);
        float cursor = x;
        for (Tab candidate : Tab.values()) {
            UiBounds bounds = new UiBounds(cursor, HEADER_HEIGHT, tabWidth, TAB_STRIP_HEIGHT);
            boolean selected = tab == candidate;
            if (bounds.contains(pointer)) UiKit.surface(canvas, bounds.inset(1, 3), color(BACKGROUND_CONTENT_FOCUSED));
            UiKit.label(canvas, UiKit.fit(tabLabel(candidate), tabWidth - 8, 11, true),
                    bounds.centerX(), bounds.centerY(), 11, color(selected ? ACCENT_PRIMARY : TEXT_SECONDARY), CENTER, true);
            if (selected) canvas.fillRoundedRect(cursor + 6, bounds.bottom() - 3, tabWidth - 12, 2, 1, color(ACCENT_PRIMARY));
            tabHitboxes.add(new TabHitbox(bounds, candidate));
            cursor += tabWidth;
        }
        UiKit.label(canvas, UiKit.fit(headerSummary(), x + width - cursor - 12, SMALL_FONT_SIZE, false),
                x + width - 4, HEADER_HEIGHT + TAB_STRIP_HEIGHT / 2, SMALL_FONT_SIZE, color(TEXT_MUTED), RIGHT, false);
    }

    private String tabLabel(Tab candidate) {
        return switch (candidate) {
            case MEMBERS -> "All";
            case FRIENDS -> "Friends";
            case PREMADES -> {
                int count = profiles().premades().size();
                yield count == 0 ? "Premades" : "Premades " + count;
            }
        };
    }

    private void renderMembersTab(
            UiCanvas canvas, float contentX, float contentY, float contentWidth, float contentHeight) {
        List<GuildMemberPresence> members = visibleThisFrame;
        if (members.isEmpty()) {
            renderEmptyState(canvas);
            scroll.setMax(0);
            return;
        }

        String localWorld = presence().currentWorld();
        String localUsername = presence().localUsername();
        float cursorY = contentY - scroll.offset();
        for (GuildMemberPresence member : members) {
            renderMemberRow(canvas, contentX, cursorY, contentWidth, member, localWorld, localUsername);
            cursorY += ROW_HEIGHT + ROW_SPACING;
        }
        scroll.setMax(cursorY + scroll.offset() - contentY - contentHeight);
    }

    private void renderFriendsTab(
            UiCanvas canvas, float contentX, float contentY, float contentWidth, float contentHeight) {
        List<String> friends = profiles().friends();
        if (friends.isEmpty()) {
            drawEmptyState(canvas, UiKit.Icon.ADD_USER, "No friends yet", "Open a member in All and select Add friend.");
            scroll.setMax(0);
            return;
        }

        List<GuildMemberPresence> online = onlineThisFrame;
        float cursorY = contentY - scroll.offset();
        for (String friend : friends) {
            renderFriendRow(canvas, contentX, cursorY, contentWidth, friend, online);
            cursorY += ROW_HEIGHT + ROW_SPACING;
        }
        scroll.setMax(cursorY + scroll.offset() - contentY - contentHeight);
    }

    private void renderFriendRow(
            UiCanvas canvas,
            float x,
            float y,
            float width,
            String friend,
            List<GuildMemberPresence> onlineMembers) {
        GuildMemberPresence online = onlineMembers.stream()
                .filter(member -> member.username().equalsIgnoreCase(friend))
                .findFirst()
                .orElse(null);
        boolean isOnline = online != null;
        boolean busy = GuildRaidActivityTracker.isBusy(friend);
        boolean clickable = isRowVisible(y);
        drawRow(canvas, x, y, width);
        float centerY = y + ROW_HEIGHT / 2f;
        KnownGuildMember known = presence().knownMember(friend);
        String headUuid = online != null ? online.uuid() : known == null ? null : known.uuid();
        renderHead(canvas, x + COL_HEAD, centerY - HEAD_SIZE / 2, headUuid, isOnline ? 1f : 0.45f);
        float buttonWidth = Math.min(FRIEND_BUTTON_W, Math.max(42, (width - 152) / 3));
        float textEnd = width - 10 - (buttonWidth + ACTION_BUTTON_GAP) * 3;
        boolean compact = textEnd < COL_WORLD + 84;
        float nameRoom = (compact ? textEnd : COL_WORLD) - COL_NAME - 5;
        UiKit.label(canvas, UiKit.fit(friend, nameRoom, ROW_FONT_SIZE, true), x + COL_NAME,
                compact ? y + 10 : centerY, ROW_FONT_SIZE, color(isOnline ? TEXT_PRIMARY : TEXT_DISABLED), LEFT, true);
        String lastLogin = known == null ? null : known.lastLoginLabel(Instant.now());
        String where = isOnline ? (online.hasWorld() ? online.world() : "?") : "Offline";
        if (lastLogin != null) where += ", " + lastLogin;
        if (isOnline && busy) where = "Busy  ·  " + where;
        float whereX = compact ? COL_NAME : COL_WORLD;
        UiKit.label(canvas, UiKit.fit(where, textEnd - whereX, SMALL_FONT_SIZE, false),
                x + whereX, compact ? y + 24 : centerY, SMALL_FONT_SIZE,
                color(!isOnline ? TEXT_DISABLED : busy ? STATUS_DANGER_BORDER : TEXT_SECONDARY), LEFT, false);

        float buttonY = y + (ROW_HEIGHT - ACTION_BUTTON_H) / 2f;
        float cursorX = x + width - 10 - buttonWidth;

        UiBounds removeBounds = new UiBounds(cursorX, buttonY, buttonWidth, ACTION_BUTTON_H);
        renderButton(canvas, removeBounds, "Remove", UiKit.Tone.DANGER);
        if (clickable) {
            friendHitboxes.add(new FriendHitbox(removeBounds, FriendAction.REMOVE, friend));
        }
        cursorX -= buttonWidth + ACTION_BUTTON_GAP;

        UiBounds inviteBounds = new UiBounds(cursorX, buttonY, buttonWidth, ACTION_BUTTON_H);
        renderButton(canvas, inviteBounds, "Invite", isOnline ? UiKit.Tone.SECONDARY : UiKit.Tone.DISABLED);
        if (clickable && isOnline) {
            friendHitboxes.add(new FriendHitbox(inviteBounds, FriendAction.INVITE, friend));
        }
        cursorX -= buttonWidth + ACTION_BUTTON_GAP;

        UiBounds askBounds = new UiBounds(cursorX, buttonY, buttonWidth, ACTION_BUTTON_H);
        renderButton(canvas, askBounds, "Raid?", isOnline ? UiKit.Tone.SECONDARY : UiKit.Tone.DISABLED);
        if (clickable && isOnline) {
            friendHitboxes.add(new FriendHitbox(askBounds, FriendAction.ASK, friend));
        }
    }

    private void renderPremadeBar(
            UiCanvas canvas, float contentX, float contentWidth, float barY) {
        UiKit.label(canvas, UiKit.fit("Select a party to see who is available.", contentWidth - NEW_PARTY_BUTTON_W - 24,
                SMALL_FONT_SIZE, false), contentX + 8, barY + FILTER_BAR_HEIGHT / 2f, SMALL_FONT_SIZE,
                color(TEXT_MUTED), LEFT, false);

        newPartyBounds = new UiBounds(
                contentX + contentWidth - NEW_PARTY_BUTTON_W - 8,
                barY + (FILTER_BAR_HEIGHT - ACTION_BUTTON_H) / 2f,
                NEW_PARTY_BUTTON_W,
                ACTION_BUTTON_H);
        renderButton(canvas, newPartyBounds, "New party", UiKit.Tone.PRIMARY);
    }

    private void renderPremadesTab(
            UiCanvas canvas, float contentX, float contentY, float contentWidth, float contentHeight) {
        List<PremadeParty> parties = profiles().premades();
        if (parties.isEmpty()) {
            drawEmptyState(canvas, UiKit.Icon.TEAM, "No saved parties", "Select New party to build a group.");
            scroll.setMax(0);
            return;
        }

        List<GuildMemberPresence> online = onlineThisFrame;
        String localUsername = presence().localUsername();
        float cursorY = contentY - scroll.offset();
        for (PremadeParty party : parties) {
            PremadeAvailability availability =
                    PremadeAvailability.of(party, online, GuildRaidActivityTracker::isBusy, localUsername);
            renderPremadeRow(canvas, contentX, cursorY, contentWidth, party, availability);
            cursorY += ROW_HEIGHT + ROW_SPACING;
        }
        scroll.setMax(cursorY + scroll.offset() - contentY - contentHeight);
    }

    private void renderPremadeRow(
            UiCanvas canvas,
            float x,
            float y,
            float width,
            PremadeParty party,
            PremadeAvailability availability) {
        boolean clickable = isRowVisible(y);
        drawRow(canvas, x, y, width);
        float centerY = y + ROW_HEIGHT / 2f;
        float buttonsWidth = PREMADE_BUTTON_W * 2 + ACTION_BUTTON_GAP + 20;
        float textWidth = width - buttonsWidth;
        boolean compact = textWidth < COL_EVIDENCE;
        float nameWidth = compact ? textWidth - 10 : COL_WORLD - 16;
        UiKit.label(canvas, UiKit.fit(party.name(), nameWidth, ROW_FONT_SIZE, true), x + 10,
                compact ? y + 10 : centerY, ROW_FONT_SIZE, color(TEXT_PRIMARY), LEFT, true);
        Color availabilityColor = availability.everyoneFree()
                ? color(CONTROL_SUCCESS)
                : availability.onlineCount() == 0 ? color(TEXT_DISABLED) : color(TEXT_SECONDARY);
        UiKit.label(canvas, UiKit.fit(availability.summary(), compact ? nameWidth : COL_EVIDENCE - COL_WORLD - 8,
                SMALL_FONT_SIZE, false), x + (compact ? 10 : COL_WORLD), compact ? y + 24 : centerY,
                SMALL_FONT_SIZE, availabilityColor, LEFT, false);
        UiKit.label(canvas, UiKit.fit(party.summary(), textWidth - COL_EVIDENCE, SMALL_FONT_SIZE, false),
                x + COL_EVIDENCE, centerY, SMALL_FONT_SIZE, color(TEXT_MUTED), LEFT, false);

        float buttonY = y + (ROW_HEIGHT - ACTION_BUTTON_H) / 2f;
        float cursorX = x + width - 10 - PREMADE_BUTTON_W;

        UiBounds editBounds = new UiBounds(cursorX, buttonY, PREMADE_BUTTON_W, ACTION_BUTTON_H);
        renderButton(canvas, editBounds, "Edit", UiKit.Tone.SECONDARY);
        if (clickable) {
            premadeHitboxes.add(new PremadeHitbox(editBounds, PremadeAction.EDIT, party));
        }
        cursorX -= PREMADE_BUTTON_W + ACTION_BUTTON_GAP;

        int free = availability.freeToInvite().size();
        UiBounds inviteBounds = new UiBounds(cursorX, buttonY, PREMADE_BUTTON_W, ACTION_BUTTON_H);
        renderButton(canvas, inviteBounds, premadeInviteLabel(availability),
                free > 0 ? UiKit.Tone.SECONDARY : UiKit.Tone.DISABLED);
        if (clickable && free > 0) {
            premadeHitboxes.add(new PremadeHitbox(inviteBounds, PremadeAction.INVITE, party));
        }

        if (clickable) {
            UiBounds rowBounds = new UiBounds(x, y, width - buttonsWidth, ROW_HEIGHT);
            premadeHitboxes.add(new PremadeHitbox(rowBounds, PremadeAction.OPEN, party));
        }
    }

    private static String premadeInviteLabel(PremadeAvailability availability) {
        int free = availability.freeToInvite().size();
        if (free == 0) {
            return "Invite";
        }
        return availability.everyoneFree() ? "Invite all" : "Invite " + free;
    }

    private void invitePremade(PremadeParty party) {
        PremadeAvailability availability = PremadeAvailability.of(
                party, presence().onlineMembers(), GuildRaidActivityTracker::isBusy, presence().localUsername());
        List<String> free = availability.freeToInvite();
        if (free.isEmpty()) {
            showStatusBanner("Nobody in " + party.name() + " is free right now.");
            return;
        }
        GuildPresenceManager.InviteOutcome outcome = presence().inviteAllToParty(free);
        String leftOut = availability.leftOutSummary();
        String line = leftOut == null ? outcome.message() : outcome.message() + " " + capitalize(leftOut) + ".";
        showStatusBanner(line);
        if (outcome.sent()) {
            linkPartyFinder(line, null);
        }
    }

    private void linkPartyFinder(String inviteLine, RaidType raid) {
        presence().openPartyFinderListing(raid, result -> showStatusBanner(inviteLine + " " + result));
    }

    private static String capitalize(String text) {
        return text == null || text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private void renderPremadeModal(UiCanvas canvas, float screenWidth, float screenHeight) {
        PremadeParty party = profiles().premade(selectedPremade.name());
        if (party == null) {
            selectedPremade = null;
            modalBounds = null;
            modalCloseBounds = null;
            return;
        }
        selectedPremade = party;
        PremadeAvailability availability =
                PremadeAvailability.of(party, onlineThisFrame, GuildRaidActivityTracker::isBusy, presence().localUsername());

        float height = MODAL_PADDING * 2
                + MODAL_HEAD_SIZE
                + 10
                + PREMADE_SEAT_H * availability.size()
                + 12
                + ACTION_BUTTON_H;
        float width = Math.min(PREMADE_MODAL_WIDTH, screenWidth - 24);
        float x = (screenWidth - width) / 2f;
        float y = Math.max(12, (screenHeight - height) / 2f);
        modalBounds = new UiBounds(x, y, width, height);

        canvas.fillRect(0, 0, screenWidth, screenHeight, color(BACKGROUND_MODAL_OVERLAY));
        UiKit.surface(canvas, modalBounds, color(BACKGROUND_POPUP));

        float contentX = x + MODAL_PADDING;
        float contentWidth = width - MODAL_PADDING * 2;
        float cursorY = y + MODAL_PADDING;

        UiKit.label(canvas, UiKit.fit(party.name(), contentWidth - 24, TITLE_FONT_SIZE, true),
                contentX, cursorY + MODAL_HEAD_SIZE / 2f - 5, TITLE_FONT_SIZE, color(TEXT_PRIMARY), LEFT, true);
        UiKit.label(canvas, UiKit.fit(availability.summary(), contentWidth, SMALL_FONT_SIZE, false),
                contentX, cursorY + MODAL_HEAD_SIZE / 2f + 11, SMALL_FONT_SIZE,
                color(availability.everyoneFree() ? CONTROL_SUCCESS : TEXT_MUTED), LEFT, false);

        renderCloseButton(canvas);
        cursorY += MODAL_HEAD_SIZE + 10;

        Instant now = Instant.now();
        for (PremadeAvailability.Seat seat : availability.seats()) {
            cursorY = renderPremadeSeat(canvas, contentX, cursorY, contentWidth, seat, now);
        }

        cursorY += 12;
        int free = availability.freeToInvite().size();
        premadeInviteEnabled = free > 0;
        premadeInviteBounds = new UiBounds(contentX, cursorY, 110, ACTION_BUTTON_H);
        renderButton(canvas, premadeInviteBounds,
                free == 0 ? "Nobody free" : availability.everyoneFree() ? "Invite all" : "Invite the " + free + " free",
                free > 0 ? UiKit.Tone.PRIMARY : UiKit.Tone.DISABLED);
        premadeEditBounds = new UiBounds(contentX + 110 + ACTION_BUTTON_GAP, cursorY,
                PREMADE_BUTTON_W, ACTION_BUTTON_H);
        renderButton(canvas, premadeEditBounds, "Edit", UiKit.Tone.SECONDARY);
    }

    private float renderPremadeSeat(
            UiCanvas canvas,
            float x,
            float y,
            float width,
            PremadeAvailability.Seat seat,
            Instant now) {
        float centerY = y + PREMADE_SEAT_H / 2f;
        boolean offline = seat.state() == PremadeAvailability.State.OFFLINE;
        boolean busy = seat.state() == PremadeAvailability.State.BUSY;
        KnownGuildMember known = presence().knownMember(seat.username());
        String uuid = seat.presence() != null ? seat.presence().uuid() : known == null ? null : known.uuid();
        renderHead(canvas, x, y + (PREMADE_SEAT_H - HEAD_SIZE) / 2f, uuid, offline ? 0.45f : 1f);

        float textX = x + HEAD_SIZE + 8;
        float nameRoom = (width - HEAD_SIZE - 8) * 0.55f;
        String name = seat.self() ? seat.username() + " (you)" : seat.username();
        UiKit.label(canvas, UiKit.fit(name, nameRoom, ROW_FONT_SIZE, true), textX, centerY, ROW_FONT_SIZE,
                color(seat.self() ? ACCENT_PRIMARY : offline ? TEXT_DISABLED : TEXT_PRIMARY), LEFT, true);

        String state;
        Color stateColor;
        if (busy) {
            state = "busy " + formatCountdown(GuildRaidActivityTracker.busyRemainingMillis(seat.username()));
            stateColor = color(STATUS_DANGER_BORDER);
        } else if (offline) {
            String lastLogin = known == null ? null : known.lastLoginLabel(now);
            state = lastLogin == null ? "offline" : "offline, " + lastLogin;
            stateColor = color(TEXT_DISABLED);
        } else {
            GuildMemberPresence presence = seat.presence();
            state = presence != null && presence.hasWorld() ? "free on " + presence.world() : "free";
            stateColor = color(CONTROL_SUCCESS);
        }
        float stateRoom = x + width - textX - nameRoom - 6;
        UiKit.label(canvas, UiKit.fit(state, stateRoom, SMALL_FONT_SIZE, false),
                x + width, centerY, SMALL_FONT_SIZE, stateColor, RIGHT, false);
        return y + PREMADE_SEAT_H;
    }

    static String fitToWidth(String text, String fontName, float fontSize, float maxWidth) {
        return text == null ? "" : UiKit.fit(text, maxWidth, fontSize, UiRenderer.BOLD.equals(fontName));
    }

    static String fitTail(String text, String fontName, float fontSize, float maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        if (textWidth(text, fontName, fontSize) <= maxWidth) {
            return text;
        }
        String trimmed = text;
        while (!trimmed.isEmpty() && textWidth("..." + trimmed, fontName, fontSize) > maxWidth) {
            trimmed = trimmed.substring(1);
        }
        return trimmed.isEmpty() ? "" : "..." + trimmed;
    }

    private void renderHeader(UiCanvas canvas, float x, float width) {
        String title = SequoiaSidebarNavigation.Destination.MEMBERS.label();
        float titleWidth = textWidth(title, UiRenderer.BOLD, 17) + 36;
        float actionsWidth = PROFILE_BUTTON_W + REFRESH_BUTTON_W + HEADER_CONTROL_GAP * 2;
        boolean showTitle = width >= titleWidth + actionsWidth + 76;
        if (showTitle) {
            UiKit.icon(canvas, UiKit.Icon.MEMBERS, x + 9, HEADER_HEIGHT / 2, 17, color(ACCENT_PRIMARY));
            UiKit.label(canvas, title, x + 24, HEADER_HEIGHT / 2, 17, color(TEXT_PRIMARY), LEFT, true);
        }
        float controlY = (HEADER_HEIGHT - HEADER_CONTROL_H) / 2f;
        float searchWidth = SequoiaUiStyle.searchWidth(width - actionsWidth - (showTitle ? titleWidth : 0));
        float right = x + width;
        refreshButtonBounds = new UiBounds(right - REFRESH_BUTTON_W, controlY, REFRESH_BUTTON_W, HEADER_CONTROL_H);
        profileButtonBounds = new UiBounds(refreshButtonBounds.x() - HEADER_CONTROL_GAP - PROFILE_BUTTON_W,
                controlY, PROFILE_BUTTON_W, HEADER_CONTROL_H);
        renderSearchBox(canvas, profileButtonBounds.x() - HEADER_CONTROL_GAP - searchWidth, controlY, searchWidth);
        renderButton(canvas, profileButtonBounds, "My profile", UiKit.Tone.SECONDARY);
        boolean refreshing = presence().isRefreshing();
        renderButton(canvas, refreshButtonBounds, refreshing ? "Refreshing" : "Refresh",
                !refreshing && presence().canRefresh() ? UiKit.Tone.PRIMARY : UiKit.Tone.DISABLED);
    }

    private void renderSearchBox(UiCanvas canvas, float x, float y, float width) {
        searchBounds = new UiBounds(x, y, width, HEADER_CONTROL_H);
        if (width <= 0) return;
        UiKit.field(canvas, searchBounds, searchFocused, searchBounds.contains(pointer));
        UiKit.icon(canvas, UiKit.Icon.SEARCH, x + 11, searchBounds.centerY(), 12, color(TEXT_MUTED));
        boolean empty = searchInput.isEmpty();
        String shown = empty ? UiKit.fit("Search", width - 26, 11, false)
                : fitTail(searchInput, UiRenderer.FONT, 11, width - 26);
        UiKit.label(canvas, shown, x + 21, searchBounds.centerY(), 11, color(empty ? TEXT_MUTED : TEXT_PRIMARY), LEFT, false);
        searchCursorBlink++;
        if (searchFocused && (searchCursorBlink / 20) % 2 == 0) {
            float typed = empty ? 0 : textWidth(shown, UiRenderer.FONT, 11);
            canvas.fillRect(Math.min(x + 21 + typed, searchBounds.right() - 1), y + 4, 1, HEADER_CONTROL_H - 8,
                    color(TEXT_PRIMARY));
        }
    }

    private String headerSummary() {
        String error = presence().lastError();
        if (error != null && !error.isBlank()) {
            return error;
        }
        List<GuildMemberPresence> all = onlineThisFrame;
        if (all.isEmpty()) {
            return presence().hasLoaded() ? "nobody online" : "loading";
        }
        int shown = visibleThisFrame.size();
        long busy = all.stream()
                .filter(member -> GuildRaidActivityTracker.isBusy(member.username()))
                .count();
        String base = filter.isActive() ? shown + " of " + all.size() + " online" : all.size() + " online";
        if (busy > 0) {
            base += ", " + busy + " busy";
        }
        return myPartyThisFrame == null ? base : base + ", in " + myPartyThisFrame.label();
    }

    private void renderFilterBar(UiCanvas canvas, float contentX, float contentWidth, float barY) {
        UiKit.surface(canvas, new UiBounds(contentX, barY, contentWidth, FILTER_BAR_HEIGHT), color(BACKGROUND_CONTENT));

        float chipY = barY + (FILTER_BAR_HEIGHT - FILTER_CHIP_H) / 2f;
        float cursorX = contentX + 8;

        RaidType filtered = filteredRaid();
        raidDropdownBounds = new UiBounds(cursorX, chipY, RAID_DROPDOWN_W, FILTER_CHIP_H);
        DropdownMenu.trigger(
                canvas,
                raidDropdownBounds.x(),
                raidDropdownBounds.y(),
                raidDropdownBounds.width(),
                raidDropdownBounds.height(),
                filtered == null ? ALL_RAIDS : filtered.shortName(),
                raidDropdownOpen,
                true,
                pointer.x(),
                pointer.y());
        cursorX += RAID_DROPDOWN_W + 8;
        aurasFilterBounds = new UiBounds(cursorX, chipY, 52, FILTER_CHIP_H);
        renderToggleChip(canvas, aurasFilterBounds, "Auras", filter.aurasOnly());
        cursorX += 52 + FILTER_CHIP_GAP;

        freeFilterBounds = new UiBounds(cursorX, chipY, 46, FILTER_CHIP_H);
        renderToggleChip(canvas, freeFilterBounds, "Free", filter.availableOnly());
    }

    private List<String> raidDropdownLabels() {
        List<String> labels = new ArrayList<>();
        labels.add(ALL_RAIDS);
        catalog().raids().forEach(raid -> labels.add(raid.shortName()));
        return labels;
    }

    private void renderRaidDropdown(UiCanvas canvas) {
        if (!raidDropdownOpen || raidDropdownBounds == null) {
            return;
        }
        List<String> labels = raidDropdownLabels();
        RaidType filtered = filteredRaid();
        String selected = filtered == null ? ALL_RAIDS : filtered.shortName();
        DropdownMenu.list(
                canvas,
                raidDropdownBounds.x(),
                raidDropdownBounds.y() + raidDropdownBounds.height(),
                raidDropdownBounds.width(),
                DropdownMenu.ROW_HEIGHT,
                labels,
                index -> labels.get(index).equals(selected),
                0,
                labels.size(),
                pointer.x(),
                pointer.y());
    }

    private Integer raidDropdownRowAt(float mx, float my) {
        if (!raidDropdownOpen || raidDropdownBounds == null) {
            return null;
        }
        float listY = raidDropdownBounds.y() + raidDropdownBounds.height();
        int rows = raidDropdownLabels().size();
        if (mx < raidDropdownBounds.x() || mx > raidDropdownBounds.x() + raidDropdownBounds.width()) {
            return null;
        }
        if (my < listY || my >= listY + rows * DropdownMenu.ROW_HEIGHT) {
            return null;
        }
        return (int) ((my - listY) / DropdownMenu.ROW_HEIGHT);
    }

    private void renderToggleChip(UiCanvas canvas, UiBounds bounds, String label, boolean active) {
        renderButton(canvas, bounds, label, active ? UiKit.Tone.PRIMARY : UiKit.Tone.SECONDARY);
    }

    private void renderColumnHeader(UiCanvas canvas, float x, float width, float y) {
        boolean compact = compactRoster(width);
        float world = compact ? 90 : COL_WORLD;
        float online = compact ? 146 : COL_ONLINE;
        float status = compact ? 202 : COL_STATUS;
        sortLabel(canvas, x + COL_NAME, y, "Member", world - COL_NAME, MemberSort.NAME);
        sortLabel(canvas, x + world, y, "World", online - world, MemberSort.WORLD);
        sortLabel(canvas, x + online, y, "Online", status - online, MemberSort.ONLINE_SINCE);
        if (compact) return;
        float center = y + COLUMN_HEADER_HEIGHT / 2;
        UiKit.label(canvas, "Status", x + COL_STATUS, center, TINY_FONT_SIZE, color(TEXT_MUTED), LEFT, true);
        String label = filter.hasRaid() ? "Ready for " + shortRaidName() : "Builds";
        UiKit.label(canvas, UiKit.fit(label, width - ACTIONS_ZONE_W - COL_EVIDENCE, TINY_FONT_SIZE, true),
                x + COL_EVIDENCE, center, TINY_FONT_SIZE, color(TEXT_MUTED), LEFT, true);
    }

    private void sortLabel(UiCanvas canvas, float x, float y, String label, float width, MemberSort key) {
        boolean active = sort == key;
        UiBounds bounds = new UiBounds(x - 4, y, width, COLUMN_HEADER_HEIGHT);
        boolean hovered = bounds.contains(pointer);
        if (hovered) UiKit.surface(canvas, bounds.inset(1, 1), color(BACKGROUND_CONTENT));
        Color ink = color(active ? ACCENT_PRIMARY : hovered ? TEXT_PRIMARY : TEXT_MUTED);
        UiKit.label(canvas, label, x, bounds.centerY(), TINY_FONT_SIZE, ink, LEFT, true);
        if (active) UiKit.icon(canvas, sortDescending ? UiKit.Icon.DOWN : UiKit.Icon.UP, bounds.right() - 6, bounds.centerY(), 10, ink);
        sortHitboxes.add(new SortHitbox(bounds, key));
    }

    private void renderEmptyState(UiCanvas canvas) {
        if (presence().isRefreshing() || !presence().hasLoaded()) {
            drawEmptyState(canvas, UiKit.Icon.MEMBERS, "Loading guild members…", "");
        } else if (presence().lastError() != null && !presence().lastError().isBlank()) {
            drawEmptyState(canvas, UiKit.Icon.MEMBERS, "Roster unavailable", presence().lastError());
        } else if (filter.isActive()) {
            drawEmptyState(canvas, UiKit.Icon.SEARCH, "No matching members", "Try changing the search or filters.");
        } else {
            drawEmptyState(canvas, UiKit.Icon.MEMBERS, "No guild members online", "");
        }
    }

    private void drawEmptyState(UiCanvas canvas, UiKit.Icon icon, String title, String hint) {
        float width = listViewport.width() - 16;
        float x = listViewport.centerX();
        float y = listViewport.centerY();
        UiKit.surface(canvas, listViewport, color(BACKGROUND_CONTENT));
        if (listViewport.height() >= 78) UiKit.icon(canvas, icon, x, y - 22, 20, color(ACCENT_PRIMARY));
        UiKit.label(canvas, UiKit.fit(title, width, 13, true), x, y, 13, color(TEXT_PRIMARY), CENTER, true);
        UiKit.label(canvas, UiKit.fit(hint, width, 11, false), x, y + 18, 11, color(TEXT_MUTED), CENTER, false);
    }

    private void drawRow(UiCanvas canvas, float x, float y, float width) {
        UiBounds row = new UiBounds(x, y, width - SCROLLBAR_WIDTH - 2, ROW_HEIGHT);
        boolean hovered = row.contains(pointer) && listViewport.contains(pointer);
        UiKit.surface(canvas, row, color(hovered ? BACKGROUND_CONTENT_FOCUSED : BACKGROUND_CONTENT));
    }

    private static boolean compactRoster(float width) {
        return width < COL_EVIDENCE + ACTIONS_ZONE_W;
    }

    private void renderMemberRow(
            UiCanvas canvas,
            float x,
            float y,
            float width,
            GuildMemberPresence member,
            String localWorld,
            String localUsername) {

        boolean isLocalPlayer = localUsername != null && localUsername.equalsIgnoreCase(member.username());
        boolean onLocalWorld = member.hasWorld()
                && localWorld != null
                && member.world().equalsIgnoreCase(localWorld.trim());
        drawRow(canvas, x, y, width);
        RaidTeamProfile profile = profiles().profileFor(member);
        long busyRemainingMs = GuildRaidActivityTracker.busyRemainingMillis(member.username());
        boolean busy = busyRemainingMs > 0L;
        boolean clickable = isRowVisible(y);
        float centerY = y + ROW_HEIGHT / 2f;

        renderHead(canvas, x + COL_HEAD, y + (ROW_HEIGHT - HEAD_SIZE) / 2f, member.uuid(), 1f);

        boolean compact = compactRoster(width);
        float statusX = x + (compact ? width - ACTIONS_ZONE_W - PF_CHIP_MAX_W : COL_STATUS);
        float nameX = x + COL_NAME;
        float nameY = compact ? y + 10 : centerY;
        float tagLimit = (compact ? statusX : x + COL_WORLD) - COLUMN_LABEL_GAP;
        String name = UiKit.fit(member.username(), tagLimit - nameX, ROW_FONT_SIZE, true);
        UiKit.label(canvas, name, nameX, nameY, ROW_FONT_SIZE,
                color(isLocalPlayer ? ACCENT_PRIMARY : TEXT_PRIMARY), LEFT, true);
        float afterName = nameX + textWidth(name, UiRenderer.BOLD, ROW_FONT_SIZE) + 6;
        float modWidth = textWidth(MOD_TAG, UiRenderer.FONT, TINY_FONT_SIZE);
        if (member.sequoiaConnected() && afterName + modWidth <= tagLimit) {
            UiKit.label(canvas, MOD_TAG, afterName, nameY, TINY_FONT_SIZE, color(ACCENT_PRIMARY), LEFT, false);
            afterName += modWidth + 6;
        }
        if (profile.canBringAuras() && afterName + textWidth("Auras", UiRenderer.FONT, TINY_FONT_SIZE) <= tagLimit) {
            UiKit.label(canvas, "Auras", afterName, nameY, TINY_FONT_SIZE, color(CONTROL_SUCCESS), LEFT, false);
        }

        String onlineFor = KnownGuildMember.formatElapsedShort(presence().lastLogin(member), Instant.now());
        float worldX = compact ? nameX : x + COL_WORLD;
        float onlineX = compact ? nameX + 40 : x + COL_ONLINE;
        float metaY = compact ? y + 24 : centerY;
        String world = member.hasWorld() ? member.world() : "?";
        UiKit.label(canvas, UiKit.fit(world, onlineX - worldX - 4, SMALL_FONT_SIZE, false), worldX, metaY,
                SMALL_FONT_SIZE, color(onLocalWorld ? CONTROL_SUCCESS : TEXT_SECONDARY), LEFT, false);
        UiKit.label(canvas, UiKit.fit(onlineFor == null ? "?" : onlineFor, statusX - onlineX - 4, SMALL_FONT_SIZE, false),
                onlineX, metaY, SMALL_FONT_SIZE, color(onlineFor == null ? TEXT_DISABLED : TEXT_SECONDARY), LEFT, false);
        if (!compact) {
            renderEvidence(canvas, x + COL_EVIDENCE, centerY, profile, width - ACTIONS_ZONE_W - COL_EVIDENCE);
        }

        PartyFinderSpot spot = presence().partyFinderSpotFor(member);
        if (spot != null) {
            renderPartyFinderChip(canvas, statusX, y, spot, isLocalPlayer, clickable);
        } else {
            UiBounds badge = new UiBounds(statusX, centerY - BUSY_CHIP_H / 2, BUSY_CHIP_W, BUSY_CHIP_H);
            UiKit.surface(canvas, badge, color(busy ? STATUS_DANGER_BACKGROUND : STATUS_SUCCESS_BACKGROUND));
            String status = busy ? "Busy " + formatCountdown(busyRemainingMs) : "Free";
            UiKit.label(canvas, status, badge.centerX(), centerY, TINY_FONT_SIZE,
                    color(busy ? STATUS_DANGER_BORDER : STATUS_SUCCESS_BORDER), CENTER, true);
        }

        float buttonY = y + (ROW_HEIGHT - ACTION_BUTTON_H) / 2f;
        UiBounds inviteBounds = new UiBounds(x + width - 10 - ACTION_BUTTON_W, buttonY,
                ACTION_BUTTON_W, ACTION_BUTTON_H);
        renderButton(canvas, inviteBounds, "Invite", isLocalPlayer ? UiKit.Tone.DISABLED : UiKit.Tone.SECONDARY);
        if (clickable && !isLocalPlayer) {
            actionHitboxes.add(new ActionHitbox(inviteBounds, ActionType.INVITE, member));
        }

        if (clickable) {
            UiBounds rowBounds = new UiBounds(x, y, width - ACTIONS_ZONE_W, ROW_HEIGHT);
            actionHitboxes.add(new ActionHitbox(rowBounds, ActionType.OPEN_PROFILE, member));
        }
    }

    private void renderPartyFinderChip(
            UiCanvas canvas,
            float chipX,
            float rowY,
            PartyFinderSpot spot,
            boolean isLocalPlayer,
            boolean clickable) {
        String label = spot.label();
        float chipW = Math.min(PF_CHIP_MAX_W,
                Math.max(BUSY_CHIP_W, textWidth(label, UiRenderer.BOLD, SMALL_FONT_SIZE) + 12));
        float chipY = rowY + (ROW_HEIGHT - BUSY_CHIP_H) / 2f;
        UiBounds bounds = new UiBounds(chipX, chipY, chipW, BUSY_CHIP_H);

        boolean mine = myPartyThisFrame != null && myPartyThisFrame.listingId() == spot.listingId();
        boolean joinable = spot.isJoinable() && !isLocalPlayer && !presence().isInPartyFinderListing();
        boolean hovered = bounds.contains(pointer.x(), pointer.y()) && (joinable || mine);
        boolean full = spot.isFull();
        Color fill = mine
                ? color(ACCENT_PRIMARY)
                : full
                        ? color(STATUS_DANGER_BACKGROUND)
                        : hovered ? color(CONTROL_WARNING) : color(STATUS_WARNING_BACKGROUND);
        String shown = label;
        if (mine && hovered) {
            shown = "Your party";
        } else if (hovered) {
            shown = "Join " + spot.occupiedSlots() + "/" + spot.maxSize();
        }
        UiKit.surface(canvas, bounds, fill);
        UiKit.label(canvas, UiKit.fit(shown, bounds.width() - 6, SMALL_FONT_SIZE, true), bounds.centerX(),
                bounds.centerY(), SMALL_FONT_SIZE, UiKit.contrast(fill), CENTER, true);
        if (joinable && clickable) {
            partyFinderHitboxes.add(new PartyFinderHitbox(bounds, spot));
        }
    }

    private void renderHead(UiCanvas canvas, float x, float y, String uuid, float alpha) {
        UiImage head = PlayerHeadCache.headFor(uuid);
        if (head != null) {
            canvas.drawImage(head, x, y, HEAD_SIZE, HEAD_SIZE, alpha);
        } else {
            canvas.fillRect(x, y, HEAD_SIZE, HEAD_SIZE, color(CONTROL_INPUT));
        }
    }

    private void renderEvidence(UiCanvas canvas, float x, float centerY,
            RaidTeamProfile profile, float maxWidth) {
        if (maxWidth <= 0) return;
        String message = "No profile yet";
        if (profile.isComplete()) {
            RaidType filtered = filteredRaid();
            Set<String> shown = filtered == null ? profile.buildKeys() : filtered.matchingBuildKeys(profile.buildKeys());
            if (!shown.isEmpty()) {
                renderChips(canvas, x, centerY, shown, maxWidth, MAX_VISIBLE_CHIPS);
                return;
            }
            message = filtered == null ? "No builds yet" : "None for " + filtered.shortName();
        }
        UiKit.label(canvas, UiKit.fit(message, maxWidth, SMALL_FONT_SIZE, false),
                x, centerY, SMALL_FONT_SIZE, color(TEXT_DISABLED), LEFT, false);
    }

    private void renderChips(UiCanvas canvas, float x, float centerY, Set<String> builds,
            float maxWidth, int maxChips) {
        float cursorX = x;
        int drawn = 0;
        RaidCatalog catalog = catalog();
        for (String buildKey : catalog.orderKeys(builds)) {
            String label = catalog.labelFor(buildKey);
            float room = x + maxWidth - cursorX;
            float width = textWidth(label, UiRenderer.FONT, TINY_FONT_SIZE) + 12;
            if (drawn == maxChips || width > room) {
                String remaining = "+" + (builds.size() - drawn);
                UiKit.label(canvas, UiKit.fit(remaining, room, SMALL_FONT_SIZE, false), cursorX, centerY,
                        SMALL_FONT_SIZE, color(TEXT_MUTED), LEFT, false);
                break;
            }
            UiBounds chip = new UiBounds(cursorX, centerY - CHIP_H / 2, width, CHIP_H);
            UiKit.surface(canvas, chip, color(ACCENT_PRIMARY_DARK));
            UiKit.label(canvas, label, chip.centerX(), centerY, TINY_FONT_SIZE, color(ACCENT_PRIMARY_HOVER), CENTER, false);
            cursorX = chip.right() + CHIP_GAP;
            drawn++;
        }
    }

    private record StatTile(String value, String label) {}

    private void renderDetailModal(UiCanvas canvas, float screenWidth, float screenHeight) {
        GuildMemberPresence member = selectedMember;
        RaidTeamProfile profile = profiles().profileFor(member);
        List<RaidType> raids = catalog().raids();
        String localUsername = presence().localUsername();
        boolean self = localUsername != null && localUsername.equalsIgnoreCase(member.username());

        float width = Math.min(MODAL_WIDTH, screenWidth - 24);
        float innerWidth = width - MODAL_PADDING * 2;
        boolean twoColumns = innerWidth >= MODAL_TWO_COLUMN_MIN;
        float leftWidth = twoColumns ? (innerWidth - MODAL_COLUMN_GAP) * MODAL_LEFT_SHARE : innerWidth;
        float rightWidth = twoColumns ? innerWidth - MODAL_COLUMN_GAP - leftWidth : innerWidth;

        float statsHeight = (SECTION_TITLE_H + TILE_H) * 2 + MODAL_SECTION_GAP;
        float raidHeight = SECTION_TITLE_H
                + INFO_LINE_H * 2
                + MODAL_SECTION_GAP
                + SECTION_TITLE_H
                + RAID_LINE_H * Math.max(1, raids.size());
        float bodyHeight =
                twoColumns ? Math.max(statsHeight, raidHeight) : statsHeight + MODAL_SECTION_GAP + raidHeight;
        float height = MODAL_PADDING
                + MODAL_HEADER_H
                + MODAL_SECTION_GAP
                + bodyHeight
                + MODAL_SECTION_GAP
                + SECTION_TITLE_H
                + NOTE_INPUT_H
                + MODAL_PADDING;

        float x = (screenWidth - width) / 2f;
        float y = Math.max(12, (screenHeight - height) / 2f);
        modalBounds = new UiBounds(x, y, width, height);

        canvas.fillRect(0, 0, screenWidth, screenHeight, color(BACKGROUND_MODAL_OVERLAY));
        UiKit.surface(canvas, modalBounds, color(BACKGROUND_POPUP));

        float contentX = x + MODAL_PADDING;
        float cursorY = y + MODAL_PADDING;
        renderModalHeader(canvas, contentX, cursorY, innerWidth, member, profile);

        renderCloseButton(canvas);
        cursorY += MODAL_HEADER_H + MODAL_SECTION_GAP;

        float rightX = twoColumns ? contentX + leftWidth + MODAL_COLUMN_GAP : contentX;
        float rightY = twoColumns ? cursorY : cursorY + statsHeight + MODAL_SECTION_GAP;
        renderStatsColumn(canvas, contentX, cursorY, leftWidth, member.stats());
        renderRaidColumn(canvas, rightX, rightY, rightWidth, member, profile, raids);

        cursorY += bodyHeight + MODAL_SECTION_GAP;
        renderNoteRow(canvas, contentX, cursorY, innerWidth, member, self);
    }

    private void renderModalHeader(
            UiCanvas canvas,
            float x,
            float y,
            float width,
            GuildMemberPresence member,
            RaidTeamProfile profile) {
        UiImage head = PlayerHeadCache.headFor(member.uuid());
        if (head != null) {
            canvas.drawImage(head, x, y, MEMBER_HEAD_SIZE, MEMBER_HEAD_SIZE, 1f);
        } else {
            canvas.fillRect(x, y, MEMBER_HEAD_SIZE, MEMBER_HEAD_SIZE, color(CONTROL_INPUT));
        }

        float textX = x + MEMBER_HEAD_SIZE + 12;
        float textRoom = width - MEMBER_HEAD_SIZE - 12 - 24;
        UiKit.label(canvas, UiKit.fit(member.username(), textRoom, TITLE_FONT_SIZE, true),
                textX, y + 8, TITLE_FONT_SIZE, color(TEXT_PRIMARY), LEFT, true);

        List<String> facts = new ArrayList<>();
        facts.add(member.rank().displayName());
        facts.add(member.hasWorld() ? member.world() : "world hidden");
        String onlineFor = KnownGuildMember.formatElapsedShort(presence().lastLogin(member), Instant.now());
        if (onlineFor != null) {
            facts.add("now".equals(onlineFor) ? "just logged in" : "online for " + onlineFor);
        }
        UiKit.label(canvas, fitToWidth(String.join("  ·  ", facts), UiRenderer.FONT, SMALL_FONT_SIZE, textRoom),
                textX, y + 26, SMALL_FONT_SIZE, color(TEXT_SECONDARY), LEFT, false);

        if (profile.hasStatus()) {
            UiKit.label(canvas, fitToWidth("\"" + profile.status() + "\"", UiRenderer.FONT, SMALL_FONT_SIZE, textRoom),
                    textX, y + 40, SMALL_FONT_SIZE, color(TEXT_MUTED), LEFT, false);
        }
    }

    private void renderStatsColumn(
            UiCanvas canvas, float x, float y, float width, GuildMemberStats stats) {
        renderSectionTitle(
                canvas,
                x,
                y,
                width,
                "Guild",
                stats.joinedGuildAt() == null ? null : "member since " + stats.joinedGuildLabel());
        y += SECTION_TITLE_H;
        renderStatTiles(
                canvas,
                x,
                y,
                width,
                List.of(
                        new StatTile(stats.playtimeLabel(), "Playtime"),
                        new StatTile(stats.totalLevelLabel(), "Level"),
                        new StatTile(stats.warsLabel(), "Wars"),
                        new StatTile(
                                stats.contributedXpLabel(),
                                stats.contributionRank() > 0 ? "XP " + stats.contributionRankLabel() : "Guild XP")));
        y += TILE_H + MODAL_SECTION_GAP;

        RaidPerformance record = stats.raidPerformance();
        boolean known = record.isKnown();
        renderSectionTitle(canvas, x, y, width, "Raid record", "all raids, lifetime");
        y += SECTION_TITLE_H;
        renderStatTiles(
                canvas,
                x,
                y,
                width,
                List.of(
                        new StatTile(known ? GuildMemberStats.formatCompact(record.damageDealt()) : "?", "Damage"),
                        new StatTile(known ? GuildMemberStats.formatCompact(record.healthHealed()) : "?", "Healing"),
                        new StatTile(known ? GuildMemberStats.formatCount(record.deaths()) : "?", "Deaths"),
                        new StatTile(known ? GuildMemberStats.formatCount(record.gambitsUsed()) : "?", "Gambits")));
    }

    private void renderRaidColumn(
            UiCanvas canvas,
            float x,
            float y,
            float width,
            GuildMemberPresence member,
            RaidTeamProfile profile,
            List<RaidType> raids) {
        renderSectionTitle(canvas, x, y, width, "Raid profile", profile.isComplete() ? null : "not shared");
        y += SECTION_TITLE_H;
        renderInfoPair(canvas, x, y, "Region", profile.region() == null ? "?" : profile.region().name());
        renderInfoPair(
                canvas,
                x + width / 2f,
                y,
                "Auras",
                !profile.isComplete() ? "?" : profile.canBringAuras() ? "yes" : "no");
        y += INFO_LINE_H;
        if (profile.isComplete() && !profile.buildKeys().isEmpty()) {
            renderChips(canvas, x, y + INFO_LINE_H / 2f, profile.buildKeys(), width, Integer.MAX_VALUE);
        } else {
            UiKit.label(canvas, profile.isComplete() ? "no meta build ticked" : "hasn't filled in a profile",
                    x, y + INFO_LINE_H / 2f, SMALL_FONT_SIZE, color(TEXT_DISABLED), LEFT, false);
        }
        y += INFO_LINE_H + MODAL_SECTION_GAP;

        renderSectionTitle(canvas, x, y, width, "Guild raids", "clears in the guild");
        y += SECTION_TITLE_H;
        if (raids.isEmpty()) {
            UiKit.label(canvas, "raid meta not loaded",
                    x, y + RAID_LINE_H / 2f, SMALL_FONT_SIZE, color(TEXT_DISABLED), LEFT, false);
            return;
        }

        float chipsX = x + RAID_NAME_W + RAID_COUNT_W + 10;
        for (int index = 0; index < raids.size(); index++) {
            RaidType raid = raids.get(index);
            if (index % 2 == 0) {
                UiKit.surface(canvas, new UiBounds(x - 4, y, width + 8, RAID_LINE_H), color(BACKGROUND_CONTENT));
            }
            float centerY = y + RAID_LINE_H / 2f;
            int clears = member.stats().completions(raid);
            UiKit.label(canvas, raid.shortName(),
                    x, centerY, SMALL_FONT_SIZE, color(TEXT_MUTED), LEFT, false);
            UiKit.label(canvas, GuildMemberStats.formatCount(clears),
                    x + RAID_NAME_W + RAID_COUNT_W, centerY, SMALL_FONT_SIZE,
                    color(clears > 0 ? TEXT_PRIMARY : TEXT_DISABLED), RIGHT, false);
            Set<String> matching = profile.isComplete() ? raid.matchingBuildKeys(profile.buildKeys()) : Set.of();
            renderChips(canvas, chipsX, centerY, matching, x + width - chipsX, Integer.MAX_VALUE);
            y += RAID_LINE_H;
        }
    }

    private void renderNoteRow(
            UiCanvas canvas, float x, float y, float width, GuildMemberPresence member, boolean self) {
        renderSectionTitle(canvas, x, y, width, "Your note", "only you see it");
        y += SECTION_TITLE_H;

        float inputWidth = self ? width : width - FRIEND_TOGGLE_W - 8;
        noteBounds = new UiBounds(x, y, inputWidth, NOTE_INPUT_H);
        UiKit.field(canvas, noteBounds, noteFocused, noteBounds.contains(pointer));
        boolean noteEmpty = noteInput.isEmpty();
        String shown;
        if (noteEmpty) {
            shown = UiKit.fit("Add a private note", inputWidth - 14, SMALL_FONT_SIZE, false);
        } else if (noteFocused) {
            shown = fitTail(noteInput + "_", UiRenderer.FONT, SMALL_FONT_SIZE, inputWidth - 14);
        } else {
            shown = fitToWidth(noteInput, UiRenderer.FONT, SMALL_FONT_SIZE, inputWidth - 14);
        }
        UiKit.label(canvas, shown,
                x + 7, y + NOTE_INPUT_H / 2f, SMALL_FONT_SIZE, noteEmpty ? color(TEXT_DISABLED) : color(TEXT_PRIMARY), LEFT, false);

        if (self) {
            friendToggleBounds = null;
            return;
        }
        boolean isFriend = profiles().isFriend(member.username());
        friendToggleBounds = new UiBounds(x + width - FRIEND_TOGGLE_W, y, FRIEND_TOGGLE_W, NOTE_INPUT_H);
        renderButton(canvas, friendToggleBounds, isFriend ? "Remove friend" : "Add friend",
                isFriend ? UiKit.Tone.DANGER : UiKit.Tone.PRIMARY);
    }

    private void renderSectionTitle(
            UiCanvas canvas, float x, float y, float width, String title, String aside) {
        UiKit.label(canvas, title, x, y + 6, SMALL_FONT_SIZE, color(ACCENT_PRIMARY), LEFT, true);
        if (aside != null) {
            float room = width - textWidth(title, UiRenderer.BOLD, SMALL_FONT_SIZE) - 12;
            UiKit.label(canvas, fitToWidth(aside, UiRenderer.FONT, TINY_FONT_SIZE, room),
                    x + width, y + 6, TINY_FONT_SIZE, color(TEXT_MUTED), RIGHT, false);
        }
        canvas.fillRect(x, y + 13, width, 1, color(ACCENT_DIVIDER));
    }

    private void renderStatTiles(
            UiCanvas canvas, float x, float y, float width, List<StatTile> tiles) {
        float tileWidth = (width - TILE_GAP * (tiles.size() - 1)) / tiles.size();
        float cursorX = x;
        for (StatTile tile : tiles) {
            UiKit.surface(canvas, new UiBounds(cursorX, y, tileWidth, TILE_H), color(CONTROL_INPUT));
            boolean known = !"?".equals(tile.value());
            UiKit.label(canvas, UiKit.fit(tile.value(), tileWidth - 6, ROW_FONT_SIZE, true), cursorX + tileWidth / 2f,
                    y + 11, ROW_FONT_SIZE, color(known ? TEXT_PRIMARY : TEXT_DISABLED), CENTER, true);
            UiKit.label(canvas, fitToWidth(tile.label(), UiRenderer.FONT, TINY_FONT_SIZE, tileWidth - 6),
                    cursorX + tileWidth / 2f, y + 25, TINY_FONT_SIZE, color(TEXT_MUTED), CENTER, false);
            cursorX += tileWidth + TILE_GAP;
        }
    }

    private void renderInfoPair(UiCanvas canvas, float x, float y, String label, String value) {
        float centerY = y + INFO_LINE_H / 2f;
        UiKit.label(canvas, label,
                x, centerY, SMALL_FONT_SIZE, color(TEXT_MUTED), LEFT, false);
        UiKit.label(canvas, value,
                x + textWidth(label, UiRenderer.FONT, SMALL_FONT_SIZE) + 8, centerY, SMALL_FONT_SIZE, color(TEXT_PRIMARY), LEFT, false);
    }

    private String shortRaidName() {
        RaidType raid = filteredRaid();
        return raid == null ? String.valueOf(filter.raidKey()) : raid.shortName();
    }

    private boolean isRowVisible(float rowY) {
        return listViewport != null && rowY < listViewport.bottom() && rowY + ROW_HEIGHT > listViewport.y();
    }

    private boolean hitRow(UiBounds bounds, float mx, float my) {
        return bounds.contains(mx, my) && listViewport.contains(mx, my);
    }

    private void renderCloseButton(UiCanvas canvas) {
        modalCloseBounds = new UiBounds(modalBounds.right() - 30, modalBounds.y() + 8, 22, 22);
        boolean hovered = modalCloseBounds.contains(pointer);
        if (hovered) UiKit.surface(canvas, modalCloseBounds, color(CONTROL_INPUT_HOVER));
        UiKit.icon(canvas, UiKit.Icon.CLOSE, modalCloseBounds.centerX(), modalCloseBounds.centerY(), 14,
                color(hovered ? TEXT_PRIMARY : TEXT_MUTED));
    }

    private void renderButton(UiCanvas canvas, UiBounds bounds, String label, UiKit.Tone tone) {
        UiKit.action(canvas, bounds, label, bounds.contains(pointer), tone, SMALL_FONT_SIZE);
    }

    private void renderStatusBanner(UiCanvas canvas, float screenWidth, float screenHeight) {
        String message = statusBanner.message();
        if (message == null) {
            return;
        }

        float panelWidth = screenWidth - SIDEBAR_WIDTH - 16;
        float width = Math.min(
                panelWidth, Math.max(STATUS_BANNER_MIN_W, textWidth(message, UiRenderer.FONT, ROW_FONT_SIZE) + 32));
        float x = SIDEBAR_WIDTH + (screenWidth - SIDEBAR_WIDTH - width) / 2f;
        float y = screenHeight - STATUS_BANNER_H - 16;
        UiKit.surface(canvas, new UiBounds(x, y, width, STATUS_BANNER_H), color(BACKGROUND_POPUP));
        UiKit.label(canvas, fitToWidth(message, UiRenderer.FONT, ROW_FONT_SIZE, width - 16),
                x + width / 2f, y + STATUS_BANNER_H / 2f, ROW_FONT_SIZE, color(TEXT_SECONDARY), CENTER, false);
    }

    private void showStatusBanner(String message) {
        statusBanner.show(message, STATUS_BANNER_DURATION_MS);
    }

    static String formatCountdown(long remainingMs) {
        long totalSeconds = Math.max(0L, (remainingMs + 999L) / 1000L);
        return String.format(Locale.ROOT, "%d:%02d", totalSeconds / 60L, totalSeconds % 60L);
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() != 0) {
            return super.mouseClicked(click, outsideScreen);
        }

        UiPointer at = UiPointer.at(click);
        float mx = at.x();
        float my = at.y();

        if (selectedMember != null) {
            return handleModalClick(mx, my);
        }
        if (selectedPremade != null) {
            return handlePremadeModalClick(mx, my);
        }
        if (mx < SIDEBAR_WIDTH) {
            return SequoiaSidebarNavigation.click(at, uiHeight, SequoiaSidebarNavigation.Destination.MEMBERS, parent);
        }
        if (raidDropdownOpen) {
            Integer row = raidDropdownRowAt(mx, my);
            if (row != null) {
                filter = filter.withRaid(row == 0 ? null : catalog().raids().get(row - 1));
                scroll.reset();
            }
            raidDropdownOpen = false;
            searchFocused = false;
            return true;
        }

        for (TabHitbox hitbox : tabHitboxes) {
            if (hitbox.bounds().contains(mx, my)) {
                tab = hitbox.tab();
                scroll.reset();
                searchFocused = false;
                return true;
            }
        }
        if (handleFriendClick(mx, my)
                || handlePremadeClick(mx, my)
                || handlePartyFinderClick(mx, my)) {
            return true;
        }

        if (refreshButtonBounds != null && refreshButtonBounds.contains(mx, my)) {
            if (presence().canRefresh()) {
                presence().refresh(true);
                profiles().refresh();
                PlayerHeadCache.retryFailed();
                showStatusBanner("Refreshing the guild roster");
            } else {
                showStatusBanner("Wynncraft only refreshes this once a minute.");
            }
            return true;
        }
        if (profileButtonBounds != null && profileButtonBounds.contains(mx, my)) {
            SeqClient.mc.setScreen(new RaidProfileSetupScreen(parent, false));
            return true;
        }
        if (tab != Tab.MEMBERS) {
            return handleActionClick(click, outsideScreen, mx, my);
        }
        for (SortHitbox hitbox : sortHitboxes) {
            if (!hitbox.bounds().contains(mx, my)) {
                continue;
            }
            if (sort == hitbox.key()) {
                sortDescending = !sortDescending;
            } else {
                sort = hitbox.key();
                sortDescending = hitbox.key().descendingByDefault();
            }
            scroll.reset();
            searchFocused = false;
            return true;
        }
        if (raidDropdownBounds != null && raidDropdownBounds.contains(mx, my)) {
            raidDropdownOpen = true;
            searchFocused = false;
            return true;
        }
        if (aurasFilterBounds != null && aurasFilterBounds.contains(mx, my)) {
            filter = filter.withAurasOnly(!filter.aurasOnly());
            scroll.reset();
            return true;
        }
        if (freeFilterBounds != null && freeFilterBounds.contains(mx, my)) {
            filter = filter.withAvailableOnly(!filter.availableOnly());
            scroll.reset();
            return true;
        }
        if (searchBounds != null && searchBounds.contains(mx, my)) {
            searchFocused = true;
            return true;
        }
        return handleActionClick(click, outsideScreen, mx, my);
    }

    private boolean handleActionClick(MouseButtonEvent click, boolean outsideScreen, float mx, float my) {
        searchFocused = false;

        for (ActionHitbox hitbox : actionHitboxes) {
            if (!hitRow(hitbox.bounds(), mx, my)) {
                continue;
            }
            switch (hitbox.type()) {
                case INVITE -> {
                    GuildPresenceManager.InviteOutcome outcome = presence().inviteToParty(hitbox.member().username());
                    String line = inviteLine(outcome, hitbox.member());
                    showStatusBanner(line);
                    if (outcome.sent()) {
                        linkPartyFinder(line, filteredRaid());
                    }
                }
                case OPEN_PROFILE -> openProfile(hitbox.member());
            }
            return true;
        }

        return super.mouseClicked(click, outsideScreen);
    }

    private boolean handleFriendClick(float mx, float my) {
        for (FriendHitbox hitbox : friendHitboxes) {
            if (!hitRow(hitbox.bounds(), mx, my)) {
                continue;
            }
            switch (hitbox.action()) {
                case ASK -> showStatusBanner(
                        presence().whisper(hitbox.friend(), "raid ?")
                                ? "Asked " + hitbox.friend() + " for a raid."
                                : "Could not message " + hitbox.friend() + ".");
                case INVITE -> {
                    GuildPresenceManager.InviteOutcome outcome = presence().inviteToParty(hitbox.friend());
                    showStatusBanner(outcome.message());
                    if (outcome.sent()) {
                        linkPartyFinder(outcome.message(), null);
                    }
                }
                case REMOVE -> {
                    profiles().toggleFriend(hitbox.friend());
                    showStatusBanner(hitbox.friend() + " removed from your friends.");
                }
            }
            return true;
        }
        return false;
    }

    private boolean handlePremadeClick(float mx, float my) {
        if (newPartyBounds != null && tab == Tab.PREMADES && newPartyBounds.contains(mx, my)) {
            SeqClient.mc.setScreen(new PremadePartyEditorScreen(this, null));
            return true;
        }
        for (PremadeHitbox hitbox : premadeHitboxes) {
            if (!hitRow(hitbox.bounds(), mx, my)) {
                continue;
            }
            switch (hitbox.action()) {
                case INVITE -> invitePremade(hitbox.party());
                case EDIT -> SeqClient.mc.setScreen(new PremadePartyEditorScreen(this, hitbox.party()));
                case OPEN -> selectedPremade = hitbox.party();
            }
            return true;
        }
        return false;
    }

    private boolean handlePremadeModalClick(float mx, float my) {
        if (modalCloseBounds != null && modalCloseBounds.contains(mx, my)) {
            selectedPremade = null;
            return true;
        }
        if (premadeInviteBounds != null && premadeInviteBounds.contains(mx, my)) {
            if (premadeInviteEnabled) {
                invitePremade(selectedPremade);
            }
            return true;
        }
        if (premadeEditBounds != null && premadeEditBounds.contains(mx, my)) {
            PremadeParty party = selectedPremade;
            selectedPremade = null;
            SeqClient.mc.setScreen(new PremadePartyEditorScreen(this, party));
            return true;
        }
        if (modalBounds != null && !modalBounds.contains(mx, my)) {
            selectedPremade = null;
        }
        return true;
    }

    private boolean handlePartyFinderClick(float mx, float my) {
        for (PartyFinderHitbox hitbox : partyFinderHitboxes) {
            if (!hitRow(hitbox.bounds(), mx, my)) {
                continue;
            }
            List<String> raids = hitbox.spot().raidShortNames();
            showStatusBanner(raids.isEmpty()
                    ? "Joining their party as DPS"
                    : "Joining their " + String.join("/", raids) + " party as DPS");
            presence().joinPartyFinder(hitbox.spot(), this::showStatusBanner);
            return true;
        }
        return false;
    }

    private String inviteLine(GuildPresenceManager.InviteOutcome outcome, GuildMemberPresence member) {
        RaidType filtered = filteredRaid();
        if (!outcome.sent() || filtered == null) {
            return outcome.message();
        }
        RaidTeamProfile profile = profiles().profileFor(member);
        Set<String> matching = filtered.matchingBuildKeys(profile.buildKeys());
        if (matching.isEmpty()) {
            return outcome.message();
        }
        return outcome.message()
                + " ("
                + filtered.shortName()
                + ": "
                + catalog().joinLabels(matching)
                + ")";
    }

    private void openProfile(GuildMemberPresence member) {
        selectedMember = member;
        String existing = profiles().noteFor(member.username());
        noteInput = existing == null ? "" : existing;
        noteFocused = false;
    }

    private boolean handleModalClick(float mx, float my) {
        if (modalCloseBounds != null && modalCloseBounds.contains(mx, my)) {
            closeProfile();
            return true;
        }
        if (friendToggleBounds != null && friendToggleBounds.contains(mx, my)) {
            profiles().toggleFriend(selectedMember.username());
            showStatusBanner(
                    profiles().isFriend(selectedMember.username())
                            ? selectedMember.username() + " added to your friends."
                            : selectedMember.username() + " removed from your friends.");
            return true;
        }
        if (noteBounds != null && noteBounds.contains(mx, my)) {
            noteFocused = true;
            return true;
        }
        if (modalBounds != null && !modalBounds.contains(mx, my)) {
            closeProfile();
            return true;
        }
        noteFocused = false;
        return true;
    }

    private void closeProfile() {
        if (selectedMember != null) {
            profiles().setNote(selectedMember.username(), noteInput);
        }
        selectedMember = null;
        noteFocused = false;
        noteInput = "";
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (selectedMember == null && selectedPremade == null && scroll.canScroll()) {
            scroll.scrollBy(-(float) scrollY * SCROLL_SPEED);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent keyEvent) {
        int key = keyEvent.key();

        if (selectedMember != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                closeProfile();
                return true;
            }
            if (noteFocused && key == GLFW.GLFW_KEY_BACKSPACE) {
                if (!noteInput.isEmpty()) {
                    noteInput = noteInput.substring(0, noteInput.length() - 1);
                }
                return true;
            }
            return true;
        }
        if (selectedPremade != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                selectedPremade = null;
            }
            return true;
        }
        if (raidDropdownOpen && key == GLFW.GLFW_KEY_ESCAPE) {
            raidDropdownOpen = false;
            return true;
        }

        if (searchFocused) {
            if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (!searchInput.isEmpty()) {
                    searchInput = searchInput.substring(0, searchInput.length() - 1);
                    filter = filter.withSearch(searchInput);
                    scroll.reset();
                }
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                searchFocused = false;
                return true;
            }
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                searchFocused = false;
                searchInput = "";
                filter = filter.withSearch(null);
                return true;
            }
        }
        return super.keyPressed(keyEvent);
    }

    @Override
    public boolean charTyped(@NotNull CharacterEvent characterEvent) {
        String typed = TextInputHelper.getTypedText(characterEvent);
        if (typed == null || typed.length() != 1 || typed.charAt(0) < ' ') {
            return super.charTyped(characterEvent);
        }

        if (selectedMember != null) {
            if (noteFocused && noteInput.length() < RaidProfileStore.MAX_NOTE_LENGTH) {
                noteInput += typed;
            }
            return true;
        }
        if (searchFocused && searchInput.length() < 16) {
            searchInput += typed;
            filter = filter.withSearch(searchInput);
            scroll.reset();
            return true;
        }
        return super.charTyped(characterEvent);
    }

    @Override
    public void onClose() {
        SeqClient.mc.setScreen(parent);
    }

    @Override
    public void removed() {
        closeProfile();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static float textWidth(String text, String fontName, float fontSize) {
        return UiRenderer.measureText(text, fontName, fontSize).width();
    }

    private enum ActionType {
        INVITE,
        OPEN_PROFILE
    }

    private record ActionHitbox(UiBounds bounds, ActionType type, GuildMemberPresence member) {}

    private enum Tab {
        MEMBERS,
        FRIENDS,
        PREMADES
    }

    private enum FriendAction {
        ASK,
        INVITE,
        REMOVE
    }

    private record TabHitbox(UiBounds bounds, Tab tab) {}

    private record FriendHitbox(UiBounds bounds, FriendAction action, String friend) {}

    private enum PremadeAction {
        OPEN,
        INVITE,
        EDIT
    }

    private record PremadeHitbox(UiBounds bounds, PremadeAction action, PremadeParty party) {}

    private record PartyFinderHitbox(UiBounds bounds, PartyFinderSpot spot) {}

    private record SortHitbox(UiBounds bounds, MemberSort key) {}

}
