package com.seqwawa.seq.chat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.seqwawa.seq.model.DiscordMention;
import java.util.List;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;

class MentionStyleTest {
    @Test
    void explicitTagsUseBodyPositionsEvenWhenPlainTextAndEmojiComeFirst() {
        var tags = DiscordMention.parseAll(JsonParser.parseString("""
                [null, {"id":"1","name":"me","start":-1}, {"id":"1","name":"me","start":7},
                 {"id":"2","name":"stale","start":12}, {"id":"3","name":"Raid","start":11,"role":true}]
                """), "😄 @me\n@me @Raid");
        assertEquals(List.of(new DiscordMention(7, "me", "1", false), new DiscordMention(11, "Raid", "3", true)), tags);
    }

    @Test
    void aMatchingNicknameAloneCannotTriggerThePersonalHighlight() {
        var tag = new DiscordMention(0, "Me", "1", false);
        var other = MentionStyle.highlight(Style.EMPTY, tag, null, "Me");
        assertEquals(MentionStyle.MENTION, other.getColor().getValue());
        assertFalse(other.isBold());
        assertNull(other.getInsertion());
        var direct = MentionStyle.highlight(Style.EMPTY, tag, "Player", "player");
        assertEquals(MentionStyle.DIRECT, direct.getColor().getValue());
        assertTrue(direct.isBold());
        assertEquals("@Player", direct.getInsertion());
    }
}
