package com.seqwawa.seq.managers;

import com.seqwawa.seq.utils.ComponentTextEditor;
import java.util.List;
import java.util.Objects;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

public final class GuildChatMarkers {

    public record Marker(String glyphs, Style style) {

        int length() {
            return glyphs.codePointCount(0, glyphs.length());
        }
    }

    @FunctionalInterface
    public interface Fonts {
        boolean defines(FontDescription font, int codePoint);
    }

    private static final int MAX_BAR_CODEPOINTS = 3;

    private static final Style WYNNCRAFT_MARKER_STYLE = Style.EMPTY.withColor(ChatFormatting.AQUA)
            .withFont(new FontDescription.Resource(Identifier.withDefaultNamespace("chat/prefix")));

    /**
     * Wynncraft 2.2's guild arrow: negative space, the guild crest, negative space, the
     * arrow, negative space. Wynntils' {@code RecipientType.GUILD} matches the same glyphs.
     */
    private static final Marker WYNNCRAFT_ARROW =
            new Marker(codePoints(0xCFFFC, 0xE006, 0xCFFFF, 0xE002, 0xCFFFE), WYNNCRAFT_MARKER_STYLE);

    /** Wynncraft 2.2's bar under it: negative space, the bar, space. */
    private static final Marker WYNNCRAFT_BAR =
            new Marker(codePoints(0xCFFFC, 0xE001, 0xD0006), WYNNCRAFT_MARKER_STYLE);

    private static volatile Marker arrow;
    private static volatile Marker bar;
    private static volatile Marker knownArrow;
    private static volatile Marker knownBar;

    private GuildChatMarkers() {}

    public static Marker arrow() {
        Marker captured = arrow;
        return captured != null ? captured : knownArrow;
    }

    public static Marker bar() {
        Marker captured = bar;
        return captured != null ? captured : knownBar;
    }

    public static void fontsLoaded(Fonts fonts) {
        reset();
        knownArrow = drawn(WYNNCRAFT_ARROW, fonts) ? WYNNCRAFT_ARROW : null;
        knownBar = drawn(WYNNCRAFT_BAR, fonts) ? WYNNCRAFT_BAR : null;
    }

    private static boolean drawn(Marker marker, Fonts fonts) {
        return marker.glyphs().codePoints().allMatch(codePoint -> fonts.defines(marker.style().getFont(), codePoint));
    }

    private static String codePoints(int... codePoints) {
        return new String(codePoints, 0, codePoints.length);
    }

    public static void observe(List<ComponentTextEditor.Fragment> fragments, int badgeStart) {
        if (fragments.isEmpty() || badgeStart <= 0) {
            return;
        }

        Style markerStyle = null;
        StringBuilder glyphs = new StringBuilder();
        int cursor = 0;

        for (ComponentTextEditor.Fragment fragment : fragments) {
            int fragmentStart = cursor;
            cursor += fragment.text().length();
            if (fragmentStart >= badgeStart) {
                break;
            }

            String text = fragment.text();
            if (text.isBlank()) {
                continue;
            }
            if (FontDescription.DEFAULT.equals(fragment.style().getFont())) {
                continue;
            }
            if (markerStyle == null || !markerStyle.getFont().equals(fragment.style().getFont())) {
                markerStyle = fragment.style();
                glyphs.setLength(0);
            }
            glyphs.append(text.strip());
        }

        if (markerStyle == null || glyphs.isEmpty()) {
            return;
        }

        Marker captured = new Marker(glyphs.toString(), markerStyle);
        if (captured.length() <= MAX_BAR_CODEPOINTS) {
            bar = captured;
        } else {
            arrow = captured;
        }
    }

    public static boolean opensGuildLine(Component message) {
        Marker guildArrow = arrow();
        Marker guildBar = bar();
        if (message == null || (guildArrow == null && guildBar == null)) {
            return false;
        }
        Style markerStyle = null;
        StringBuilder glyphs = new StringBuilder();
        for (ComponentTextEditor.Fragment fragment : ComponentTextEditor.flatten(message)) {
            String text = fragment.text();
            if (text.isBlank()) {
                continue;
            }
            FontDescription font = fragment.style().getFont();
            if (markerStyle == null) {
                if (FontDescription.DEFAULT.equals(font)) {
                    continue;
                }
                markerStyle = fragment.style();
            } else if (!markerStyle.getFont().equals(font)) {
                break;
            }
            glyphs.append(text.strip());
        }
        if (markerStyle == null) {
            return false;
        }
        Marker seen = new Marker(glyphs.toString(), markerStyle);
        return sameMarker(seen, guildBar, 0) || sameMarker(seen, guildArrow, 1);
    }

    public static Component withoutWrapBars(Component message) {
        Marker bar = bar();
        if (bar == null || !message.getString().contains("\n" + bar.glyphs()) || !opensGuildLine(message)) {
            return message;
        }
        var result = Component.empty();
        boolean afterBreak = false;
        boolean afterBar = false;
        for (var fragment : ComponentTextEditor.flatten(message)) {
            String text = fragment.text();
            if (afterBreak && bar.style().getFont().equals(fragment.style().getFont())
                    && text.startsWith(bar.glyphs())) {
                text = text.substring(bar.glyphs().length());
                afterBar = true;
            }
            afterBreak = text.endsWith("\n");
            if (text.isEmpty()) continue;
            if (afterBar && text.startsWith(" ")) text = text.substring(1);
            afterBar = false;
            if (!text.isEmpty()) result.append(Component.literal(text).withStyle(fragment.style()));
        }
        return result;
    }

    private static boolean sameMarker(Marker seen, Marker known, int iconSlots) {
        if (known == null
                || !known.style().getFont().equals(seen.style().getFont())
                || !Objects.equals(known.style().getColor(), seen.style().getColor())
                || known.length() != seen.length()) {
            return false;
        }
        int[] a = known.glyphs().codePoints().toArray();
        int[] b = seen.glyphs().codePoints().toArray();
        int differing = 0;
        for (int index = 0; index < a.length; index++) {
            if (a[index] != b[index]) {
                differing++;
            }
        }
        return differing <= iconSlots;
    }

    public static void reset() {
        arrow = null;
        bar = null;
        knownArrow = null;
        knownBar = null;
    }
}
