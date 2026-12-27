package com.seqwawa.seq.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.ui.unlock.PreviewClient;
import java.util.List;
import java.util.Locale;

record HudKeys(boolean straight, boolean grid, boolean free) {
    private static final boolean MAC = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
    static final String CTRL = MAC ? "Cmd" : "Ctrl";
    static final String ALT = MAC ? "Option" : "Alt";

    record Help(String keys, String what) {}

    static final List<Help> ALL = List.of(
            new Help("Shift", "Move in a straight line"),
            new Help(CTRL, "Move on a grid"),
            new Help(CTRL + " Shift", "Straight line on the grid"),
            new Help(ALT, "Move without snapping"),
            new Help("Esc", "Put it back while dragging"),
            new Help("Scroll", "Resize"),
            new Help("Arrows", "Nudge, or more with Shift"),
            new Help(CTRL + " Arrows", "Jump to the next edge or center"),
            new Help("Tab", "Choose the next piece"),
            new Help("Delete", "Hide or show"),
            new Help(CTRL + " Z", "Undo"),
            new Help(CTRL + " Y", "Redo"),
            new Help(CTRL + " C", "Copy your layout"),
            new Help(CTRL + " V", "Try a copied layout"));

    static HudKeys now() {
        int pretend = PreviewClient.keys;
        if (pretend != 0) {
            return new HudKeys((pretend & InputConstants.MOD_SHIFT) != 0, (pretend & InputConstants.MOD_CONTROL) != 0,
                    (pretend & InputConstants.MOD_ALT) != 0);
        }
        return new HudKeys(SeqClient.mc.hasShiftDown(), SeqClient.mc.hasControlDown(), SeqClient.mc.hasAltDown());
    }

    static boolean control(int modifiers) {
        return (modifiers & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0;
    }

    static boolean shift(int modifiers) {
        return (modifiers & InputConstants.MOD_SHIFT) != 0;
    }
}
