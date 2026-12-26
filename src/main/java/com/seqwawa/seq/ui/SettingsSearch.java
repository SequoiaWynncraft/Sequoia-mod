package com.seqwawa.seq.ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class SettingsSearch<T> {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Set<String> FILLER = Set.of(
            "a", "an", "the", "my", "i", "to", "of", "in", "on", "off", "is", "are", "for", "from", "and", "or", "with",
            "how", "do", "can", "when", "turn", "make", "set", "change", "enable", "disable", "toggle", "stop", "hide",
            "show", "remove", "setting", "settings", "option", "please");
    private static final List<Set<String>> SAME = List.of(
            Set.of("image", "picture", "photo", "pic", "img", "screenshot", "media", "gif"),
            Set.of("video", "gif", "clip"),
            Set.of("color", "colour", "rgb", "hex", "palette"),
            Set.of("achievement", "badge", "medal", "insignia", "tier"),
            Set.of("guild", "gchat", "gc"),
            Set.of("emote", "emoji", "sticker"),
            Set.of("nickname", "nick", "username", "name", "ign", "alias"),
            Set.of("nametag", "tag", "overhead"),
            Set.of("hud", "overlay"),
            Set.of("war", "territory", "tower", "queue", "attack"),
            Set.of("storage", "bank", "emerald"),
            Set.of("theme", "skin", "appearance"),
            Set.of("size", "scale", "zoom", "bigger", "smaller"),
            Set.of("announce", "notice", "message", "alert", "notify", "notification", "reminder", "say", "popup"),
            Set.of("waypoint", "marker", "beacon"),
            Set.of("party", "lfg", "group"),
            Set.of("health", "hp", "healthbar"),
            Set.of("update", "version", "upgrade"),
            Set.of("border", "frame", "outline"),
            Set.of("opacity", "transparency", "transparent", "background"),
            Set.of("connect", "connection", "login", "backend"),
            Set.of("position", "move", "drag", "location", "place"),
            Set.of("dm", "msg", "private", "whisper"),
            Set.of("world", "server", "switch"),
            Set.of("ring", "range", "radius", "circle"),
            Set.of("tna", "nameless", "anomaly"),
            Set.of("animate", "animation", "moving"));
    private static final int DIRECT = 55;

    record Text(String title, String section, String category, String description, String key) {}

    record Mark(int start, int end) {}

    private record Entry<T>(T item, Text text, int found, int score) {}

    private final List<String> words = new ArrayList<>();
    private final Set<String> misspelled = new HashSet<>();
    private final String phrase;
    private final List<T> matches;
    private final boolean closest;

    SettingsSearch(String query, List<T> items, Function<T, Text> describe) {
        List<String> typed = words(query);
        phrase = String.join(" ", typed);
        for (String word : typed) if (!FILLER.contains(word)) words.add(word);
        if (words.isEmpty()) words.addAll(typed);
        List<Text> texts = items.stream().map(describe).toList();
        for (String word : words)
            if (texts.stream().noneMatch(text -> score(word, text) > 0)) misspelled.add(word);

        List<Entry<T>> entries = new ArrayList<>();
        int most = 0;
        for (int i = 0; i < items.size(); i++) {
            Text text = texts.get(i);
            int found = 0, total = 0, weakest = Integer.MAX_VALUE;
            for (String word : words) {
                int score = score(word, text);
                if (score > 0) found++;
                total += score;
                weakest = Math.min(weakest, score);
            }
            total += 2 * weakest;
            String title = String.join(" ", words(text.title()));
            if (!phrase.isEmpty() && title.contains(phrase)) total += title.startsWith(phrase) ? 600 : 400;
            entries.add(new Entry<>(items.get(i), text, found, total));
            most = Math.max(most, found);
        }
        int needed = most;
        closest = most > 0 && most < words.size();
        matches = most == 0
                ? List.of()
                : entries.stream()
                        .filter(entry -> entry.found() == needed)
                        .sorted((a, b) -> Integer.compare(b.score(), a.score()))
                        .map(Entry::item)
                        .toList();
    }

    List<T> matches() {
        return matches;
    }

    boolean closest() {
        return closest;
    }

    List<Mark> marks(String text) {
        List<Mark> marks = new ArrayList<>();
        Matcher found = WORD.matcher(text);
        int end = -1;
        while (found.find()) {
            String word = found.group().toLowerCase(Locale.ROOT);
            Mark best = null;
            for (String wanted : words) {
                int quality = quality(wanted, word);
                if (quality == 0) continue;
                int at = word.indexOf(wanted);
                Mark mark = at < 0
                        ? new Mark(found.start(), found.end())
                        : new Mark(found.start() + at, found.start() + at + wanted.length());
                if (best == null || mark.end() - mark.start() > best.end() - best.start()) best = mark;
            }
            if (best != null && best.start() >= end) {
                marks.add(best);
                end = best.end();
            }
        }
        return marks;
    }

    private int score(String wanted, Text text) {
        return Math.max(
                Math.max(8 * best(wanted, text.title()), 3 * best(wanted, text.section())),
                Math.max(3 * best(wanted, text.category()),
                        2 * Math.max(best(wanted, text.description()), best(wanted, text.key()))));
    }

    private int best(String wanted, String text) {
        List<String> have = words(text);
        int best = 0;
        for (int i = 0; i < have.size(); i++) {
            best = Math.max(best, quality(wanted, have.get(i)));
            if (i + 1 < have.size() && wanted.length() > have.get(i).length()
                    && (have.get(i) + have.get(i + 1)).startsWith(wanted)) best = Math.max(best, 85);
        }
        return best;
    }

    private int quality(String wanted, String word) {
        if (word.equals(wanted)) return 100;
        if (word.startsWith(wanted)) return 90 - Math.min(20, 2 * (word.length() - wanted.length()));
        if (word.length() >= 3 && wanted.startsWith(word) && wanted.length() - word.length() <= 2) return 70;
        if (wanted.length() >= 3 && word.contains(wanted)) return DIRECT;
        for (Set<String> group : SAME)
            if (contains(group, wanted) && contains(group, word)) return 40;
        if (!misspelled.contains(wanted) || wanted.length() < 4) return 0;
        int allowed = wanted.length() >= 7 ? 2 : 1;
        int slips = Math.min(
                slips(wanted, word), slips(wanted, word.substring(0, Math.min(word.length(), wanted.length()))));
        return slips <= allowed ? 36 - 8 * slips : 0;
    }

    private static boolean contains(Set<String> group, String word) {
        return group.contains(word) || word.length() > 3 && word.endsWith("s")
                && group.contains(word.substring(0, word.length() - 1));
    }

    private static List<String> words(String text) {
        if (text == null) return List.of();
        List<String> words = new ArrayList<>();
        Matcher found = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (found.find()) words.add(found.group());
        return words;
    }

    static int slips(String a, String b) {
        int[] before = new int[b.length() + 1], last = new int[b.length() + 1], now = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) last[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            now[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                boolean same = a.charAt(i - 1) == b.charAt(j - 1);
                now[j] = Math.min(Math.min(last[j], now[j - 1]) + 1, last[j - 1] + (same ? 0 : 1));
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1))
                    now[j] = Math.min(now[j], before[j - 2] + 1);
            }
            int[] free = before;
            before = last;
            last = now;
            now = free;
        }
        return last[b.length()];
    }
}
