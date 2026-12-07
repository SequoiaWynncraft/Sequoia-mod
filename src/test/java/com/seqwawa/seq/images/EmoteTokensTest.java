package com.seqwawa.seq.images;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.seqwawa.seq.images.EmoteTokens.Emote;
import com.seqwawa.seq.images.EmoteTokens.Part;
import com.seqwawa.seq.images.EmoteTokens.Text;
import com.seqwawa.seq.model.DiscordEmoji;
import java.util.List;
import org.junit.jupiter.api.Test;

class EmoteTokensTest {
    private static final DiscordEmoji HAPPY = new DiscordEmoji("steamhappy", 1221539839619633363L, false);
    private static final DiscordEmoji HYPE = new DiscordEmoji("seqHype", 1134143577438564402L, true);

    private static final DiscordEmoji GG = new DiscordEmoji("gg", 42, false);

    /** A one-line message's parts. */
    private static List<Part> walk(String text, DiscordEmoji... emojis) {
        return new EmoteTokens.Walk(text, List.of(emojis)).line(text);
    }

    @Test
    void tokensMatchTheEntriesInOrderWithRepeats() {
        assertEquals(
                List.of(new Text("gg "), new Emote(HAPPY), new Text(" "), new Emote(HYPE), new Text(" "),
                        new Emote(HAPPY)),
                walk("gg :steamhappy: :seqHype: :steamhappy:", HAPPY, HYPE, HAPPY));
    }

    @Test
    void tokensTheEntriesDontAccountForStayText() {
        assertEquals(
                List.of(new Emote(HAPPY), new Text(" :steamhappy: :other:")),
                walk(":steamhappy: :steamhappy: :other:", HAPPY));
        assertEquals(List.of(new Text(":seqHype: then "), new Emote(HAPPY)),
                walk(":seqHype: then :steamhappy:", HAPPY));
    }

    @Test
    void anEntryOnlyMatchesTheNextUnmatchedEntrysName() {
        // The entries say steamhappy comes first, so the earlier seqHype token is text, and so is the second
        // seqHype: its entry was used up by the first one after steamhappy.
        assertEquals(
                List.of(new Text(":seqHype: "), new Emote(HAPPY), new Text(" "), new Emote(HYPE), new Text(" x")),
                walk(":seqHype: :steamhappy: :seqHype: x", HAPPY, HYPE));
    }

    @Test
    void anEntryWhoseTokenNeverComesLeavesTheRestAsText() {
        assertEquals(List.of(new Text("only :seqHype: here")), walk("only :seqHype: here", HAPPY, HYPE));
    }

    @Test
    void namesMatchWithTheirExactCase() {
        assertEquals(List.of(new Text(":SeqHype: :seqhype:")), walk(":SeqHype: :seqhype:", HYPE));
    }

    @Test
    void tokensNextToPunctuationAndEachOtherMatch() {
        assertEquals(
                List.of(new Text("gg"), new Emote(HAPPY), new Text("!("), new Emote(HYPE), new Emote(HAPPY),
                        new Text(").")),
                walk("gg:steamhappy:!(:seqHype::steamhappy:).", HAPPY, HYPE, HAPPY));
        // A time before the token shares no colon with it.
        assertEquals(List.of(new Text("at 12:30"), new Emote(HYPE)), walk("at 12:30:seqHype:", HYPE));
    }

    @Test
    void noEntriesOrNoTextLeaveTheLineAlone() {
        assertEquals(List.of(new Text("hi :steamhappy:")), walk("hi :steamhappy:"));
        assertEquals(List.of(new Text("hi :steamhappy:")), EmoteTokens.Walk.none().line("hi :steamhappy:"));
        assertEquals(List.of(new Text("hi")), new EmoteTokens.Walk("hi", null).line("hi"));
        assertEquals(List.of(new Text("hi :gg:")), new EmoteTokens.Walk(null, List.of(GG)).line("hi :gg:"));
        assertEquals(List.of(new Text("")), walk("", HAPPY));
        assertEquals(List.of(new Text("")), walk(null, HAPPY));
        assertEquals(List.of(new Emote(HAPPY)), walk(":steamhappy:", HAPPY));
    }

    @Test
    void aMessagesLinesShareOneWalk() {
        String message = "first :steamhappy:\nthen :steamhappy: :seqHype:\n:steamhappy: last\n:steamhappy:";
        var walk = new EmoteTokens.Walk(message, List.of(HAPPY, HYPE, HAPPY));
        assertEquals(List.of(new Text("first "), new Emote(HAPPY)), walk.line("first :steamhappy:"));
        assertEquals(List.of(new Text("then :steamhappy: "), new Emote(HYPE)), walk.line("then :steamhappy: :seqHype:"));
        assertEquals(List.of(new Emote(HAPPY), new Text(" last")), walk.line(":steamhappy: last"));
        assertEquals(List.of(new Text(":steamhappy:")), walk.line(":steamhappy:"));
    }

    @Test
    void aLineThatIsNotPartOfTheMessageStaysText() {
        var walk = new EmoteTokens.Walk("gg :steamhappy:", List.of(HAPPY));
        assertEquals(List.of(new Text("Replying to x: :steamhappy:")), walk.line("Replying to x: :steamhappy:"));
        assertEquals(List.of(new Text("gg "), new Emote(HAPPY)), walk.line("gg :steamhappy:"));
    }

    @Test
    void tokensInsideCodeSpansStayText() {
        assertEquals(List.of(new Text("type `:gg:` to get "), new Emote(GG)), walk("type `:gg:` to get :gg:", GG));
        // A run of two backticks closes only at the next run of exactly two.
        assertEquals(List.of(new Text("``a `:gg:` b`` "), new Emote(GG)), walk("``a `:gg:` b`` :gg:", GG));
        // An unclosed run is not a span.
        assertEquals(List.of(new Text("`"), new Emote(GG)), walk("`:gg:", GG));
        assertEquals(List.of(new Text("`a` "), new Emote(GG), new Text(" `")), walk("`a` :gg: `", GG));
        // With only code-span tokens, the entry has nothing to pair with.
        assertEquals(List.of(new Text("`:gg:`")), walk("`:gg:`", GG));
    }

    @Test
    void aCodeBlockAcrossLinesHidesItsTokens() {
        String message = "```\n:gg:\n``` :gg:";
        var walk = new EmoteTokens.Walk(message, List.of(GG));
        assertEquals(List.of(new Text("```")), walk.line("```"));
        assertEquals(List.of(new Text(":gg:")), walk.line(":gg:"));
        assertEquals(List.of(new Text("``` "), new Emote(GG)), walk.line("``` :gg:"));
    }

    @Test
    void codeSpansFollowMarkdownBacktickRuns() {
        assertEquals(List.of(List.of(2, 5)), spans("a `b` c"));
        assertEquals(List.of(List.of(0, 11)), spans("``a `b` c``xy"));
        assertEquals(List.of(), spans("`a"));
        assertEquals(List.of(List.of(0, 3), List.of(4, 9)), spans("`a` ``b``"));
        // The unclosed double run opens nothing; the single runs after it pair up.
        assertEquals(List.of(List.of(3, 6)), spans("``x`y`"));
    }

    private static List<List<Integer>> spans(String text) {
        return EmoteTokens.codeSpans(text).stream().map(span -> List.of(span[0], span[1])).toList();
    }
}
