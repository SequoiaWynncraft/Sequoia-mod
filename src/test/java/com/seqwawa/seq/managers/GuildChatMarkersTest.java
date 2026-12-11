package com.seqwawa.seq.managers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.seqwawa.seq.utils.ComponentTextEditor;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Wynncraft 2.2's guild arrow and bar are known glyphs of its {@code chat/prefix} font,
 * so with its pack loaded they are used from the first line, before any guild line has
 * been captured.
 */
class GuildChatMarkersTest {

    private static final FontDescription CHAT_PREFIX =
            new FontDescription.Resource(Identifier.withDefaultNamespace("chat/prefix"));

    /** Crest and arrow, as Wynncraft 2.2 sends them and Wynntils' {@code RecipientType.GUILD} matches them. */
    static final String ARROW = new String(new int[] {0xCFFFC, 0xE006, 0xCFFFF, 0xE002, 0xCFFFE}, 0, 5);

    /** The bar under it. */
    static final String BAR = new String(new int[] {0xCFFFC, 0xE001, 0xD0006}, 0, 3);

    private static final GuildChatMarkers.Fonts WYNNCRAFT_PACK =
            (font, codePoint) -> CHAT_PREFIX.equals(font) && (ARROW + BAR).codePoints().anyMatch(c -> c == codePoint);

    private static final GuildChatMarkers.Fonts NO_PACK = (font, codePoint) -> false;

    @BeforeEach
    @AfterEach
    void forget() {
        GuildChatMarkers.reset();
    }

    @Test
    void wynncraftsMarkersAreUsedBeforeAnyGuildLineWhenItsPackDrawsThem() {
        GuildChatMarkers.fontsLoaded(WYNNCRAFT_PACK);

        Style aqua = Style.EMPTY.withColor(ChatFormatting.AQUA).withFont(CHAT_PREFIX);
        assertNotNull(GuildChatMarkers.arrow());
        assertNotNull(GuildChatMarkers.bar());
        assertEquals(new GuildChatMarkers.Marker(ARROW, aqua), GuildChatMarkers.arrow());
        assertEquals(new GuildChatMarkers.Marker(BAR, aqua), GuildChatMarkers.bar());
    }

    @Test
    void withoutWynncraftsPackNothingIsKnown() {
        GuildChatMarkers.fontsLoaded(NO_PACK);

        assertNull(GuildChatMarkers.arrow());
        assertNull(GuildChatMarkers.bar());
    }

    @Test
    void aMarkerIsKnownOnlyWhenEveryOneOfItsGlyphsIsDrawn() {
        GuildChatMarkers.fontsLoaded((font, codePoint) -> WYNNCRAFT_PACK.defines(font, codePoint) && codePoint != 0xE006);

        assertNull(GuildChatMarkers.arrow(), "a pack without the guild crest has another arrow");
        assertNotNull(GuildChatMarkers.bar());
    }

    @Test
    void aCapturedMarkerWins() {
        GuildChatMarkers.fontsLoaded(WYNNCRAFT_PACK);
        Style captured = Style.EMPTY.withFont(new FontDescription.Resource(
                Identifier.fromNamespaceAndPath("wynncraft", "cp")));
        GuildChatMarkers.observe(ComponentTextEditor.flatten(Component.literal("abcd").withStyle(captured)), 4);
        GuildChatMarkers.observe(ComponentTextEditor.flatten(Component.literal("x").withStyle(captured)), 1);

        assertEquals(new GuildChatMarkers.Marker("abcd", captured), GuildChatMarkers.arrow());
        assertEquals(new GuildChatMarkers.Marker("x", captured), GuildChatMarkers.bar());
    }

    @Test
    void aReloadForgetsCapturesAndAsksTheFontsAgain() {
        Style captured = Style.EMPTY.withFont(new FontDescription.Resource(
                Identifier.fromNamespaceAndPath("wynncraft", "cp")));
        GuildChatMarkers.observe(ComponentTextEditor.flatten(Component.literal("abcd").withStyle(captured)), 4);

        GuildChatMarkers.fontsLoaded(NO_PACK);
        assertNull(GuildChatMarkers.arrow(), "the captured glyphs belong to a pack that may be gone");

        GuildChatMarkers.fontsLoaded(WYNNCRAFT_PACK);
        assertEquals(ARROW, GuildChatMarkers.arrow().glyphs());
    }
}
