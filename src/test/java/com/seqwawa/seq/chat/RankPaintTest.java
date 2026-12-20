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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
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
    void sweepsAGradientPillsFillAsOneRunAndKeepsEachBlocksOwnSample() {
        RankPresentation gradient = presentation("rank.yggdrasil", "Ygg", 120, 0x123456, 0xFFFFFF);

        MutableComponent pill = RankPaint.rankPill(gradient, null);
        List<TextColor> fill = ComponentTextEditor.flatten(pill).stream()
                .map(fragment -> fragment.style().getColor())
                .filter(color -> !RankGradientAnimation.isBadgeLabelColor(color))
                .toList();
        List<RankGradientAnimation.Sweep> sweeps = fill.stream()
                .map(color -> RankGradientAnimation.stopOf(color).sweep())
                .distinct()
                .toList();

        assertEquals(1, sweeps.size(), "every block and both corners share the pill's sweep");
        assertNotNull(sweeps.getFirst());
        assertEquals(0x123456, fill.getFirst().getValue());
        assertEquals(0xFFFFFF, fill.getLast().getValue());
        assertEquals(gradient.colors(), RankGradientAnimation.sweptRamp(RankGradientAnimation.stopOf(fill.getFirst())));
        assertNotSame(
                sweeps.getFirst(),
                RankGradientAnimation.stopOf(ComponentTextEditor.flatten(RankPaint.rankPill(gradient, null))
                                .getFirst()
                                .style()
                                .getColor())
                        .sweep(),
                "two pills never share a sweep");
    }

    @Test
    void leavesASolidPillWithoutASweep() {
        TextColor fill = ComponentTextEditor.flatten(RankPaint.rankPill(SAPLING, null))
                .getFirst()
                .style()
                .getColor();

        assertNull(RankGradientAnimation.stopOf(fill).sweep());
        assertNull(RankGradientAnimation.sweptRamp(RankGradientAnimation.stopOf(fill)));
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
    void keepsAGradientNameAsOneRunSoTheRampIsPaintedAcrossItsPixels() {
        String username = "ABCDEFGHIJKLMNOPQR";
        RankPresentation gradient = presentation("rank.yggdrasil", "Ygg", 120, 0x25FF00, 0x72D400);

        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                RankPaint.colouredName(username, gradient, Style.EMPTY.withInsertion(username)));

        assertEquals(1, fragments.size());
        assertEquals(username, fragments.getFirst().text());
        assertEquals(username, fragments.getFirst().style().getInsertion());
        RankGradientAnimation.Stop stop = RankGradientAnimation.stopOf(fragments.getFirst().style().getColor());
        assertEquals(gradient.colors(), RankGradientAnimation.sweptRamp(stop));
    }

    @Test
    void paintsTheGuildSpeakerAsOneSweepAndKeepsInsertionStyling() {
        RankPresentation gradient = presentation("rank.yggdrasil", "Ygg", 120, 0x123456, 0xFFFFFF);
        Component message = guildLine("RECRUITER", "ArcLeRetour", "ArcLeRetour", "hi");

        Component decorated = GuildLineRewriter.decorateGuildChat(message, ignored -> gradient);
        List<ComponentTextEditor.Fragment> name = ComponentTextEditor.flatten(decorated).stream()
                .filter(fragment -> "ArcLeRetour".equals(fragment.style().getInsertion()))
                .toList();

        assertEquals(List.of("ArcLeRetour"), name.stream().map(ComponentTextEditor.Fragment::text).toList());
        assertEquals(0x123456, name.getFirst().style().getColor().getValue());
        assertEquals(
                gradient.colors(),
                RankGradientAnimation.sweptRamp(RankGradientAnimation.stopOf(name.getFirst().style().getColor())));
    }

    @Test
    void piecesOfOneNameShareASweepAndTwoNamesDoNot() {
        RankPresentation gradient = presentation("rank.yggdrasil", "Ygg", 120, 0x123456, 0xFFFFFF);
        List<ComponentTextEditor.Fragment> pieces = ComponentTextEditor.flatten(Component.empty()
                .append(Component.literal("Arc").withStyle(Style.EMPTY.withItalic(true)))
                .append(Component.literal("LeRetour")));

        List<RankGradientAnimation.Sweep> sweeps = RankPaint.recolourName(pieces, 0, 11, gradient, "ArcLeRetour")
                .stream()
                .map(fragment -> RankGradientAnimation.stopOf(fragment.style().getColor()).sweep())
                .toList();
        RankGradientAnimation.Sweep other = RankGradientAnimation.stopOf(
                        RankPaint.colouredName("ArcLeRetour", gradient, Style.EMPTY).getStyle().getColor())
                .sweep();

        assertEquals(2, sweeps.size());
        assertSame(sweeps.getFirst(), sweeps.getLast());
        assertNotSame(sweeps.getFirst(), other);
    }

    @Test
    void switchesAUsernameFromItsSolidIndividualColorToItsGradientRolePalette() {
        RankPresentation presentation = new RankPresentation(
                new DiscordRank("rank.yggdrasil", "Ygg", 120),
                ColorRamp.of(List.of(0x000000, 0xFFFFFF)),
                ColorRamp.of(0xFF00FF));
        TextColor stored = RankPaint.colouredName("Name", presentation, Style.EMPTY.withColor(GUILD_AQUA))
                .getStyle()
                .getColor();
        RankGradientAnimation.Stop stop = RankGradientAnimation.stopOf(stored);

        withPerUserColors(true, () -> {
            assertNull(RankGradientAnimation.sweptRamp(stop), "a solid individual colour is not swept");
            assertEquals(0xFF00FF, RankGradientAnimation.animate(stored).getValue());
        });
        withPerUserColors(false, () -> assertEquals(presentation.roleColors(), RankGradientAnimation.sweptRamp(stop)));
    }

    @Test
    void keepsGradientRegistrationWhenItsFirstStopMatchesTheBaseColor() {
        RankPresentation presentation = new RankPresentation(
                new DiscordRank("rank.treant", "Treant", 102),
                ColorRamp.of(0xFF00FF),
                ColorRamp.of(List.of(0xFFFFFF, 0xFF0000)));
        TextColor stored = RankPaint.colouredName("MrHmar", presentation, Style.EMPTY.withColor(0xFFFFFF))
                .getStyle()
                .getColor();

        assertEquals(0xFFFFFF, stored.getValue());
        withPerUserColors(false, () -> assertEquals(
                0xFF00FF,
                RankGradientAnimation.animate(stored).getValue(),
                "the white first stop must remain a registered gradient colour"));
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

    private static double luminanceOf(int rgb) {
        return 0.2126d * ((rgb >> 16) & 0xFF) / 255d
                + 0.7152d * ((rgb >> 8) & 0xFF) / 255d
                + 0.0722d * (rgb & 0xFF) / 255d;
    }

    private static List<Integer> pillLabelColors(Component pill) {
        return ComponentTextEditor.flatten(pill).stream()
                .filter(fragment -> fragment.text().indexOf(WynnPillGlyphs.TEXT_OFFSET) >= 0)
                .map(fragment -> fragment.style().getColor().getValue())
                .toList();
    }
}
