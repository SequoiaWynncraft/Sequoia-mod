package com.seqwawa.seq.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.utils.ComponentTextEditor;
import com.seqwawa.seq.utils.WynnPillGlyphs;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class NicknameRevealTest {
    private final boolean previous = SeqClient.revealNicknamesSetting.getValue();

    @AfterEach void restore() {
        SeqClient.revealNicknamesSetting.setValue(previous);
    }

    private static Style nickname(String hover) {
        return Style.EMPTY.withItalic(true).withHoverEvent(new HoverEvent.ShowText(Component.literal(hover)));
    }

    private static Component layout(Component content) {
        SeqClient.revealNicknamesSetting.setValue(true);
        var message = TestChatMessages.message(0, content, null);
        return NicknameReveal.forMessage(message).layout(message, content).content();
    }

    @Test void gradientNameAndRankPillKeepTheirOriginalPaint() {
        var identity = nickname("PinePilot's nickname is Fern");
        var guild = Component.empty().append(WynnPillGlyphs.encodePlainPill("CAPTAIN") + " ")
                .append(Component.literal("Fe").withStyle(identity))
                .append(Component.literal("rn").withStyle(identity.withColor(0x55FFFF))).append(": hello");
        var rank = ChatTestFixtures.presentation("rank.druid", "Druid", 92, 0xFF5555, 0x5555FF);
        var ranked = GuildLineRewriter.decorateGuildChat(guild, account -> rank);
        var revealed = layout(ranked);
        assertTrue(revealed.getString().endsWith("Fern PinePilot: hello"));
        var before = ComponentTextEditor.flatten(ranked);
        var after = ComponentTextEditor.flatten(revealed);
        assertEquals(before.size() + 1, after.size());
        for (int i = 0; i < before.size() - 1; i++) {
            assertEquals(before.get(i), after.get(i));
            assertSame(before.get(i).style().getColor(), after.get(i).style().getColor());
        }
    }

    @Test void privateTagRefreshUsesTheSameRevealInEitherDirection() {
        SeqClient.revealNicknamesSetting.setValue(true);
        var nick = Component.literal("Red Fox").withStyle(nickname("Real username: PinePilot"));
        for (var prefix : List.of("\uE007 ", "\uE007 You \uE003 ")) {
            String rest = prefix.contains("You") ? ": hello" : " \uE003 You: hello";
            var content = Component.empty().append(prefix).append(nick).append(rest);
            var message = TestChatMessages.message(0, content, null);
            var reveal = NicknameReveal.forMessage(message);
            for (var tag : List.of("", "[SEQ] ", "[NEW] ")) {
                var tagged = Component.empty().append(prefix + tag).append(nick).append(rest);
                assertEquals(prefix + tag + "Red Fox PinePilot" + rest,
                        reveal.layout(message, tagged).content().getString());
            }
        }
    }

    @Test void channelPrefixesDoNotAffectTheMarkedName() {
        for (var prefix : List.of("\uE005 ", "[Local] ", "[Global] ", "[Shout] ")) {
            var line = Component.literal(prefix)
                    .append(Component.literal("Bee").withStyle(nickname("Bee's real username is PinePilot")))
                    .append(": hello");
            assertEquals(prefix + "Bee PinePilot: hello", layout(line).getString());
        }
    }

    @Test void skipsRevealsWithoutASingleNewAccountAndDiscordLines() {
        var style = nickname("PinePilot's nickname is Fern").withInsertion("PinePilot");
        var fern = Component.literal("Fern").withStyle(style);
        for (Component line : List.of(
                Component.literal("PinePilot").withStyle(style),
                Component.literal("PinePilot").withStyle(style.withInsertion("Fern")),
                Component.empty().append(fern).append(" (OakPilot): hello"),
                Component.literal("Fern/PinePilot").withStyle(style),
                Component.literal("PinePilot / ").append(fern),
                Component.empty().append(fern).append("§c(PinePilot)§r: hello"),
                Component.literal("Fern").withStyle(Style.EMPTY.withItalic(true)),
                Component.literal("PinePilot").withStyle(Style.EMPTY.withInsertion("PinePilot")),
                Component.empty().append(Component.literal("Fe").withStyle(style))
                        .append(Component.literal("rn").withStyle(nickname("OakPilot's nickname is Fern"))),
                BridgeLines.withLineMark(Component.empty(), BridgeLines.LineKind.BRIDGE).append(fern))) {
            assertSame(line, layout(line), line.getString());
        }
    }
}
