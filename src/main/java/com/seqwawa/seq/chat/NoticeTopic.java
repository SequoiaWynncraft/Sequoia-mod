package com.seqwawa.seq.chat;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;

/**
 * What a notice of Sequoia's is about. It names the notice's label and colour, and the
 * zero-advance mark every line of it carries (font {@code seq:notice}), so the topic
 * survives another mod copying the line. See {@code docs/chat-notices.md}.
 */
public enum NoticeTopic implements ChatBlock {
    /** Signing in, the socket, the account and what it may do. Sequoia's purple. */
    CONNECTION("Connection", 0xB083FF, ''),
    /** The mod is out of date. Sequoia's gold. */
    UPDATE("Update", 0xE8A33D, ''),
    /** The party finder. Wynncraft's party yellow. */
    PARTY("Party", 0xFFFF55, ''),
    /** Guild rewards, treasury, storage, wars and requests. Wynncraft's guild aqua. */
    GUILD("Guild", 0x55FFFF, ''),
    /** Bombs and world events. */
    WORLD("World", 0x55FF55, ''),
    /** The bridge's ignore list, image previews and guild chat sent from the queue. Discord's lighter blurple. */
    CHAT("Chat", 0x8198E9, ''),
    /** Map, badge and rank diagnostics. */
    DEBUG("Debug", 0xAAAAAA, '');

    private final String label;
    private final TextColor colour;
    private final String lineMark;

    NoticeTopic(String label, int colour, char lineMark) {
        this.label = label;
        this.colour = TextColor.fromRgb(colour);
        this.lineMark = String.valueOf(lineMark);
    }

    /** The word a block of this topic opens with. */
    public String label() {
        return label;
    }

    public TextColor colour() {
        return colour;
    }

    /** The zero-advance mark every line of this topic starts with. */
    String lineMark() {
        return lineMark;
    }

    /** A notice in the normal tone, one chat line per line of {@code text}. */
    public Notice normal(String text) {
        return Notice.of(this, Notice.Tone.NORMAL, text);
    }

    /** A notice in the error tone, one chat line per line of {@code text}. */
    public Notice error(String text) {
        return Notice.of(this, Notice.Tone.ERROR, text);
    }

    /** {@code normal} or {@code error}, as {@code failed} says. */
    public Notice tell(boolean failed, String text) {
        return failed ? error(text) : normal(text);
    }

    /** A notice in the normal tone whose line holds more than text, such as a link or an inline button. */
    public Notice normal(Component line) {
        return Notice.of(this, Notice.Tone.NORMAL, line);
    }
}
