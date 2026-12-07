package com.seqwawa.seq.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Test;

class DiscordEmojiTest {
    private static List<DiscordEmoji> parse(String json) {
        return DiscordEmoji.parseAll(JsonParser.parseString(json));
    }

    @Test
    void entriesKeepTheirOrderAndRepeats() {
        assertEquals(
                List.of(new DiscordEmoji("steamhappy", 1221539839619633363L, false),
                        new DiscordEmoji("seqHype", 1134143577438564402L, true),
                        new DiscordEmoji("steamhappy", 1221539839619633363L, false)),
                parse("""
                        [{"name":"steamhappy","id":"1221539839619633363","animated":false},
                         {"name":"seqHype","id":"1134143577438564402","animated":true},
                         {"name":"steamhappy","id":"1221539839619633363","animated":false}]"""));
    }

    @Test
    void anAbsentNullOrMisshapenFieldHasNoEntries() {
        assertEquals(List.of(), DiscordEmoji.parseAll(null));
        assertEquals(List.of(), DiscordEmoji.parseAll(JsonNull.INSTANCE));
        assertEquals(List.of(), parse("{}"));
        assertEquals(List.of(), parse("\"steamhappy\""));
        assertEquals(List.of(), parse("42"));
        assertEquals(List.of(), parse("[]"));
    }

    @Test
    void malformedEntriesAreSkippedAndTheRestKept() {
        assertEquals(
                List.of(new DiscordEmoji("ok", 7, false), new DiscordEmoji("also_ok", 8, true)),
                parse("""
                        [null, 3, "ok", [],
                         {"id":"1"},
                         {"name":"no_id"},
                         {"name":"bad name","id":"1"},
                         {"name":"","id":"1"},
                         {"name":"waytoolongnamewaytoolongnamewaytoolong","id":"1"},
                         {"name":"colon:","id":"1"},
                         {"name":"ok","id":"7"},
                         {"name":"letters","id":"12ab"},
                         {"name":"negative","id":"-5"},
                         {"name":"zero","id":"0"},
                         {"name":"decimal","id":"1.5"},
                         {"name":"huge","id":"99999999999999999999"},
                         {"name":"exponent","id":1e5},
                         {"name":{"x":1},"id":"1"},
                         {"name":"also_ok","id":"8","animated":true}]"""));
    }

    @Test
    void numericIdsAreReadByTheirDigits() {
        assertEquals(List.of(new DiscordEmoji("big", 1221539839619633363L, false)),
                parse("[{\"name\":\"big\",\"id\":1221539839619633363}]"));
    }

    @Test
    void onlyABooleanTrueIsAnimated() {
        assertEquals(
                List.of(false, false, false, true),
                parse("""
                        [{"name":"a","id":"1","animated":"true"},
                         {"name":"b","id":"2","animated":1},
                         {"name":"c","id":"3"},
                         {"name":"d","id":"4","animated":true}]""").stream().map(DiscordEmoji::animated).toList());
    }

    @Test
    void entriesPastSixtyFourAreIgnored() {
        JsonArray entries = new JsonArray();
        for (int i = 1; i <= 70; i++) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", "e" + i);
            entry.addProperty("id", Integer.toString(i));
            entries.add(entry);
        }
        List<DiscordEmoji> parsed = DiscordEmoji.parseAll(entries);
        assertEquals(DiscordEmoji.MAX_PER_MESSAGE, parsed.size());
        assertEquals("e64", parsed.getLast().name());
    }

    @Test
    void aTokenIsTheNameBetweenColons() {
        assertEquals(":seqHype:", new DiscordEmoji("seqHype", 1, true).token());
    }
}
