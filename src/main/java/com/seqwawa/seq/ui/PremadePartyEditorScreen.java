package com.seqwawa.seq.ui;

import static com.seqwawa.seq.managers.ThemeManager.color;
import static com.seqwawa.seq.ui.theme.UiColor.*;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.GuildPresenceManager;
import com.seqwawa.seq.managers.PlayerHeadCache;
import com.seqwawa.seq.managers.RaidProfileStore;
import com.seqwawa.seq.model.KnownGuildMember;
import com.seqwawa.seq.model.PremadeParty;
import com.seqwawa.seq.utils.TextInputFilters;
import com.seqwawa.seq.utils.TextInputHelper;
import com.seqwawa.seq.utils.rendering.UiCanvas;
import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public class PremadePartyEditorScreen extends SequoiaScreen {

    private static final float PANEL_WIDTH = 420;
    private static final float PANEL_PADDING = 20;
    private static final float INPUT_HEIGHT = UiKit.CONTROL_HEIGHT;
    private static final float MEMBER_ROW_HEIGHT = 22;
    private static final float SECTION_GAP = 14;
    private static final float FOOTER_BUTTON_H = UiKit.CONTROL_HEIGHT;
    private static final float HEAD_SIZE = 14;

    private static final float TITLE_FONT_SIZE = 18;
    private static final float SECTION_FONT_SIZE = 10;
    private static final float BODY_FONT_SIZE = 12;
    private static final float SMALL_FONT_SIZE = 10;

    private static final int MIN_USERNAME_LENGTH = 3;

    private final Screen parent;
    private final String previousName;

    private PremadeParty draft;
    private String nameInput;
    private String memberInput = "";
    private Field focused = Field.NAME;
    private String error;
    private boolean deleteArmed;

    private UiPointer pointer = UiPointer.ORIGIN;

    private final List<MemberHitbox> memberHitboxes = new ArrayList<>();
    private UiBounds nameBounds;
    private UiBounds memberInputBounds;
    private UiBounds addBounds;
    private UiBounds addPartyBounds;
    private UiBounds saveBounds;
    private UiBounds cancelBounds;
    private UiBounds deleteBounds;

    public PremadePartyEditorScreen(Screen parent, PremadeParty existing) {
        super(Component.literal("Premade party"));
        this.parent = parent;
        this.draft = existing == null ? PremadeParty.named("").withMemberToggled(localUsername()) : existing;
        this.previousName = existing == null ? null : existing.name();
        this.nameInput = draft.name();
    }

    private boolean isNew() {
        return previousName == null;
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        pointer = UiPointer.at(mouseX, mouseY);
        memberHitboxes.clear();

        UiRenderer.renderScreen(this, canvas -> {
            float screenWidth = canvas.metrics().width();
            float screenHeight = canvas.metrics().height();

            canvas.fillRect(0, 0, screenWidth, screenHeight, color(BACKGROUND_MODAL_OVERLAY));

            float panelWidth = Math.min(PANEL_WIDTH, screenWidth - 24);
            boolean compact = screenHeight < panelHeight(PANEL_PADDING, SECTION_GAP) + 24 || panelWidth < 320;
            float padding = compact ? 10 : PANEL_PADDING;
            float sectionGap = compact ? 6 : SECTION_GAP;
            float panelHeight = panelHeight(padding, sectionGap);
            float panelX = (screenWidth - panelWidth) / 2f;
            float panelY = Math.max(0, (screenHeight - panelHeight) / 2f);
            UiKit.surface(canvas, new UiBounds(panelX, panelY, panelWidth, panelHeight), color(BACKGROUND_POPUP));

            float contentX = panelX + padding;
            float contentWidth = panelWidth - padding * 2;
            float cursorY = panelY + padding;

            UiKit.label(canvas, isNew() ? "New premade party" : "Edit premade party",
                    contentX, cursorY + 8, TITLE_FONT_SIZE, color(TEXT_PRIMARY), UiCanvas.HorizontalAlign.LEFT, true);
            cursorY += 28;

            nameBounds = new UiBounds(contentX, cursorY, contentWidth, INPUT_HEIGHT);
            renderInput(canvas, nameBounds, nameInput, "Party name, like \"TNA core\"", focused == Field.NAME);
            cursorY += INPUT_HEIGHT + sectionGap;

            UiKit.label(canvas, "Members " + draft.members().size() + "/" + PremadeParty.MAX_MEMBERS,
                    contentX, cursorY + 6, SECTION_FONT_SIZE, color(ACCENT_PRIMARY), UiCanvas.HorizontalAlign.LEFT, true);
            cursorY += 16;

            if (draft.members().isEmpty()) {
                UiKit.label(canvas, "Nobody added yet.", contentX, cursorY + MEMBER_ROW_HEIGHT / 2f,
                        SMALL_FONT_SIZE, color(TEXT_MUTED), UiCanvas.HorizontalAlign.LEFT, false);
                cursorY += MEMBER_ROW_HEIGHT;
            } else {
                for (String member : draft.members()) {
                    renderMemberRow(canvas, contentX, cursorY, contentWidth, member);
                    cursorY += MEMBER_ROW_HEIGHT;
                }
            }
            cursorY += 6;

            float addButtonWidth = 54;
            memberInputBounds = new UiBounds(contentX, cursorY, contentWidth - addButtonWidth - 6, INPUT_HEIGHT);
            renderInput(
                    canvas,
                    memberInputBounds,
                    memberInput,
                    draft.isFull() ? "Party is full" : "Add a username",
                    focused == Field.MEMBER);
            addBounds = new UiBounds(contentX + contentWidth - addButtonWidth, cursorY, addButtonWidth, INPUT_HEIGHT);
            UiKit.action(canvas, addBounds, "Add", addBounds.contains(pointer),
                    draft.isFull() || memberInput.isBlank() ? UiKit.Tone.DISABLED : UiKit.Tone.SECONDARY);
            cursorY += INPUT_HEIGHT + 6;

            addPartyBounds = new UiBounds(contentX, cursorY, compact ? 100 : 128, INPUT_HEIGHT);
            UiKit.action(canvas, addPartyBounds, "Add my party", addPartyBounds.contains(pointer),
                    draft.isFull() ? UiKit.Tone.DISABLED : UiKit.Tone.SECONDARY);
            if (error != null) {
                float errorX = addPartyBounds.right() + 8;
                UiKit.label(canvas, UiKit.fit(error, contentX + contentWidth - errorX, SMALL_FONT_SIZE, false),
                        errorX, addPartyBounds.centerY(), SMALL_FONT_SIZE, color(CONTROL_WARNING),
                        UiCanvas.HorizontalAlign.LEFT, false);
            }
            cursorY += INPUT_HEIGHT + sectionGap;

            renderFooter(canvas, contentX, cursorY, contentWidth);
        });
    }

    private float panelHeight(float padding, float sectionGap) {
        int memberRows = Math.max(1, draft.members().size());
        return padding * 2
                + 28
                + INPUT_HEIGHT
                + sectionGap
                + 16
                + memberRows * MEMBER_ROW_HEIGHT
                + 6
                + INPUT_HEIGHT
                + 6
                + INPUT_HEIGHT
                + sectionGap
                + FOOTER_BUTTON_H;
    }

    private void renderMemberRow(
            UiCanvas canvas, float x, float y, float width, String member) {
        boolean hovered = new UiBounds(x, y, width, MEMBER_ROW_HEIGHT).contains(pointer);
        if (hovered) {
            UiKit.surface(canvas, new UiBounds(x - 4, y, width + 8, MEMBER_ROW_HEIGHT), color(CONTROL_INPUT));
        }

        UiImage head = PlayerHeadCache.headFor(uuidFor(member));
        float headY = y + (MEMBER_ROW_HEIGHT - HEAD_SIZE) / 2f;
        if (head != null) {
            canvas.drawImage(head, x, headY, HEAD_SIZE, HEAD_SIZE, 1f);
        } else {
            canvas.fillRect(x, headY, HEAD_SIZE, HEAD_SIZE, color(CONTROL_INPUT_SECONDARY));
        }

        UiKit.label(canvas, UiKit.fit(member, width - HEAD_SIZE - 32, BODY_FONT_SIZE, false),
                x + HEAD_SIZE + 8, y + MEMBER_ROW_HEIGHT / 2f, BODY_FONT_SIZE, color(TEXT_PRIMARY),
                UiCanvas.HorizontalAlign.LEFT, false);
        UiBounds removeBounds = new UiBounds(x + width - 18, y + (MEMBER_ROW_HEIGHT - 16) / 2f, 16, 16);
        UiKit.icon(canvas, UiKit.Icon.CLOSE, removeBounds.centerX(), removeBounds.centerY(), 13,
                color(removeBounds.contains(pointer) ? CONTROL_DANGER_HOVER : TEXT_MUTED));
        memberHitboxes.add(new MemberHitbox(removeBounds, member));
    }

    private static String localUsername() {
        return GuildPresenceManager.getInstance().localUsername();
    }

    private static String uuidFor(String username) {
        KnownGuildMember known = GuildPresenceManager.getInstance().knownMember(username);
        return known == null ? null : known.uuid();
    }

    private void renderFooter(UiCanvas canvas, float x, float y, float width) {
        float buttonWidth = Math.min(84, (width - 12) / 3);
        saveBounds = new UiBounds(x + width - buttonWidth, y, buttonWidth, FOOTER_BUTTON_H);
        UiKit.action(canvas, saveBounds, "Save", saveBounds.contains(pointer),
                canSave() ? UiKit.Tone.PRIMARY : UiKit.Tone.DISABLED);

        cancelBounds = new UiBounds(saveBounds.x() - buttonWidth - 6, y, buttonWidth, FOOTER_BUTTON_H);
        UiKit.action(canvas, cancelBounds, "Cancel", cancelBounds.contains(pointer), UiKit.Tone.SECONDARY);

        if (!isNew()) {
            deleteBounds = new UiBounds(x, y, buttonWidth, FOOTER_BUTTON_H);
            UiKit.action(canvas, deleteBounds, deleteArmed ? "Sure?" : "Delete", deleteBounds.contains(pointer),
                    UiKit.Tone.DANGER);
        } else {
            deleteBounds = null;
        }
    }

    private boolean canSave() {
        return !nameInput.isBlank() && !draft.members().isEmpty();
    }

    private void renderInput(UiCanvas canvas, UiBounds bounds, String value, String placeholder, boolean isFocused) {
        UiKit.field(canvas, bounds, isFocused, bounds.contains(pointer));
        if (value.isEmpty()) {
            UiKit.label(canvas, UiKit.fit(placeholder, bounds.width() - 16, SMALL_FONT_SIZE, false),
                    bounds.x() + 8, bounds.centerY(), SMALL_FONT_SIZE, color(TEXT_MUTED), UiCanvas.HorizontalAlign.LEFT, false);
        } else {
            WarPlannerDialogUi.inputText(canvas, bounds.inset(8, 0), value, SMALL_FONT_SIZE, color(TEXT_PRIMARY), isFocused);
        }
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean outsideScreen) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(click, outsideScreen);
        }
        UiPointer at = UiPointer.at(click);
        float mx = at.x();
        float my = at.y();
        error = null;
        if (deleteBounds != null && deleteBounds.contains(mx, my)) {
            if (deleteArmed) {
                RaidProfileStore.getInstance().deletePremade(previousName);
                onClose();
            } else {
                deleteArmed = true;
            }
            return true;
        }
        deleteArmed = false;

        for (MemberHitbox hitbox : memberHitboxes) {
            if (hitbox.bounds().contains(mx, my)) {
                draft = draft.withMemberToggled(hitbox.member());
                return true;
            }
        }
        if (nameBounds != null && nameBounds.contains(mx, my)) {
            focused = Field.NAME;
            return true;
        }
        if (memberInputBounds != null && memberInputBounds.contains(mx, my)) {
            focused = Field.MEMBER;
            return true;
        }
        if (addBounds != null && addBounds.contains(mx, my)) {
            commitMemberInput();
            return true;
        }
        if (addPartyBounds != null && addPartyBounds.contains(mx, my)) {
            addCurrentParty();
            return true;
        }
        if (saveBounds != null && saveBounds.contains(mx, my)) {
            save();
            return true;
        }
        if (cancelBounds != null && cancelBounds.contains(mx, my)) {
            onClose();
            return true;
        }
        focused = Field.NONE;
        return super.mouseClicked(click, outsideScreen);
    }

    private void commitMemberInput() {
        String candidate = memberInput.trim();
        if (candidate.isEmpty()) {
            return;
        }
        if (candidate.length() < MIN_USERNAME_LENGTH) {
            error = "A username has " + MIN_USERNAME_LENGTH + " to 16 characters.";
            return;
        }
        if (draft.isFull()) {
            error = "A party holds " + PremadeParty.MAX_MEMBERS + " at most.";
            return;
        }
        if (draft.contains(candidate)) {
            error = candidate + " is already in.";
            memberInput = "";
            return;
        }
        draft = draft.withMemberToggled(candidate);
        memberInput = "";
    }

    private void addCurrentParty() {
        List<String> current = SeqClient.wynnPartySyncManager == null
                ? List.of()
                : SeqClient.wynnPartySyncManager.getObservedMemberUsernames();
        String localUsername = SeqClient.mc != null && SeqClient.mc.getUser() != null
                ? SeqClient.mc.getUser().getName()
                : null;

        List<String> additions = current.stream()
                .filter(name -> name != null && !name.isBlank())
                .filter(name -> localUsername == null
                        || !name.trim().toLowerCase(Locale.ROOT).equals(localUsername.toLowerCase(Locale.ROOT)))
                .toList();

        if (additions.isEmpty()) {
            error = "You are not in a party right now.";
            return;
        }
        int before = draft.members().size();
        draft = draft.withMembersAdded(additions);
        if (draft.members().size() == before) {
            error = "They are all in already.";
        }
    }

    private void save() {
        if (!canSave()) {
            error = nameInput.isBlank() ? "Give it a name first." : "Add at least one member.";
            return;
        }
        RaidProfileStore.getInstance().savePremade(draft.withName(nameInput), previousName);
        onClose();
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent keyEvent) {
        int key = keyEvent.key();
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (focused == Field.NAME && !nameInput.isEmpty()) {
                nameInput = nameInput.substring(0, nameInput.length() - 1);
            } else if (focused == Field.MEMBER && !memberInput.isEmpty()) {
                memberInput = memberInput.substring(0, memberInput.length() - 1);
            }
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (focused == Field.MEMBER) {
                commitMemberInput();
            } else if (canSave()) {
                save();
            }
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            focused = focused == Field.NAME ? Field.MEMBER : Field.NAME;
            return true;
        }
        return super.keyPressed(keyEvent);
    }

    @Override
    public boolean charTyped(@NotNull CharacterEvent characterEvent) {
        String typed = TextInputHelper.getTypedText(characterEvent);
        if (typed == null || typed.length() != 1 || typed.charAt(0) < ' ') {
            return super.charTyped(characterEvent);
        }
        char character = typed.charAt(0);
        if (focused == Field.NAME && nameInput.length() < PremadeParty.MAX_NAME_LENGTH) {
            nameInput += character;
            return true;
        }
        if (focused == Field.MEMBER
                && memberInput.length() < 16
                && TextInputFilters.isMinecraftUsernameCharacter(character)) {
            memberInput += character;
            return true;
        }
        return super.charTyped(characterEvent);
    }

    @Override
    public void onClose() {
        SeqClient.mc.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private enum Field {
        NONE,
        NAME,
        MEMBER
    }

    private record MemberHitbox(UiBounds bounds, String member) {}
}
