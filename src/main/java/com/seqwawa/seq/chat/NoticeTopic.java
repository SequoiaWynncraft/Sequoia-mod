package com.seqwawa.seq.chat;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;

public enum NoticeTopic implements ChatBlock {
    CONNECTION("Connection", 0xB083FF, ''),
    UPDATE("Update", 0xE8A33D, ''),
    PARTY("Party", 0xFFFF55, ''),
    GUILD("Guild", 0x55FFFF, ''),
    WORLD("World", 0x55FF55, ''),
    CHAT("Chat", 0x8198E9, ''),
    DEBUG("Debug", 0xAAAAAA, ''),
    EVENTS("Events", 0xFF8FB8, '');

    private final String label;
    private final TextColor colour;
    private final String lineMark;

    NoticeTopic(String label, int colour, char lineMark) {
        this.label = label;
        this.colour = TextColor.fromRgb(colour);
        this.lineMark = String.valueOf(lineMark);
    }

    public String label() {
        return label;
    }

    public TextColor colour() {
        return colour;
    }

    String lineMark() {
        return lineMark;
    }

    public Notice normal(String text) {
        return Notice.of(this, Notice.Tone.NORMAL, text);
    }

    public Notice error(String text) {
        return Notice.of(this, Notice.Tone.ERROR, text);
    }

    public Notice tell(boolean failed, String text) {
        return failed ? error(text) : normal(text);
    }

    public Notice normal(Component line) {
        return Notice.of(this, Notice.Tone.NORMAL, line);
    }
}
