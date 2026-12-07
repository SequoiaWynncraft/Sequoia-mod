package com.seqwawa.seq.chat;

import static com.seqwawa.seq.chat.ChatTestFixtures.GUILD_AQUA;
import static com.seqwawa.seq.chat.ChatTestFixtures.SAPLING;
import static com.seqwawa.seq.chat.ChatTestFixtures.guildLine;
import static com.seqwawa.seq.chat.ChatTestFixtures.hoverText;
import static com.seqwawa.seq.chat.ChatTestFixtures.pillBackgroundColors;
import static com.seqwawa.seq.chat.ChatTestFixtures.presentation;
import static com.seqwawa.seq.chat.ChatTestFixtures.renderedPillBackgroundColors;
import static com.seqwawa.seq.chat.ChatTestFixtures.withSettings;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.model.DiscordRank;
import com.seqwawa.seq.model.RankPresentation;
import com.seqwawa.seq.model.SeqBadgeTier;
import com.seqwawa.seq.utils.ColorRamp;
import com.seqwawa.seq.utils.ComponentTextEditor;
import com.seqwawa.seq.utils.RankGradientAnimation;
import com.seqwawa.seq.utils.WynnPillGlyphs;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.seqwawa.seq.managers.GuildChatMarkers;
import com.seqwawa.seq.managers.NicknameResolverCache;

class RankPaintTest {

    /** Captured markers are global state; clear them so test order cannot matter. */
    @BeforeEach
    void forgetCapturedMarkers() {
        GuildChatMarkers.reset();
        NicknameResolverCache.reset();
    }

    @AfterEach
    void forgetNicknameCache() {
        NicknameResolverCache.reset();
    }

    @Test
    void paintsThePillWithTheDiscordRoleColour() {
        assertEquals(0x4CB4FA, RankPaint.colorFor(SAPLING).getValue());
        assertEquals(
                0x1B9056,
                RankPaint.colorFor(presentation("rank.treant", "Treant", 104, 0x1B9056))
                        .getValue());
    }

    @Test
    void fallsBackToANeutralColourForUncolouredRanks() {
        RankPresentation uncoloured =
                new RankPresentation(new DiscordRank("rank.upper_strategist", "Upper Strategist", 96), ColorRamp.empty());

        assertNotNull(RankPaint.colorFor(uncoloured));
        assertFalse(RankPaint.rampFor(uncoloured).isEmpty(), "the pill still needs a colour");
    }

    @Test
    void drawsEveryPillLabelInTheSameDarkColour() {
        // Dryad is a near-white pastel, Yggdrasil a deep purple, Sapling a mid blue.
        // A label that followed its pill left the first washed out and made one rank
        // read differently from one member to the next.
        RankPresentation pale = presentation("rank.dryad", "Dryad", 112, 0xCDECE4);
        RankPresentation deep = presentation("rank.yggdrasil", "Ygg", 120, 0x7506D6);

        int onPale = pillLabelColors(RankPaint.rankPill(pale, null)).getFirst();
        int onDeep = pillLabelColors(RankPaint.rankPill(deep, null)).getFirst();
        int onMid = pillLabelColors(RankPaint.rankPill(SAPLING, null)).getFirst();

        assertEquals(onPale, onDeep, "every role shares one label colour");
        assertEquals(onPale, onMid, "every role shares one label colour");
        assertTrue(luminanceOf(onPale) < 0.15d, "and a dark one, was " + Integer.toHexString(onPale));
        assertNotEquals(0x000000, onPale, "though short of pure black");
    }

    @Test
    void paintsAGradientRoleAcrossThePillInsteadOfFlatteningItToTheFirstStop() {
        RankPresentation gradient = presentation("rank.yggdrasil", "Ygg", 120, 0x000000, 0xFFFFFF);

        List<Integer> backgrounds = pillBackgroundColors(RankPaint.rankPill(gradient, null));

        assertEquals(3, backgrounds.size(), "one background block per glyph");
        assertEquals(0x000000, backgrounds.getFirst());
        assertEquals(0xFFFFFF, backgrounds.getLast());
        assertTrue(
                backgrounds.get(1) > backgrounds.getFirst() && backgrounds.get(1) < backgrounds.getLast(),
                "the middle glyph must sit between the two stops, was " + backgrounds.get(1));
    }

