package com.seqwawa.seq.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.google.gson.JsonNull;
import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;

class DiscordReplyTest {
    private static DiscordReply parse(String json) {
        return DiscordReply.parse(JsonParser.parseString(json));
    }

    @Test
    void aReplyKeepsItsNameExcerptAndTheExcerptsEmojis() {
        assertEquals(
                new DiscordReply(
                        "Kablob",
                        "gg :seqHype: anyone up",
                        List.of(new DiscordEmoji("seqHype", 1134143577438564402L, true))),
                parse("""
                        {"name":"Kablob","excerpt":"gg :seqHype: anyone up",
                         "emojis":[{"name":"seqHype","id":"1134143577438564402","animated":true}]}"""));
    }

    @Test
    void aReplyToAMessageWithNoTextHasAnEmptyExcerpt() {
        assertEquals(new DiscordReply("Kablob", "", List.of()), parse("{\"name\":\"Kablob\",\"excerpt\":\"\"}"));
        assertEquals(new DiscordReply("Kablob", "", List.of()), parse("{\"name\":\"Kablob\"}"));
    }

    @Test
    void anExcerptStaysOnOneLine() {
        assertEquals("one two three", parse("{\"name\":\"Kablob\",\"excerpt\":\"one\\ntwo\\r\\n  three\"}").excerpt());
    }

    @Test
    void anAbsentOrMisshapenReplyIsNone() {
        assertNull(DiscordReply.parse(null));
        assertNull(DiscordReply.parse(JsonNull.INSTANCE));
        assertNull(parse("\"Kablob\""));
        assertNull(parse("[]"));
        assertNull(parse("{}"));
        assertNull(parse("{\"name\":\"  \",\"excerpt\":\"hi\"}"));
        assertNull(parse("{\"name\":42,\"excerpt\":\"hi\"}"));
        assertNull(parse("{\"name\":\"Kablob\",\"excerpt\":{}}"));
    }
}
