package com.seqwawa.seq.images;

import com.seqwawa.seq.model.ChatEmoji;
import com.seqwawa.seq.model.DiscordEmoji;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Finds Discord custom emotes and whole Unicode emoji sequences outside code spans.
 *
 * <p>The backend lists one entry per {@code :name:} occurrence outside backtick code spans, in order. The text
 * is walked left to right, skipping code spans, and a token is an emote only if its name equals the next
 * unmatched entry's name, case included. Tokens the entries don't account for, tokens inside code spans, and
 * entries whose token never comes leave the text as it is.
 */
public final class EmoteTokens {
    private static final Pattern GRAPHEME = Pattern.compile("\\X");

    private EmoteTokens() {}

    /** A piece of one line: plain text, or one emote standing for its {@code :name:} token. */
    public sealed interface Part permits Text, Emote {}

    public record Text(String text) implements Part {}

    public record Emote(ChatEmoji emoji) implements Part {}

    /** One matched token: where it starts in the message, and its entry. */
    private record Match(int start, ChatEmoji emoji) {}

    /**
     * Matches one message's entries to its tokens. The message is matched as a whole, since a code span may
     * cross a line break, and then handed out line by line, in the order the lines come.
     */
    public static final class Walk {
        private final String message;
        private final List<Match> matches;
        private int cursor;
        private int nextMatch;

        public Walk(String message, List<DiscordEmoji> emojis) {
            this.message = message == null ? "" : message;
            this.matches = match(this.message, emojis == null ? List.of() : emojis);
        }

        /** A walk that finds no emotes. */
        public static Walk none() {
            return new Walk("", List.of());
        }

        /**
         * Splits {@code text}, the next line of the message, into text and the emotes it holds. A line that is
         * not the message's next part is left as text.
         */
        public List<Part> line(String text) {
            String line = text == null ? "" : text;
            if (nextMatch >= matches.size()) return List.of(new Text(line));
            int at = message.indexOf(line, cursor);
            if (at < 0) return List.of(new Text(line));
            int end = at + line.length();
            cursor = end;
            List<Part> parts = new ArrayList<>();
            int start = 0;
            while (nextMatch < matches.size() && matches.get(nextMatch).start() < at) nextMatch++;
            while (nextMatch < matches.size()) {
                Match match = matches.get(nextMatch);
                int tokenStart = match.start() - at, tokenEnd = tokenStart + match.emoji().token().length();
                if (match.start() + match.emoji().token().length() > end) break;
                if (tokenStart > start) parts.add(new Text(line.substring(start, tokenStart)));
                parts.add(new Emote(match.emoji()));
                start = tokenEnd;
                nextMatch++;
            }
            if (start < line.length() || parts.isEmpty()) parts.add(new Text(line.substring(start)));
            return parts;
        }

        private static List<Match> match(String message, List<DiscordEmoji> emojis) {
            boolean unicode = message.chars().anyMatch(c -> c >= 0x2000);
            if (!unicode && emojis.isEmpty()) return List.of();
            List<int[]> spans = codeSpans(message);
            List<Match> matches = new ArrayList<>();
            int from = 0;
            for (DiscordEmoji emoji : emojis) {
                String token = emoji.token();
                int at = message.indexOf(token, from);
                while (at >= 0 && inside(spans, at, at + token.length())) at = message.indexOf(token, at + 1);
                if (at < 0) break;
                matches.add(new Match(at, emoji));
                from = at + token.length();
            }
            if (unicode) {
                var graphemes = GRAPHEME.matcher(message);
                int count = 0;
                while (count < DiscordEmoji.MAX_PER_MESSAGE && graphemes.find()) {
                    if (graphemes.end() == graphemes.start() + 1 && message.charAt(graphemes.start()) < 0x2000)
                        continue;
                    var emoji = UnicodeEmojis.find(graphemes.group());
                    if (emoji != null && !inside(spans, graphemes.start(), graphemes.end())) {
                        matches.add(new Match(graphemes.start(), emoji));
                        count++;
                    }
                }
                matches.sort(Comparator.comparingInt(Match::start));
            }
            return matches;
        }

        private static boolean inside(List<int[]> spans, int start, int end) {
            for (int[] span : spans) if (start >= span[0] && end <= span[1]) return true;
            return false;
        }
    }

    /**
     * Backtick code spans as Markdown reads them, as {@code [start, end)} including their backticks: a run of n
     * backticks opens a span that closes at the next run of exactly n. A run that never closes opens nothing.
     */
    static List<int[]> codeSpans(String text) {
        List<int[]> spans = new ArrayList<>();
        int index = 0;
        while (index < text.length()) {
            if (text.charAt(index) != '`') {
                index++;
                continue;
            }
            int open = index;
            while (index < text.length() && text.charAt(index) == '`') index++;
            int close = closingRun(text, index, index - open);
            if (close >= 0) {
                spans.add(new int[] {open, close});
                index = close;
            }
        }
        return spans;
    }

    /** The end of the next run of exactly {@code length} backticks from {@code from}, or -1. */
    private static int closingRun(String text, int from, int length) {
        int index = from;
        while (index < text.length()) {
            if (text.charAt(index) != '`') {
                index++;
                continue;
            }
            int start = index;
            while (index < text.length() && text.charAt(index) == '`') index++;
            if (index - start == length) return index;
        }
        return -1;
    }
}
