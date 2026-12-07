package com.seqwawa.seq.chat;

import static com.seqwawa.seq.chat.ChatTestFixtures.BADGE_FONT;
import static com.seqwawa.seq.chat.ChatTestFixtures.BADGE_GEOMETRY;
import static com.seqwawa.seq.chat.ChatTestFixtures.DARK_AQUA;
import static com.seqwawa.seq.chat.ChatTestFixtures.DRUID;
import static com.seqwawa.seq.chat.ChatTestFixtures.GUILD_AQUA;
import static com.seqwawa.seq.chat.ChatTestFixtures.ICON_FONT;
import static com.seqwawa.seq.chat.ChatTestFixtures.ICON_GLYPHS;
import static com.seqwawa.seq.chat.ChatTestFixtures.LEGACY_RED;
import static com.seqwawa.seq.chat.ChatTestFixtures.LEGACY_RESET;
import static com.seqwawa.seq.chat.ChatTestFixtures.SAPLING;
import static com.seqwawa.seq.chat.ChatTestFixtures.guildLine;
import static com.seqwawa.seq.chat.ChatTestFixtures.hoverText;
import static com.seqwawa.seq.chat.ChatTestFixtures.lookup;
import static com.seqwawa.seq.chat.ChatTestFixtures.pillBackgroundColors;
import static com.seqwawa.seq.chat.ChatTestFixtures.presentation;
import static com.seqwawa.seq.chat.ChatTestFixtures.renderedPillBackgroundColors;
import static com.seqwawa.seq.chat.ChatTestFixtures.withSettings;
import static com.seqwawa.seq.chat.ChatTestFixtures.wynncraftGuildLine;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.Setting;
import com.seqwawa.seq.model.RankPresentation;
import com.seqwawa.seq.utils.ComponentTextEditor;
import com.seqwawa.seq.utils.RankGradientAnimation;
import com.seqwawa.seq.utils.WynnPillGlyphs;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.seqwawa.seq.managers.ChatManager;
import com.seqwawa.seq.managers.GuildChatMarkers;
import com.seqwawa.seq.managers.NicknameResolverCache;
import com.seqwawa.seq.managers.IdentityTestSupport;

class GuildLineRewriterTest {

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
    void replacesTheWynncraftGuildRankWithTheLinkedDiscordRank() {
        Component message = guildLine("RECRUITER", "EightySix(ArcLeRetour)", "ArcLeRetour", "=')");

        Component decorated = GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup);

