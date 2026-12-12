package com.seqwawa.seq.managers;

import com.seqwawa.seq.utils.ComponentTextEditor;
import java.util.List;
import java.util.Objects;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * Remembers the arrow and the continuation bar Wynncraft draws down the left of
 * guild chat, captured from real guild lines as they go by.
 * <p>
 * Both are glyphs of a Wynncraft font this mod cannot read: the server resource
 * pack ships them obfuscated. Redrawing them by hand never matches, because the
 * shape, the width and the spacing all have to be right. Copying the glyphs
 * straight off an incoming line sidesteps that and stays correct even if
 * Wynncraft changes the artwork.
 * <p>
 * Until a guild line has gone by, the glyphs Wynncraft 2.2 sends are used, when the
 * loaded fonts draw every one of them. So bridge and relayed lines line up with guild
 * chat from the first line, and a captured marker still wins.
 *
 * @see com.seqwawa.seq.chat.BridgeLines#bridgePrefix()
 */
public final class GuildChatMarkers {

    /** A captured marker: the glyphs plus the style, crucially the font, that renders them. */
    public record Marker(String glyphs, Style style) {

        /** Codepoint count, which tells the arrow (longer) from the bar. */
        int length() {
            return glyphs.codePointCount(0, glyphs.length());
        }
    }

    /** Asks the loaded fonts whether they draw a glyph. */
    @FunctionalInterface
    public interface Fonts {
        boolean defines(FontDescription font, int codePoint);
    }

    /** The bar is a short run; the arrow carries an icon and is longer. */
    private static final int MAX_BAR_CODEPOINTS = 3;

    /** Wynncraft's chat marker font, from its resource pack. */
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

    /**
     * The captured guild arrow, else Wynncraft's own when its pack draws it, else
     * {@code null}.
     */
    public static Marker arrow() {
        Marker captured = arrow;
        return captured != null ? captured : knownArrow;
    }

    /** The captured continuation bar, else Wynncraft's own when its pack draws it, else {@code null}. */
    public static Marker bar() {
        Marker captured = bar;
        return captured != null ? captured : knownBar;
    }

    /**
     * Called once fonts are (re)loaded. Captured markers are forgotten, since they belong
     * to the pack loaded before, and Wynncraft's own are used if every glyph of theirs is
     * drawn now.
     */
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

    /**
     * Records the marker sitting at the start of a guild line: the leading run of
     * fragments drawn in a font other than the one carrying the message text, taken
     * from the start of the line up to {@code badgeStart}. Long runs are the arrow,
     * short ones the bar.
     */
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
            // The marker is drawn in a font of its own. Everything else ahead of the
            // badge, such as a timestamp added by another mod and the spaces around it,
            // uses the default font, which is what keeps it out of the capture.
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

    /**
     * Whether {@code message} opens with Wynncraft's guild arrow, whichever icon it holds,
     * or its bar, as every guild line does. Text in the default font ahead of the marker,
     * such as a timestamp another mod adds, is skipped. The marker's font and colour must
     * match too, which keeps out party chat: its arrow differs from the guild's only by icon
     * and colour.
     */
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

    /** Keep server line breaks, but let the chat wrapper draw the continuation markers once. */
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

    /** Same font, colour and glyphs, allowing {@code iconSlots} codepoints to differ. */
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

    /** Forgets every marker, captured or known. */
    public static void reset() {
        arrow = null;
        bar = null;
        knownArrow = null;
        knownBar = null;
    }
}