    @Test
    void keepsASolidRoleFlatSoNothingChangesForNonGradientRanks() {
        List<Integer> backgrounds = pillBackgroundColors(RankPaint.rankPill(SAPLING, null));

        assertEquals(List.of(0x4CB4FA, 0x4CB4FA, 0x4CB4FA), backgrounds.subList(0, 3));
    }

    @Test
    void pillTooltipShowsOnlyTheReplacedInGameRank() {
        Component pill = RankPaint.rankPill(
                SAPLING, "recruiter", TextColor.fromRgb(GUILD_AQUA), "ArcLeRetour");

        assertEquals("In-game rank: Recruiter", hoverText(pill));
    }

    @Test
    void pillStillHasAHoverTargetWhenNoInGameRankMetadataExists() {
        Component pill = RankPaint.rankPill(
                SAPLING, null, TextColor.fromRgb(GUILD_AQUA), "SomeoneElse");

        assertEquals("In-game rank: Unknown", hoverText(pill));
    }

    @Test
    void switchesARankPillBetweenIndividualAndRoleColors() {
        RankPresentation presentation = new RankPresentation(
                new DiscordRank("rank.sapling", "Sapling", 88),
                ColorRamp.of(0x4CB4FA),
                ColorRamp.of(0xFF00FF));
        Component pill = RankPaint.rankPill(presentation, null);

        withPerUserColors(true, () -> assertEquals(
                Set.of(0xFF00FF), Set.copyOf(renderedPillBackgroundColors(pill))));
        withPerUserColors(false, () -> assertEquals(
                Set.of(0x4CB4FA), Set.copyOf(renderedPillBackgroundColors(pill))));
    }

    @Test
    void keepsOneLabelColourAcrossAGradient() {
        // Only the background is graded. Letters that shifted hue from one to the next
        // read as a rendering fault rather than as a gradient.
        RankPresentation gradient = presentation("rank.treant", "Treant", 104, 0x1B9056, 0x50C9A6);

        List<Integer> labels = pillLabelColors(RankPaint.rankPill(gradient, null));

        assertEquals(1, Set.copyOf(labels).size(), "every letter shares one colour, was " + labels);
    }

    @Test
    void primaryColourHelperTakesTheFirstStopOfAGradientRole() {
        RankPresentation gradient = presentation("rank.yggdrasil", "Ygg", 120, 0x123456, 0xFFFFFF);

        assertEquals(0x123456, RankPaint.colorFor(gradient).getValue());
    }

    @Test
    void primaryColourHelperAvoidsWynncraftShaderMarkers() {
        RankPresentation gradient = presentation("rank.yggdrasil", "Ygg", 120, 0x00F000, 0x72D400);

        assertEquals(0x00F400, RankPaint.colorFor(gradient).getValue());
    }

    @Test
    void avoidsWynncraftShaderMarkersCrossedByAUsernameGradient() {
        String username = "ABCDEFGHIJKLMNOPQR";
        RankPresentation gradient = presentation("rank.yggdrasil", "Ygg", 120, 0x25FF00, 0x72D400);

        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                RankPaint.colouredName(username, gradient, Style.EMPTY.withInsertion(username)));