        assertEquals(List.of("sapling"), pillLabels(decorated));
        assertTrue(decorated.getString().contains("EightySix(ArcLeRetour): =')"));
    }

    @Test
    void poisonedPartyCacheCannotGiveAnUnrankedAccountYearnmsDruidRank() {
        IdentityTestSupport.remember("IChooseThou", "Yearnm");
        Component message = guildLine("RECRUIT", "IChooseThou", "IChooseThou", "hello");
        assertSame(message, GuildLineRewriter.decorateGuildChat(
                message, name -> name.equalsIgnoreCase("Yearnm") ? DRUID : null));
    }

    @Test
    void scopedInsertionUsesTheSameAccountAsTheRelay() {
        Component message = guildLine("RECRUIT", "IChooseThou", "Yearnm", "hello");
        assertEquals("Yearnm", ChatManager.parseGuildMessage(
                Component.empty().append(Component.literal("IChooseThou").withStyle(Style.EMPTY.withInsertion("Yearnm")))
                        .append(": hello")).username());
        assertEquals(List.of("druid"), pillLabels(GuildLineRewriter.decorateSupportedChat(
                message, name -> name.equalsIgnoreCase("Yearnm") ? DRUID : null, name -> null,
                true, false, name -> name.equalsIgnoreCase("Yearnm"))));
    }

    @Test
    void cachedUnrankedRealAccountWinsOverRankedItalicNickname() {
        IdentityTestSupport.remember("ArcLeRetour", "IChooseThou");
        Component message = Component.empty()
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUIT") + " "))
                .append(Component.literal("ArcLeRetour").withStyle(Style.EMPTY.withItalic(true)
                        .withInsertion("ArcLeRetour")))
                .append(Component.literal(": hello"));
        assertSame(message, GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));
    }

    @Test
    void unrankedRealAccountHoverOverridesRankedNicknameInsertionAndCache() {
        IdentityTestSupport.remember("ArcLeRetour", "pat_crafter07");
        Style identity = Style.EMPTY.withItalic(true).withInsertion("pat_crafter07")
                .withHoverEvent(new HoverEvent.ShowText(
                        Component.literal("ArcLeRetour's real username is IChooseThou")));
        Component message = Component.empty()
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUIT") + " "))
                .append(Component.literal("ArcLeRetour").withStyle(identity))
                .append(Component.literal(": hello"));
        assertSame(message, GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));
    }

    @Test
    void unrankedExplicitAccountRevealCannotFallThroughToRankedNicknameOrCache() {
        IdentityTestSupport.remember("ArcLeRetour(IChooseThou)", "pat_crafter07");
        Component message = guildLine("RECRUIT", "ArcLeRetour(IChooseThou)", "pat_crafter07", "hello");
        assertSame(message, GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));
    }

    @Test
    void guildColoringRequiresConfirmedSequoiaMembershipEvenForRankedAccounts() {
        Component message = guildLine("RECRUIT", "ArcLeRetour", "ArcLeRetour", "hello");
        assertSame(message, GuildLineRewriter.decorateSupportedChat(
                message, ChatTestFixtures::lookup, ChatTestFixtures::lookup,
                true, false, username -> false));
        assertEquals(List.of("sapling"), pillLabels(GuildLineRewriter.decorateSupportedChat(
                message, ChatTestFixtures::lookup, ChatTestFixtures::lookup,
                true, false, username -> username.equalsIgnoreCase("ArcLeRetour"))));
        assertNull(GuildLineRewriter.guildRank("ArcLeRetour", ChatTestFixtures::lookup, name -> false));
    }

    @Test
    void partyColoringKeepsItsOwnLookupAndDoesNotRequireGuildMembership() {
        Component message = partyLine("ArcLeRetour", "ArcLeRetour", "ready");
        Component decorated = GuildLineRewriter.decorateSupportedChat(
                message, name -> null, ChatTestFixtures::lookup, true, true, name -> false);
        assertEquals(message.getString(), decorated.getString());
        assertEquals(0x4CB4FA, colorOfFragmentContaining(ComponentTextEditor.flatten(decorated), "ArcLeRetour"));
    }

    @Test
    void partyNicknameMatchingAnotherAccountUsesNunotsRole() {
        for (String apostrophe : List.of("'", "\u2019")) {
            IdentityTestSupport.remember("Reyzhia", "reyzhia");
            Style name = Style.EMPTY.withColor(PARTY_SPEAKER_GOLD).withItalic(true).withInsertion("reyzhia")
                    .withHoverEvent(new HoverEvent.ShowText(
                            Component.literal("Reyzhia" + apostrophe + "s real name is nunot")));
            Component message = Component.empty()
                    .append(Component.literal(PARTY_ICON_GLYPHS + " ").withStyle(Style.EMPTY.withColor(PARTY_YELLOW)))
                    .append(Component.literal("Reyzhia").withStyle(name))
                    .append(Component.literal(": hello").withStyle(Style.EMPTY.withColor(PARTY_YELLOW)));

            Component decorated = GuildLineRewriter.decoratePartyChat(
                    message, username -> username.equalsIgnoreCase("nunot") ? SAPLING : DRUID);

            assertEquals(message.getString(), decorated.getString());
            assertEquals(0x4CB4FA, colorOfFragmentContaining(ComponentTextEditor.flatten(decorated), "Reyzhia"));
            assertSame(message, GuildLineRewriter.decoratePartyChat(
                    message, username -> username.equalsIgnoreCase("reyzhia") ? DRUID : null));
        }
    }

    @Test
    void partyColorIgnoresAnInheritedHoverDescribingAnotherPlayer() {
        Component message = Component.empty().withStyle(Style.EMPTY.withHoverEvent(new HoverEvent.ShowText(
                        Component.literal("OtherNick's real name is RaidKeeper"))))
                .append(Component.literal(PARTY_ICON_GLYPHS + " ").withStyle(Style.EMPTY.withColor(PARTY_YELLOW)))
                .append(Component.literal("GaztheCat").withStyle(Style.EMPTY.withInsertion("GaztheCat")))
                .append(Component.literal(": hello OtherNick"));

        Component decorated = GuildLineRewriter.decoratePartyChat(
                message, username -> username.equalsIgnoreCase("GaztheCat") ? SAPLING : DRUID);

        assertEquals(0x4CB4FA, colorOfFragmentContaining(ComponentTextEditor.flatten(decorated), "GaztheCat"));
    }

    @Test
    void unresolvedSpacedPartyNicknameCannotBorrowAnInheritedHoverIdentity() {
        Component message = Component.empty().withStyle(Style.EMPTY.withHoverEvent(new HoverEvent.ShowText(
                        Component.literal("OtherNick's real name is RaidKeeper"))))
                .append(Component.literal(PARTY_ICON_GLYPHS + " ").withStyle(Style.EMPTY.withColor(PARTY_YELLOW)))
                .append(Component.literal("Some Nick"))
                .append(Component.literal(": hello OtherNick"));

        assertSame(message, GuildLineRewriter.decoratePartyChat(
                message, username -> username.equalsIgnoreCase("RaidKeeper") ? DRUID : null));
    }

    @Test
    void realAccountHoverWinsWhenInsertionContainsOnlyTheNickname() {
        Component message = Component.empty()
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUIT") + " "))
                .append(Component.literal("Burger").withStyle(Style.EMPTY.withInsertion("Burger")
                        .withHoverEvent(new HoverEvent.ShowText(
                                Component.literal("Burger's real username is pat_crafter07")))))
                .append(Component.literal(": hello"));
        assertEquals(List.of("druid"), pillLabels(GuildLineRewriter.decorateGuildChat(
                message, ChatTestFixtures::lookup)));
    }

    @Test
    void canKeepTheWynncraftRankOnTheColoredPill() {
        Setting.BooleanSetting previous = SeqClient.showDiscordRankPillsSetting;
        try {
            SeqClient.showDiscordRankPillsSetting =
                    new Setting.BooleanSetting("show_discord_rank_pills", "chat", false);

            Component decorated = GuildLineRewriter.decorateGuildChat(
                    guildLine("RECRUITER", "ArcLeRetour", "ArcLeRetour", "hi"),
                    ChatTestFixtures::lookup);

            assertEquals(List.of("recruiter"), pillLabels(decorated));
            assertEquals("Sequoia rank: Sapling", hoverText(decorated));
        } finally {
            SeqClient.showDiscordRankPillsSetting = previous;
        }
    }

    @Test
    void guildPillContainingPartyGlyphStillUsesGuildDecoration() {
        Component message = Component.empty()
                .append(Component.literal(CONTINUATION_GLYPHS)
                        .withStyle(Style.EMPTY.withFont(ICON_FONT).withColor(GUILD_AQUA)))
                .append(Component.literal(" ").withStyle(Style.EMPTY.withColor(GUILD_AQUA)))
                .append(Component.literal(ALTERNATE_GUILD_PILL)
                        .withStyle(Style.EMPTY.withFont(BADGE_FONT).withColor(GUILD_AQUA)))
                .append(Component.literal(" ").withStyle(Style.EMPTY.withColor(GUILD_AQUA)))
                .append(Component.literal("Regret")
                        .withStyle(Style.EMPTY.withColor(DARK_AQUA).withInsertion("Regret")))
                .append(Component.literal(":").withStyle(Style.EMPTY.withColor(DARK_AQUA)))
                .append(Component.literal(" oh nvm").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        boolean partyCandidate = GuildLineRewriter.isPartyChatCandidate(message);
        Component decorated = GuildLineRewriter.decorateSupportedChat(
                message,
                candidate -> candidate.equalsIgnoreCase("Regret") ? SAPLING : null,
                WynnPillGlyphs.containsPill(message.getString()),
                partyCandidate);

        assertFalse(partyCandidate, "a glyph inside the guild pill is not a party marker");
        assertEquals(List.of("sapling"), pillLabels(decorated));
        assertFalse(decorated.getString().contains(ALTERNATE_GUILD_PILL));
        assertTrue(decorated.getString().contains("Regret: oh nvm"));
    }

    @Test
    void keepsShiftClickInsertionOfTheSpeakerName() {
        Component decorated = GuildLineRewriter.decorateGuildChat(
                guildLine("RECRUITER", "EightySix(ArcLeRetour)", "ArcLeRetour", "hi"), ChatTestFixtures::lookup);

        assertTrue(ComponentTextEditor.flatten(decorated).stream()
                .anyMatch(fragment -> "ArcLeRetour".equals(fragment.style().getInsertion())));
    }

    @Test
    void resolvesSpeakersThatChatUnderTheirPlainUsername() {
        Component message = guildLine("RECRUIT", "ArcLeRetour", null, "no nickname here");

        assertEquals(List.of("sapling"), pillLabels(GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup)));
    }

    @Test
    void leavesTheLineAloneWhenTheSpeakerHasNoLinkedRank() {
        Component message = guildLine("RECRUITER", "SomeoneElse", "SomeoneElse", "hello");

        assertSame(message, GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));
    }

    @Test
    void leavesNonGuildPillsSuchAsAccountRanksAlone() {
        Component message = guildLine("CHAMPION", "ArcLeRetour", "ArcLeRetour", "trading");

        assertSame(message, GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));
    }

    @Test
    void ignoresPlayersMentionedInsideTheMessageBody() {
        Component message = Component.empty()
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUITER") + " "))
                .append(Component.literal("SomeoneElse").withStyle(Style.EMPTY.withInsertion("SomeoneElse")))
                .append(Component.literal(": ping "))
                .append(Component.literal("ArcLeRetour").withStyle(Style.EMPTY.withInsertion("ArcLeRetour")));

        assertSame(message, GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));
    }

    @Test
    void readsGuildRanksEvenWhenTheBadgeCarriesAStrayGlyph() {
        assertEquals("recruiter", GuildLineRewriter.guildRankOf("xrecruiter"));
        assertEquals("recruiter", GuildLineRewriter.guildRankOf("RECRUITER"));
        assertEquals("recruit", GuildLineRewriter.guildRankOf("recruit"));
        assertNull(GuildLineRewriter.guildRankOf("champion"));
        assertNull(GuildLineRewriter.guildRankOf(null));
    }

    @Test
    void showsTheRankDecodedFromACapturedLayeredBadge() {
        Component message = Component.empty()
                .append(Component.literal("[23:38:16] "))
                .append(Component.literal(layeredGuildRankPill("chief", 0xCFFE2) + " "))
                .append(Component.literal("ArcLeRetour")
                        .withStyle(Style.EMPTY.withColor(GUILD_AQUA).withInsertion("ArcLeRetour")))
                .append(Component.literal(": hi").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        Component decorated =
                GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup);

        assertEquals("In-game rank: Chief", hoverText(decorated));
    }

    @Test
    void leavesOurOwnBridgeLineAloneWhenItComesBackForDecoration() {
        // Only the most recent bridged line is remembered by identity, so an earlier one
        // can reach the decorator. Our marker sits in the same private-use block as
        // Wynncraft's badges and the line carries guild aqua, which is exactly what the
        // position fallback looks for: it would replace our own marker with a pill.
        Component bridged = Component.empty()
                .append(Component.literal(BridgeLines.BRIDGE_ICON_GLYPH + " ")
                        .withStyle(Style.EMPTY.withColor(GUILD_AQUA)))
                .append(Component.literal("ArcLeRetour")
                        .withStyle(Style.EMPTY.withColor(GUILD_AQUA).withInsertion("ArcLeRetour")))
                .append(Component.literal(": hi").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        assertSame(
                bridged, GuildLineRewriter.decorateGuildChat(bridged, ChatTestFixtures::lookup));
    }

    @Test
    void keepsAnInsigniaItAlreadyInsertedInsteadOfEatingIt() {
        // A decorated line carries our insignia just before the ':'. Re-decorating must
        // not treat that glyph as part of a Wynncraft badge.
        Component decorated = Component.empty()
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUITER") + " "))
                .append(Component.literal("ArcLeRetour")
                        .withStyle(Style.EMPTY.withColor(GUILD_AQUA).withInsertion("ArcLeRetour")))
                .append(Component.literal(""))
                .append(Component.literal(": hi").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        String result = GuildLineRewriter.decorateGuildChat(
                        decorated, ChatTestFixtures::lookup)
                .getString();

        assertTrue(result.contains(""), "the insignia must survive: " + describe(result));
    }

    @Test
    void leavesUnknownPrivateUsePillsAlone() {
        // Unknown private-use glyphs can belong to another channel or system marker.
        Component message = Component.empty()
                .append(Component.literal("\uE07A\uE0FF\uE07B "))
                .append(Component.literal("ArcLeRetour").withStyle(Style.EMPTY.withInsertion("ArcLeRetour")))
                .append(Component.literal(": selling stuff"));

        assertSame(message, GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));
    }

    @Test
    void configuredGuildColorDoesNotRecolorUnknownPill() {
        Setting.ColorSetting previous = SeqClient.inGameGuildChatTextColorSetting;
        try {
            SeqClient.inGameGuildChatTextColorSetting =
                    new Setting.ColorSetting("in_game_guild_chat_text_color", "chat", 0xA1B2C3);
            Component message = wynncraftGuildLine("UNKNOWN", "EightySix", "ArcLeRetour", "hello");

            assertSame(message, GuildLineRewriter.decorateGuildChat(message));
        } finally {
            SeqClient.inGameGuildChatTextColorSetting = previous;
        }
    }

    @Test
    void leavesPartyFinderSystemMessagesWithLaterGuildAquaAlone() {
        // Captured Party Finder prefix. Its private-use icon looks like an unreadable
        // badge, while the activity name later in the line can be guild aqua. Only a
        // decoded guild-rank pill may trigger decoration, regardless of inherited
        // player metadata on the system label.
        Component message = Component.empty()
                .append(Component.literal("󏿼󏿿󏿾 Party Finder: ")
                        .withStyle(Style.EMPTY.withColor(0xAA00AA).withInsertion("pat_crafter07")))
                .append(Component.literal("Hey theoplegends, over here! Join the ")
                        .withStyle(Style.EMPTY.withColor(0xFF55FF)))
                .append(Component.literal("The Nameless Anomaly").withStyle(Style.EMPTY.withColor(GUILD_AQUA)))
                .append(Component.literal(" queue and match up with 2 other players!")
                        .withStyle(Style.EMPTY.withColor(0xFF55FF)));

        assertSame(message, GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));
    }

    @Test
    void leavesTheSeparatingSpaceInTheDefaultFont() {
        // In the marker's font there is no space glyph, so inheriting it would draw
        // Minecraft's missing-character box right next to the logo.
        List<ComponentTextEditor.Fragment> fragments =
                ComponentTextEditor.flatten(BridgeLines.bridgePrefix());

        ComponentTextEditor.Fragment space = fragments.getLast();
        assertEquals(" ", space.text());
        assertEquals(FontDescription.DEFAULT, space.style().getFont());
    }

    @Test
    void capturesOnlyTheMarkerFontAndNotAModsTimestamp() {
        GuildLineRewriter.decorateGuildChat(
                wynncraftGuildLine("RECRUITER", "EightySix", "ArcLeRetour", "t"),
                ChatTestFixtures::lookup);

        assertNotNull(GuildChatMarkers.arrow());
        assertEquals(ICON_GLYPHS, GuildChatMarkers.arrow().glyphs());
        assertEquals(ICON_FONT, GuildChatMarkers.arrow().style().getFont());
    }

    @Test
    void keepsTheGuildIconAndItsFontUntouched() {
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                GuildLineRewriter.decorateGuildChat(
                        wynncraftGuildLine("RECRUITER", "EightySix", "ArcLeRetour", "t"),
                        ChatTestFixtures::lookup));

        ComponentTextEditor.Fragment icon = fragments.stream()
                .filter(fragment -> fragment.text().contains(ICON_GLYPHS))
                .findFirst()
                .orElseThrow(() -> new AssertionError("the guild icon must survive"));
        assertEquals(ICON_FONT, icon.style().getFont(), "and keep the font that renders it");
    }

    @Test
    void clearsEveryFragmentDrawnInTheBadgeFont() {
        // Badge geometry is negative space: a surviving piece drags the rest of the
        // line left rather than merely showing.
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                GuildLineRewriter.decorateGuildChat(
                        wynncraftGuildLine("RECRUITER", "EightySix", "ArcLeRetour", "t"),
                        ChatTestFixtures::lookup));

        assertTrue(
                fragments.stream().noneMatch(fragment -> BADGE_FONT.equals(fragment.style().getFont())),
                "nothing in the badge font may remain");
        assertFalse(ComponentTextEditor.textOf(fragments).contains(BADGE_GEOMETRY));
    }

    @Test
    void drawsTheNewPillInTheDefaultFont() {
        // The badge font has no glyphs for these codepoints; inheriting it would
        // collapse the pill to no width.
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                GuildLineRewriter.decorateGuildChat(
                        wynncraftGuildLine("RECRUITER", "EightySix", "ArcLeRetour", "t"),
                        ChatTestFixtures::lookup));

        List<ComponentTextEditor.Fragment> pillFragments = fragments.stream()
                .filter(fragment -> fragment.text().indexOf(WynnPillGlyphs.CORNER_LEFT) >= 0
                        || fragment.text().indexOf(WynnPillGlyphs.BACKGROUND) >= 0)
                .toList();

        assertFalse(pillFragments.isEmpty(), "the new pill must be there");
        pillFragments.forEach(fragment ->
                assertEquals(FontDescription.DEFAULT, fragment.style().getFont(), "pill glyph font"));
    }

    @Test
    void keepsAPrecedingTimestampWhenTheBadgeSharesTheDefaultFont() {
        // A bridged line: pill and timestamp are both in the default font, so the
        // font boundary alone would run back over the timestamp.
        Component message = Component.empty()
                .append(Component.literal("[19:40:06] "))
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUITER") + " "))
                .append(Component.literal("ArcLeRetour")
                        .withStyle(Style.EMPTY.withColor(GUILD_AQUA).withInsertion("ArcLeRetour")))
                .append(Component.literal(": aadz").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        String decorated = GuildLineRewriter.decorateGuildChat(
                        message, ChatTestFixtures::lookup)
                .getString();

        assertTrue(decorated.startsWith("[19:40:06] "), "the timestamp must survive: " + decorated);
        assertEquals(List.of("sapling"), pillLabels(Component.literal(decorated)));
    }

    @Test
    void glyphRunStartNeverCrossesVisibleText() {
        String text = "[19:40:06] " + WynnPillGlyphs.encodePlainPill("RECRUITER") + " Name: hi";
        int badgeStart = text.indexOf(WynnPillGlyphs.CORNER_LEFT);

        assertEquals(badgeStart, GuildLineRewriter.glyphRunStart(text, badgeStart));
    }

    @Test
    void keepsTheTimestampAndTheMessageIntact() {
        String decorated = GuildLineRewriter.decorateGuildChat(
                        wynncraftGuildLine("RECRUITER", "EightySix", "ArcLeRetour", "t"),
                        ChatTestFixtures::lookup)
                .getString();

        assertTrue(decorated.startsWith("[19:25:32] " + ICON_GLYPHS + " "), decorated);
        assertTrue(decorated.endsWith(" EightySix" + LEGACY_RED + "(ArcLeRetour)" + LEGACY_RESET + ": t"), decorated);
    }

    @Test
    void stopsRecolouringAtTheLegacyCodeThatOpensTheNickReveal() {
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                GuildLineRewriter.decorateGuildChat(
                        wynncraftGuildLine("RECRUITER", "EightySix", "ArcLeRetour", "t"),
                        ChatTestFixtures::lookup));

        assertEquals(0x4CB4FA, colorOfFragmentContaining(fragments, "EightySix"));
        assertEquals(
                DARK_AQUA,
                colorOfFragmentContaining(fragments, LEGACY_RED + "(ArcLeRetour)"),
                "the reveal keeps the styling it arrived with, its own §c doing the rest");
    }

    @Test
    void speakerNameEndStopsAtTheFirstLegacyCode() {
        String text = "  EightySix" + LEGACY_RED + "(ArcLeRetour)" + LEGACY_RESET + ": t";
        int colon = text.indexOf(':');

        assertEquals(
                text.indexOf(LEGACY_RED),
                GuildLineRewriter.speakerNameEnd(
                        ComponentTextEditor.flatten(Component.literal(text)), text, 2, colon, "ArcLeRetour"));
    }

    @Test
    void leavesExactlyOneSpaceBetweenThePillAndTheName() {
        Component decorated = GuildLineRewriter.decorateGuildChat(
                guildLine("RECRUITER", "ArcLeRetour", "ArcLeRetour", "hi"), ChatTestFixtures::lookup);

        assertTrue(decorated.getString().endsWith(" ArcLeRetour: hi"));
        assertFalse(decorated.getString().contains("  ArcLeRetour"), "no doubled space");
    }

    @Test
    void paintsTheSpeakerNameWithTheirRankColour() {
        Component decorated = GuildLineRewriter.decorateGuildChat(
                guildLine("RECRUITER", "ArcLeRetour", "ArcLeRetour", "hi"), ChatTestFixtures::lookup);

        assertEquals(
                0x4CB4FA,
                ComponentTextEditor.flatten(decorated).stream()
                        .filter(fragment -> fragment.text().contains("ArcLeRetour"))
                        .findFirst()
                        .orElseThrow()
                        .style()
                        .getColor()
                        .getValue());
    }

    @Test
    void paintsPartyChatSpeakerWithoutAddingARankPill() {
        Component message = partyLine("ArcLeRetour", "ArcLeRetour", "ready");
        assertTrue(
                WynnPillGlyphs.containsPill(message.getString()),
                "the party marker overlaps the broad guild pill pre-check");

        Component decorated = GuildLineRewriter.decorateSupportedChat(
                message, ChatTestFixtures::lookup, true, true);
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(decorated);

        assertEquals(message.getString(), decorated.getString());
        assertTrue(WynnPillGlyphs.findPills(decorated.getString()).isEmpty());
        assertEquals(0x4CB4FA, colorOfFragmentContaining(fragments, "ArcLeRetour"));
        assertEquals(PARTY_YELLOW, colorOfFragmentContaining(fragments, "ready"));
    }

    @Test
    void partyChatColoringCanBeDisabledIndependently() {
        Setting.BooleanSetting previous = SeqClient.colorPartyChatSetting;
        Component message = partyLine("ArcLeRetour", "ArcLeRetour", "ready");
        try {
            SeqClient.colorPartyChatSetting = new Setting.BooleanSetting("color_party_chat", "chat", false);

            Component decorated = GuildLineRewriter.decorateSupportedChat(
                    message, ChatTestFixtures::lookup, true, true);

            assertSame(message, decorated);
        } finally {
            SeqClient.colorPartyChatSetting = previous;
        }
    }

    @Test
    void paintsPartySpeakerWhenWynncraftUsesItsGenericChatMarker() {
        Component message = partyLine(CONTINUATION_GLYPHS, "ArcLeRetour", "ArcLeRetour", "ready");

        Component decorated =
                GuildLineRewriter.decoratePartyChat(message, ChatTestFixtures::lookup);

        assertEquals(
                0x4CB4FA,
                colorOfFragmentContaining(ComponentTextEditor.flatten(decorated), "ArcLeRetour"));
        assertTrue(WynnPillGlyphs.findPills(decorated.getString()).isEmpty());
    }

    @Test
    void partyUsernameColorCanBeDisabledWithoutRebuildingTheMessage() {
        withRankColoring(true, false, () -> {
            Component decorated = GuildLineRewriter.decoratePartyChat(
                    partyLine("ArcLeRetour", "ArcLeRetour", "ready"),
                    ChatTestFixtures::lookup);
            TextColor storedNameColor = ComponentTextEditor.flatten(decorated).stream()
                    .filter(fragment -> fragment.text().contains("ArcLeRetour"))
                    .findFirst()
                    .orElseThrow()
                    .style()
                    .getColor();

            assertEquals(0x4CB4FA, storedNameColor.getValue());
            assertEquals(PARTY_SPEAKER_GOLD, RankGradientAnimation.animate(storedNameColor).getValue());
        });
    }

    @Test
    void leavesYellowNonPartyMessagesAlone() {
        Component message = Component.literal("ArcLeRetour: ready")
                .withStyle(Style.EMPTY.withColor(PARTY_YELLOW));

        assertSame(
                message,
                GuildLineRewriter.decoratePartyChat(message, ChatTestFixtures::lookup));
    }

    @Test
    void leavesUnlinkedPartySpeakersAlone() {
        Component message = partyLine("SomeoneElse", "SomeoneElse", "ready");

        assertSame(
                message,
                GuildLineRewriter.decoratePartyChat(message, ChatTestFixtures::lookup));
    }

    @Test
    void canColorTheRankPillWithoutColoringTheUsername() {
        withRankColoring(true, false, () -> {
            Component decorated = GuildLineRewriter.decorateGuildChat(
                    guildLine("RECRUITER", "ArcLeRetour", "ArcLeRetour", "hi"),
                    ChatTestFixtures::lookup);
            List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(decorated);

            assertEquals(0x4CB4FA, pillBackgroundColors(decorated).getFirst());
            TextColor storedNameColor = fragments.stream()
                    .filter(fragment -> fragment.text().contains("ArcLeRetour"))
                    .findFirst()
                    .orElseThrow()
                    .style()
                    .getColor();
            assertEquals(0x4CB4FA, storedNameColor.getValue(), "the role color remains available to turn back on");
            assertNull(RankGradientAnimation.animate(storedNameColor), "rendering restores the inherited base color");
        });
    }

    @Test
    void canColorTheUsernameWithoutColoringTheRankPill() {
        withRankColoring(false, true, () -> {
            Component decorated = GuildLineRewriter.decorateGuildChat(
                    guildLine("RECRUITER", "ArcLeRetour", "ArcLeRetour", "hi"),
                    ChatTestFixtures::lookup);
            List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(decorated);

            assertEquals(GUILD_AQUA, renderedPillBackgroundColors(decorated).getFirst());
            assertEquals(0x4CB4FA, colorOfFragmentContaining(fragments, "ArcLeRetour"));
        });
    }

    @Test
    void uncoloredNativeRankPillRestoresTheConfiguredChatColor() {
        Setting.ColorSetting previous = SeqClient.inGameGuildChatTextColorSetting;
        try {
            SeqClient.inGameGuildChatTextColorSetting =
                    new Setting.ColorSetting("in_game_guild_chat_text_color", "chat", 0xA1B2C3);
            withRankColoring(false, true, () -> {
                Component decorated = GuildLineRewriter.decorateGuildChat(
                        wynncraftGuildLine("RECRUITER", "EightySix", "ArcLeRetour", "hi"),
                        ChatTestFixtures::lookup);

                assertEquals(0xA1B2C3, renderedPillBackgroundColors(decorated).getFirst());
                assertEquals(
                        0x4CB4FA, pillBackgroundColors(decorated).getFirst(), "the role color can be restored live");
            });
        } finally {
            SeqClient.inGameGuildChatTextColorSetting = previous;
        }
    }

    @Test
    void uncoloredBridgeUsernamePreservesItsCallerSuppliedStyle() {
        withRankColoring(true, false, () -> {
            Style original = Style.EMPTY.withColor(0xABCDEF).withInsertion("ArcLeRetour");

            List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                    RankPaint.colouredName("ArcLeRetour", SAPLING, original));

            assertEquals(1, fragments.size());
            TextColor storedColor = fragments.getFirst().style().getColor();
            assertEquals(0x4CB4FA, storedColor.getValue());
            assertEquals(0xABCDEF, RankGradientAnimation.animate(storedColor).getValue());
            assertEquals("ArcLeRetour", fragments.getFirst().style().getInsertion());
        });
    }

    @Test
    void paintsNativeGuildMessageBodyWithConfiguredColorEvenWhenRanksAreDisabled() {
        Setting.BooleanSetting previousRanks = SeqClient.showDiscordRanksSetting;
        Setting.ColorSetting previousTextColor = SeqClient.inGameGuildChatTextColorSetting;
        try {
            SeqClient.showDiscordRanksSetting = new Setting.BooleanSetting("show_discord_ranks", "chat", false);
            SeqClient.inGameGuildChatTextColorSetting =
                    new Setting.ColorSetting("in_game_guild_chat_text_color", "chat", 0xA1B2C3);

            Component decorated = GuildLineRewriter.decorateGuildChat(
                    wynncraftGuildLine("RECRUITER", "EightySix", "ArcLeRetour", "hello"));
            List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(decorated);

            assertEquals(0xA1B2C3, colorOfFragmentContaining(fragments, "hello"));
            assertEquals(DARK_AQUA, colorOfFragmentContaining(fragments, "EightySix"));
        } finally {
            SeqClient.showDiscordRanksSetting = previousRanks;
            SeqClient.inGameGuildChatTextColorSetting = previousTextColor;
        }
    }

    @Test
    void keepsNativeMultilineGuildRailAquaWhileRecoloringMessageText() {
        Component message = wynncraftGuildLine("RECRUITER", "EightySix", "ArcLeRetour", "first line")
                .copy()
                .append(Component.literal("\n"))
                .append(Component.literal(CONTINUATION_GLYPHS)
                        .withStyle(Style.EMPTY.withFont(ICON_FONT).withColor(GUILD_AQUA)))
                .append(Component.literal(" second line").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        Component decorated = GuildLineRewriter.recolourGuildMessageText(
                message, TextColor.fromRgb(0xA1B2C3));
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(decorated);

        assertEquals(0xA1B2C3, colorOfFragmentContaining(fragments, "first line"));
        assertEquals(GUILD_AQUA, colorOfFragmentContaining(fragments, CONTINUATION_GLYPHS));
        assertEquals(0xA1B2C3, colorOfFragmentContaining(fragments, "second line"));
    }

    @Test
    void leavesAmbiguousUsernameSlashNicknameAloneWithoutAccountMetadata() {
        Component message = guildLine("RECRUITER", "ArcLeRetour/EightySix", null, "hi");

        Component decorated =
                GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup);

        assertSame(message, decorated);
    }

    @Test
    void leavesAmbiguousNicknameFirstSlashNamesAloneWithoutAccountMetadata() {
        // A matching rank cannot prove which half names the actual account.
        Component message = guildLine("RECRUITER", "EightySix/ArcLeRetour", null, "hi");

        assertSame(message, GuildLineRewriter.decorateGuildChat(
                message, ChatTestFixtures::lookup));
    }

    @Test
    void preservesParenthesizedRevealTextColourAndNicknameStyle() {
        for (String separator : List.of("", " ")) {
            Style nickname = Style.EMPTY.withItalic(true).withInsertion("cat").withHoverEvent(
                    new HoverEvent.ShowText(Component.literal("cat's real name is catsfield")));
            Component original = Component.empty()
                    .append(WynnPillGlyphs.encodePlainPill("STRATEGIST") + " ")
                    .append(Component.literal("cat").withStyle(nickname))
                    .append(Component.literal(separator + "(catsfield)").withStyle(Style.EMPTY.withColor(0xFF5555)))
                    .append(": test");
            Component decorated = GuildLineRewriter.decorateGuildChat(original,
                    account -> account.equals("catsfield") ? DRUID : null);
            assertEquals(List.of("druid"), pillLabels(decorated));
            assertTrue(decorated.getString().endsWith("cat" + separator + "(catsfield): test"));
            var fragments = ComponentTextEditor.flatten(decorated);
            assertEquals(0xFF5555, colorOfFragmentContaining(fragments, "(catsfield)"));
            assertTrue(fragments.stream().filter(fragment -> "catsfield".equals(fragment.style().getInsertion()))
                    .allMatch(fragment -> fragment.style().isItalic()));
        }
    }

    @Test
    void preservesWynntilsRevealedPairsWhileDecoratingTheRealAccount() {
        for (String display : List.of("catsfield/cat", "cat/catsfield")) {
            Style identity = Style.EMPTY.withInsertion("cat").withItalic(true).withHoverEvent(
                    new HoverEvent.ShowText(Component.literal("§fcatsfield§7's nickname is §fcat")));
            Component original = Component.empty()
                    .append(WynnPillGlyphs.encodePlainPill("STRATEGIST") + " ")
                    .append(Component.literal(display).withStyle(identity)).append(": test");
            Component decorated = GuildLineRewriter.decorateGuildChat(original,
                    account -> account.equals("catsfield") ? DRUID : null);
            assertEquals(List.of("druid"), pillLabels(decorated));
            assertTrue(decorated.getString().endsWith(display + ": test"));
            var name = ComponentTextEditor.flatten(decorated).stream()
                    .filter(fragment -> "catsfield".equals(fragment.style().getInsertion())).toList();
            assertEquals(display, name.stream().map(ComponentTextEditor.Fragment::text).reduce("", String::concat));
            assertTrue(name.stream().allMatch(fragment -> identity.getHoverEvent().equals(fragment.style().getHoverEvent())));
        }
    }

    @Test
    void resolvesTheLoggedUsernameSlashSpacedClassNickname() {
        Component message = guildLine("RECRUITER", "pat_crafter07/I Burger", null, "test");

        Component decorated =
                GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup);
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(decorated);

        assertEquals(List.of("druid"), pillLabels(decorated));
        assertEquals(0xD7BCEA, colorOfFragmentContaining(fragments, "pat_crafter07"));
        assertEquals(0xD7BCEA, colorOfFragmentContaining(fragments, "I Burger"));
        assertTrue(decorated.getString().contains("pat_crafter07/I Burger: test"));
    }

    @Test
    void colorsAnUnrevealedSpacedNicknameResolvedFromItsRealUsernameHover() {
        Style nicknameStyle = Style.EMPTY
                .withColor(DARK_AQUA)
                .withHoverEvent(new HoverEvent.ShowText(
                        Component.literal("§fI Burger§7's real username is §fpat_crafter07")));
        Component message = Component.empty()
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUITER") + " "))
                .append(Component.literal("I Burger").withStyle(nicknameStyle))
                .append(Component.literal(": test").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        Component decorated =
                GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup);
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(decorated);

        assertEquals(List.of("druid"), pillLabels(decorated));
        assertEquals(0xD7BCEA, colorOfFragmentContaining(fragments, "I Burger"));
        assertTrue(decorated.getString().contains("I Burger: test"));
    }

    @Test
    void colorsAscendedNunotWhenMetadataResolvesItsEmbeddedUsernameFirst() {
        Style nicknameStyle = Style.EMPTY.withColor(DARK_AQUA).withInsertion("nunot");
        Component message = Component.empty()
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUITER") + " "))
                .append(Component.literal("Ascended nunot").withStyle(nicknameStyle))
                .append(Component.literal(": test").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        RankPresentation nunotRank = presentation("rank.sprite", "Sprite", 84, 0xFF007B, 0xC54FA3);
        Component decorated = GuildLineRewriter.decorateGuildChat(
                message, candidate -> candidate.equalsIgnoreCase("nunot") ? nunotRank : null);
        List<ComponentTextEditor.Fragment> name = ComponentTextEditor.flatten(decorated).stream()
                .filter(fragment -> "nunot".equals(fragment.style().getInsertion()))
                .toList();

        assertEquals("Ascended nunot", name.stream().map(ComponentTextEditor.Fragment::text).reduce("", String::concat));
        assertEquals(0xFF007B, name.getFirst().style().getColor().getValue());
        assertEquals(0xC54FA3, name.getLast().style().getColor().getValue());
    }

    @Test
    void colorsNicknamesContainingTheAccountNameAcrossTheirWholeGradient() {
        RankPresentation rank = presentation("rank.druid", "Druid", 92, 0xFF0000, 0x0000FF);
        for (String nickname : List.of("reyzhianator", "SuperReYzHiA", "xxreyzhiaxx", "reyzhia_2")) {
            Style style = Style.EMPTY.withColor(DARK_AQUA).withItalic(true)
                    .withHoverEvent(new HoverEvent.ShowText(
                            Component.literal(nickname + "'s real username is reyzhia")));
            Component message = Component.empty()
                    .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUITER") + " "))
                    .append(Component.literal(nickname).withStyle(style))
                    .append(Component.literal(": test").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

            Component decorated = GuildLineRewriter.decorateGuildChat(
                    message, candidate -> candidate.equalsIgnoreCase("reyzhia") ? rank : null);
            List<ComponentTextEditor.Fragment> name = ComponentTextEditor.flatten(decorated).stream()
                    .filter(fragment -> "reyzhia".equals(fragment.style().getInsertion()))
                    .toList();

            assertEquals(nickname, name.stream().map(ComponentTextEditor.Fragment::text)
                    .reduce("", String::concat), nickname);
            assertEquals(0xFF0000, name.getFirst().style().getColor().getValue());
            assertEquals(0x0000FF, name.getLast().style().getColor().getValue());
            assertTrue(name.stream().allMatch(fragment -> fragment.style().isItalic()));
            assertTrue(name.stream().allMatch(fragment -> style.getHoverEvent().equals(fragment.style().getHoverEvent())));
            assertTrue(decorated.getString().endsWith(nickname + ": test"));
        }
    }

    @Test
    void nicknameTokenBoundariesIgnoreComponentStyleSplits() {
        Component message = Component.empty()
                .append(Component.literal("  "))
                .append(Component.literal("reyzhia").withStyle(Style.EMPTY.withItalic(true)))
                .append(Component.literal("nator").withStyle(Style.EMPTY.withBold(true)))
                .append(Component.literal(": test"));
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(message);
        String text = ComponentTextEditor.textOf(fragments);

        assertEquals(text.indexOf(':'), GuildLineRewriter.speakerNameEnd(
                fragments, text, 2, text.indexOf(':'), "reyzhia"));
    }

    @Test
    void colorsTheNicknameContainingTheAccountNameButPreservesItsSeparateReveal() {
        for (String reveal : List.of("(reyzhia)", "[ReYzHiA]")) {
            Component message = Component.empty()
                    .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUITER") + " "))
                    .append(Component.literal("reyzhianator")
                            .withStyle(Style.EMPTY.withColor(DARK_AQUA).withInsertion("reyzhia")))
                    .append(Component.literal(reveal).withStyle(Style.EMPTY.withColor(0xFF5555)))
                    .append(Component.literal(": test").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));
            Component decorated = GuildLineRewriter.decorateGuildChat(
                    message, candidate -> candidate.equalsIgnoreCase("reyzhia") ? DRUID : null);
            List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(decorated);

            assertEquals(0xD7BCEA, colorOfFragmentContaining(fragments, "reyzhianator"));
            assertEquals(0xFF5555, colorOfFragmentContaining(fragments, reveal));
        }
    }

    @Test
    void resolvesAUsernameAfterASpacedClassNickname() {
        Component message = guildLine("RECRUITER", "I Burger/pat_crafter07", null, "test");

        assertEquals(
                List.of("druid"),
                pillLabels(GuildLineRewriter.decorateGuildChat(
                        message, ChatTestFixtures::lookup)));
    }

    @Test
    void recolorsTheCompleteSlashSeparatedDisplayName() {
        String text = "  ArcLeRetour/EightySix: hi";
        int colon = text.indexOf(':');

        assertEquals(
                text.indexOf(':'),
                GuildLineRewriter.speakerNameEnd(
                        ComponentTextEditor.flatten(Component.literal(text)), text, 2, colon, "ArcLeRetour"));
    }

    @Test
    void leavesTheNickRevealInItsOwnColour() {
        Component message = Component.empty()
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUITER") + " "))
                .append(Component.literal("EightySix")
                        .withStyle(Style.EMPTY.withColor(GUILD_AQUA).withInsertion("ArcLeRetour")))
                .append(Component.literal("(ArcLeRetour)").withStyle(Style.EMPTY.withColor(0xFF5555)))
                .append(Component.literal(": hi").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));

        assertEquals(0x4CB4FA, colorOfFragmentContaining(fragments, "EightySix"));
        assertEquals(0xFF5555, colorOfFragmentContaining(fragments, "(ArcLeRetour)"));
    }

    @Test
    void leavesTheNickRevealAloneEvenWhenItIsNotParenthesised() {
        // The reveal is protected by its colour, not by the shape of the text, so it
        // survives whatever delimiters Wynntils happens to render it with.
        Component message = Component.empty()
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUITER") + " "))
                .append(Component.literal("EightySix")
                        .withStyle(Style.EMPTY.withColor(GUILD_AQUA).withInsertion("ArcLeRetour")))
                .append(Component.literal("[ArcLeRetour]").withStyle(Style.EMPTY.withColor(0xFF5555)))
                .append(Component.literal(": hi").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));

        assertEquals(0x4CB4FA, colorOfFragmentContaining(fragments, "EightySix"));
        assertEquals(0xFF5555, colorOfFragmentContaining(fragments, "[ArcLeRetour]"));
    }

    @Test
    void leavesAnyDistinctlyColouredPartOfTheNameRegionAlone() {
        Component message = Component.empty()
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUITER") + " "))
                .append(Component.literal("ArcLeRetour")
                        .withStyle(Style.EMPTY.withColor(GUILD_AQUA).withInsertion("ArcLeRetour")))
                .append(Component.literal(" ★").withStyle(Style.EMPTY.withColor(0xFFAA00)))
                .append(Component.literal(": hi").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));

        assertEquals(0x4CB4FA, colorOfFragmentContaining(fragments, "ArcLeRetour"));
        assertEquals(0xFFAA00, colorOfFragmentContaining(fragments, "★"));
    }

    @Test
    void recolorsNothingWhenTheNameAndTheRevealShareOneFragment() {
        // No safe cut exists here, so the name stays plain rather than risking the
        // reveal being repainted.
        Component message = Component.empty()
                .append(Component.literal(WynnPillGlyphs.encodePlainPill("RECRUITER") + " "))
                .append(Component.literal("EightySix(ArcLeRetour)")
                        .withStyle(Style.EMPTY.withColor(GUILD_AQUA).withInsertion("ArcLeRetour")))
                .append(Component.literal(": hi").withStyle(Style.EMPTY.withColor(GUILD_AQUA)));

        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(
                GuildLineRewriter.decorateGuildChat(message, ChatTestFixtures::lookup));

        assertEquals(GUILD_AQUA, colorOfFragmentContaining(fragments, "EightySix(ArcLeRetour)"));
    }

    @Test
    void speakerNameEndCutsAtTheFragmentHoldingTheRealUsername() {
        List<ComponentTextEditor.Fragment> fragments = ComponentTextEditor.flatten(Component.empty()
                .append(Component.literal("  "))
                .append(Component.literal("EightySix"))
                .append(Component.literal("(ArcLeRetour)"))
                .append(Component.literal(": hi")));
        String text = ComponentTextEditor.textOf(fragments);

        assertEquals(
                text.indexOf('('),
                GuildLineRewriter.speakerNameEnd(fragments, text, 2, text.indexOf(':'), "ArcLeRetour"));
    }

    @Test
    void speakerNameEndCoversTheWholeNameWhenThereIsNoNick() {
        List<ComponentTextEditor.Fragment> fragments =
                ComponentTextEditor.flatten(Component.literal("  ArcLeRetour: hi"));
        String text = ComponentTextEditor.textOf(fragments);

        assertEquals(
                text.indexOf(':'),
                GuildLineRewriter.speakerNameEnd(fragments, text, 2, text.indexOf(':'), "ArcLeRetour"));
    }

    @Test
    void guildChatDropsTheInsigniaWhenTheChatSettingIsOff() {
        List<ComponentTextEditor.Fragment> fragments =
                ComponentTextEditor.flatten(Component.literal("Name: hi"));
        int colon = "Name".length();

        withSettings(true, false, () -> assertSame(
                fragments,
                RankPaint.insertInsignia(fragments, colon, "ArcLeRetour"),
                "the line must come back untouched"));
    }

    /** Wynncraft's party chat yellow. */
    private static final int PARTY_YELLOW = 0xFFFF55;

    private static final int PARTY_SPEAKER_GOLD = 0xFFAA00;

    private static final String PARTY_ICON_GLYPHS =
            "\uDAFF\uDFFC\uE005\uDBFF\uDFFF\uE002\uDBFF\uDFFE";

    private static final String CONTINUATION_GLYPHS = "\uDAFF\uDFFC\uE001\uDB00\uDC06";

    /** Guild pill captured from the Regret line that contains a party-marker glyph internally. */
    private static final String ALTERNATE_GUILD_PILL = new String(
            new int[] {
                0xE060,
                0xCFFFF,
                0xE032,
                0xCFFFF,
                0xE037,
                0xCFFFF,
                0xE038,
                0xCFFFF,
                0xE034,
                0xCFFFF,
                0xE035,
                0xCFFFF,
                0xE062,
                0xCFFE2,
                0xE002,
                0xE007,
                0xE008,
                0xE004,
                0xE005,
                0xD0002
            },
            0,
            20);

    private static String describe(String text) {
        return GuildLineRewriter.describeCodepoints(text);
    }

    private static void withRankColoring(boolean pills, boolean usernames, Runnable body) {
        Setting.BooleanSetting previousPills = SeqClient.colorRankPillsSetting;
        Setting.BooleanSetting previousUsernames = SeqClient.colorUsernamesSetting;
        try {
            SeqClient.colorRankPillsSetting = new Setting.BooleanSetting("color_rank_pills", "chat", pills);
            SeqClient.colorUsernamesSetting = new Setting.BooleanSetting("color_usernames", "chat", usernames);
            body.run();
        } finally {
            SeqClient.colorRankPillsSetting = previousPills;
            SeqClient.colorUsernamesSetting = previousUsernames;
        }
    }

    /** Mirrors a Wynntils-rendered party line: timestamp, party marker and speaker. */
    private static Component partyLine(String displayedName, String insertion, String body) {
        return partyLine(PARTY_ICON_GLYPHS, displayedName, insertion, body);
    }

    private static Component partyLine(String marker, String displayedName, String insertion, String body) {
        Style nameStyle = Style.EMPTY.withColor(PARTY_SPEAKER_GOLD).withInsertion(insertion);
        return Component.empty()
                .append(Component.literal("[19:25:32] "))
                .append(Component.literal(marker)
                        .withStyle(Style.EMPTY.withFont(ICON_FONT).withColor(PARTY_YELLOW)))
                .append(Component.literal(" ").withStyle(Style.EMPTY.withColor(PARTY_YELLOW)))
                .append(Component.literal(displayedName).withStyle(nameStyle))
                .append(Component.literal(":").withStyle(Style.EMPTY.withColor(PARTY_SPEAKER_GOLD)))
                .append(Component.literal(" " + body).withStyle(Style.EMPTY.withColor(PARTY_YELLOW)));
    }

    private static String layeredGuildRankPill(String rank, int advance) {
        StringBuilder badge = new StringBuilder().appendCodePoint(0xE060);
        rank.codePoints().forEach(letter -> badge.appendCodePoint(0xCFFFF)
                .appendCodePoint(0xE030 + letter - 'a'));
        badge.appendCodePoint(0xCFFFF).appendCodePoint(0xE062).appendCodePoint(advance);
        rank.codePoints().forEach(letter -> badge.appendCodePoint(0xE000 + letter - 'a'));
        return badge.appendCodePoint(0xD0002).toString();
    }

    private static int colorOfFragmentContaining(List<ComponentTextEditor.Fragment> fragments, String needle) {
        return fragments.stream()
                .filter(fragment -> fragment.text().contains(needle))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no fragment holds " + needle))
                .style()
                .getColor()
                .getValue();
    }

    private static List<String> pillLabels(Component component) {
        return WynnPillGlyphs.findPills(component.getString()).stream()
                .map(pill -> pill.label().toLowerCase(Locale.ROOT))
                .toList();
    }
}
