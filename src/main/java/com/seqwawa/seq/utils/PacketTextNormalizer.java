package com.seqwawa.seq.utils;

import java.util.Locale;
import java.util.regex.Pattern;

public final class PacketTextNormalizer {
    private static final Pattern LEGACY = Pattern.compile("(?i)§[0-9A-FK-ORX]?");
    private static final Pattern FONT = Pattern.compile("&\\{[^}]+\\}");
    private static final Pattern COLOR = Pattern.compile("(?i)&[0-9A-FK-OR]");
    private static final Pattern EMOTE_TAIL = Pattern.compile("\\w{2,32}:");
    private static final String DECORATION = "󏿼󐀆";

    private static final Pattern SPACES = Pattern.compile("\\s+");

    private PacketTextNormalizer() {}

    public static String nameKey(String name) {
        return name == null ? "" : SPACES.matcher(name.trim()).replaceAll(" ").toLowerCase(Locale.ROOT);
    }

    public static String normalizeForParsing(String rawText) {
        return normalize(rawText, false);
    }

    public static String normalizeChatMessage(String rawText) {
        return normalize(rawText, true);
    }

    private static String normalize(String text, boolean keepEmotes) {
        if (text == null || text.isEmpty()) return "";
        if (text.indexOf('§') >= 0) text = LEGACY.matcher(text).replaceAll("");
        if (text.contains("&{")) text = FONT.matcher(text).replaceAll("");
        if (text.indexOf('&') >= 0) text = COLOR.matcher(text).replaceAll("");
        if (text.contains("://") && text.contains(DECORATION)) text = joinWrappedUrls(text);

        StringBuilder out = new StringBuilder(text.length());
        int previous = 0;
        boolean space = false;
        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (isPacketSpace(cp)) {
                space = previous != 0 && previous != '(' && previous != '[';
                continue;
            }
            if (cp == '/' && isDigit(previous)) {
                int next = skipSpaces(text, i);
                if (next < text.length() && isDigit(text.charAt(next))) {
                    space = false;
                    i = next;
                }
            }
            if (space && ",.:;!?])".indexOf(cp) >= 0) {
                space = cp == ':' && keepEmotes && EMOTE_TAIL.matcher(text).region(i, text.length()).lookingAt();
            }
            if (previous == ',' || space) out.append(' ');
            space = false;
            out.appendCodePoint(cp);
            previous = cp;
        }
        return out.toString();
    }

    private static boolean isDigit(int cp) {
        return cp >= '0' && cp <= '9';
    }

    private static int skipSpaces(String text, int i) {
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            if (!isPacketSpace(cp)) break;
            i += Character.charCount(cp);
        }
        return i;
    }

    private static boolean isPacketSpace(int cp) {
        if (cp < 127) return cp <= ' ';
        return switch (Character.getType(cp)) {
            case Character.CONTROL, Character.FORMAT, Character.PRIVATE_USE,
                    Character.SURROGATE, Character.UNASSIGNED -> true;
            default -> Character.isWhitespace(cp);
        };
    }

    private static String joinWrappedUrls(String text) {
        StringBuilder joined = new StringBuilder(text.length());
        boolean inUrl = false;
        for (int i = 0; i < text.length();) {
            int cp = text.codePointAt(i);
            if (!inUrl && cp == ':' && text.startsWith("://", i)) {
                inUrl = text.regionMatches(true, i - 5, "https", 0, 5)
                        || text.regionMatches(true, i - 4, "http", 0, 4);
            }
            if (inUrl && (cp == '\n' || cp == '\r')) {
                int end = skipSpaces(text, i);
                if (text.indexOf(DECORATION, i, end) >= 0) {
                    i = end;
                    continue;
                }
            }
            if (Character.isWhitespace(cp)) inUrl = false;
            joined.appendCodePoint(cp);
            i += Character.charCount(cp);
        }
        return joined.toString();
    }
}