        assertEquals(username, fragments.stream().map(ComponentTextEditor.Fragment::text).reduce("", String::concat));
        assertEquals(0x49EC00, fragments.get(8).style().getColor().getValue());
        assertEquals(0x4EEC00, fragments.get(9).style().getColor().getValue());
        assertTrue(fragments.stream().allMatch(fragment -> username.equals(fragment.style().getInsertion())));
    }

    @Test
    void avoidsMovementShadowMarkersCrossedByTheAlternateGreenGradient() {
        String username = "ABCDEFGHIJKLMNOPQR";
        RankPresentation gradient = presentation("rank.yggdrasil", "Ygg", 120, 0x40FF40, 0xC0E100);

        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                RankPaint.colouredName(username, gradient, Style.EMPTY.withInsertion(username)));

        assertEquals(username, fragments.stream().map(ComponentTextEditor.Fragment::text).reduce("", String::concat));
        assertEquals(0x9AEC13, fragments.get(12).style().getColor().getValue());
        assertEquals(0xA2EC0F, fragments.get(13).style().getColor().getValue());
        assertTrue(fragments.stream().allMatch(fragment -> username.equals(fragment.style().getInsertion())));
    }

    @Test
    void paintsTheGuildSpeakerAcrossTheirGradientAndKeepsInsertionStyling() {
        RankPresentation gradient = presentation("rank.yggdrasil", "Ygg", 120, 0x123456, 0xFFFFFF);
        Component message = guildLine("RECRUITER", "ArcLeRetour", "ArcLeRetour", "hi");

        Component decorated = GuildLineRewriter.decorateGuildChat(message, ignored -> gradient);
        List<ComponentTextEditor.Fragment> name = ComponentTextEditor.flatten(decorated).stream()
                .filter(fragment -> "ArcLeRetour".equals(fragment.style().getInsertion()))
                .toList();

        assertEquals("ArcLeRetour", name.stream().map(ComponentTextEditor.Fragment::text).reduce("", String::concat));
        assertEquals("A", name.getFirst().text());
        assertEquals("r", name.getLast().text());
        assertEquals(0x123456, name.getFirst().style().getColor().getValue());
        assertEquals(0xFFFFFF, name.getLast().style().getColor().getValue());
        assertTrue(
                name.get(1).style().getColor().getValue() > 0x123456,
                "the middle of the name must be sampled from inside the ramp");
    }

    @Test
    void switchesAUsernameFromItsSolidIndividualColorToItsGradientRolePalette() {
        RankPresentation presentation = new RankPresentation(
                new DiscordRank("rank.yggdrasil", "Ygg", 120),
                ColorRamp.of(List.of(0x000000, 0xFFFFFF)),
                ColorRamp.of(0xFF00FF));
        List<TextColor> stored = ComponentTextEditor.flatten(RankPaint.colouredName(
                        "Name", presentation, Style.EMPTY.withColor(GUILD_AQUA)))
                .stream()
                .map(fragment -> fragment.style().getColor())
                .toList();

        withPerUserColors(true, () -> assertEquals(
                Set.of(0xFF00FF),
                Set.copyOf(stored.stream()
                        .map(RankGradientAnimation::animate)
                        .map(TextColor::getValue)
                        .toList())));
        withPerUserColors(false, () -> {
            List<Integer> rendered = stored.stream()
                    .map(RankGradientAnimation::animate)
                    .map(TextColor::getValue)
                    .toList();
            assertEquals(0x000000, rendered.getFirst());
            assertEquals(0xFFFFFF, rendered.getLast());
        });
    }

    @Test
    void keepsGradientRegistrationWhenItsEndStopMatchesTheBaseColor() {
        RankPresentation presentation = new RankPresentation(
                new DiscordRank("rank.treant", "Treant", 102),
                ColorRamp.of(0xFF00FF),
                ColorRamp.of(List.of(0xFF0000, 0xFFFFFF)));
        List<TextColor> stored = ComponentTextEditor.flatten(RankPaint.colouredName(
                        "MrHmar", presentation, Style.EMPTY.withColor(0xFFFFFF)))
                .stream()
                .map(fragment -> fragment.style().getColor())
                .toList();

        assertEquals(0xFFFFFF, stored.getLast().getValue());
        withPerUserColors(false, () -> assertEquals(
                0xFF00FF,
                RankGradientAnimation.animate(stored.getLast()).getValue(),
                "the white endpoint must remain a registered gradient colour"));
    }

    @Test
    void keepsASolidSpeakerNameAsOneFragment() {
        MutableComponent name = RankPaint.colouredName(
                "ArcLeRetour", SAPLING, Style.EMPTY.withInsertion("ArcLeRetour"));

        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(name);
        assertEquals(1, fragments.size());
        assertEquals(0x4CB4FA, fragments.getFirst().style().getColor().getValue());
        assertEquals("ArcLeRetour", fragments.getFirst().style().getInsertion());
    }

    @Test
    void bridgeInsigniaIsSuppressedWhileTheSettingIsOff() {
        // The bridge builds its own line, so unlike guild chat it never passes through
        // decorateGuildChat's early return and has to check the setting itself.
        withDiscordRanks(false, () -> {
            AtomicBoolean consulted = new AtomicBoolean();

            MutableComponent insignia = RankPaint.bridgeInsignia("dix", name -> {
                consulted.set(true);
                return SeqBadgeTier.DIAMOND;
            });

            assertNull(insignia, "no insignia may be drawn with ranks turned off");
            assertFalse(consulted.get(), "and the roster must not even be consulted");
        });
    }

    @Test
    void bridgeInsigniaIsDrawnWhileTheSettingIsOn() {
        withDiscordRanks(
                true,
                () -> assertNotNull(RankPaint.bridgeInsignia("dix", name -> SeqBadgeTier.DIAMOND)));
    }

    @Test
    void insigniaLeavesASpaceAfterTheUsername() {
        Component insignia = RankPaint.insigniaBadge(SeqBadgeTier.DIAMOND);

        assertEquals(" \uF8E3", insignia.getString());
        assertEquals(" ", ComponentTextEditor.flatten(insignia).getFirst().text());
        assertEquals(FontDescription.DEFAULT, ComponentTextEditor.flatten(insignia).getFirst().style().getFont());
    }

    @Test
    void insigniaObeyTheChatSettingEvenWhileRanksStayOn() {
        withSettings(true, false, () -> {
            AtomicBoolean consulted = new AtomicBoolean();

            MutableComponent insignia = RankPaint.bridgeInsignia("dix", name -> {
                consulted.set(true);
                return SeqBadgeTier.DIAMOND;
            });

            assertNull(insignia, "no insignia with the chat setting off");
            assertFalse(consulted.get(), "and the roster must not even be consulted");
        });
    }

    @Test
    void nametagInsigniaSettingDoesNotControlChatInsignias() {
        Setting.BooleanSetting previousNametagInsignias = SeqClient.showInsigniaBadgesSetting;
        try {
            SeqClient.showInsigniaBadgesSetting =
                    new Setting.BooleanSetting("show_insignia_badges", "leaderboard_badges", false);
            withSettings(
                    true,
                    true,
                    () -> assertNotNull(
                            RankPaint.bridgeInsignia("dix", name -> SeqBadgeTier.DIAMOND)));
        } finally {
            SeqClient.showInsigniaBadgesSetting = previousNametagInsignias;
        }
    }

    @Test
    void pillLabelIsUppercasedForTheWynncraftFont() {
        assertEquals("SAPLING", SAPLING.pillLabel());
    }

    private static void withDiscordRanks(boolean enabled, Runnable body) {
        withSettings(enabled, true, body);
    }

    private static void withPerUserColors(boolean enabled, Runnable body) {
        Setting.BooleanSetting previous = SeqClient.usePerUserColorsSetting;
        try {
            SeqClient.usePerUserColorsSetting =
                    new Setting.BooleanSetting("use_per_user_colors", "chat", enabled);
            body.run();
        } finally {
            SeqClient.usePerUserColorsSetting = previous;
        }
    }

    /** Rec. 709 relative luminance in {@code [0, 1]}, to argue about readability with. */
    private static double luminanceOf(int rgb) {
        return 0.2126d * ((rgb >> 16) & 0xFF) / 255d
                + 0.7152d * ((rgb >> 8) & 0xFF) / 255d
                + 0.0722d * (rgb & 0xFF) / 255d;
    }

    /** Colours of the pill's letter glyphs, one per glyph, in order. */
    private static List<Integer> pillLabelColors(Component pill) {
        return ComponentTextEditor.flatten(pill).stream()
                .filter(fragment -> fragment.text().indexOf(WynnPillGlyphs.TEXT_OFFSET) >= 0)
                .map(fragment -> fragment.style().getColor().getValue())
                .toList();
    }
}
