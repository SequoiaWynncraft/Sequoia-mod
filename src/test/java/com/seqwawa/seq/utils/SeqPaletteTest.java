package com.seqwawa.seq.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.seqwawa.seq.chat.Notice;
import com.seqwawa.seq.chat.NoticeTopic;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Every colour pair Sequoia picks meets WCAG 2.2 AA: 4.5:1 for letters, 3:1 for marks. */
class SeqPaletteTest {

    private static final double TEXT = 4.5;
    private static final double MARK = 3.0;

    private record Pair(String what, int colour, int background, double target) {}

    private static List<Pair> pairs() {
        List<Pair> pairs = new ArrayList<>();
        for (SeqPalette.Pill pill : SeqPalette.Pill.values()) {
            pairs.add(new Pair(pill + " pill letters", pill.label, pill.fill, TEXT));
        }
        pairs.add(new Pair("rank pill letters on the fallback rank colour",
                SeqPalette.PILL_LABEL, SeqPalette.RANK_FALLBACK, TEXT));
        pairs.add(new Pair("dim hover line", SeqPalette.TOOLTIP_DIM, SeqPalette.TOOLTIP, TEXT));
        for (int chat : new int[] {SeqPalette.CHAT_OVER_DAY, SeqPalette.CHAT_OVER_NIGHT}) {
            String over = chat == SeqPalette.CHAT_OVER_DAY ? " by day" : " by night";
            for (Notice.Tone tone : Notice.Tone.values()) {
                pairs.add(new Pair(tone + " notice text" + over, tone.colour().getValue(), chat, TEXT));
            }
            // A topic's colour draws its word as well as its mark and rail, so it is held to the text bar.
            for (NoticeTopic topic : NoticeTopic.values()) {
                pairs.add(new Pair(topic + " notice topic" + over, topic.colour().getValue(), chat, TEXT));
            }
            pairs.add(new Pair("Discord mark and rail" + over, SeqPalette.DISCORD_MARK, chat, MARK));
        }
        return pairs;
    }

    @Test
    void everyPairMeetsItsTarget() {
        List<String> failing = new ArrayList<>();
        for (Pair pair : pairs()) {
            double ratio = SeqPalette.contrast(pair.colour(), pair.background());
            if (ratio < pair.target()) {
                failing.add(String.format("%s: #%06X on #%06X is %.2f:1, under %.1f:1",
                        pair.what(), pair.colour(), pair.background(), ratio, pair.target()));
            }
        }
        assertEquals(List.of(), failing);
    }

    @Test
    void contrastMatchesWcagAtTheEnds() {
        assertEquals(21.0, SeqPalette.contrast(0xFFFFFF, 0x000000), 1e-9);
        assertEquals(1.0, SeqPalette.contrast(0x777777, 0x777777), 1e-9);
    }
}
