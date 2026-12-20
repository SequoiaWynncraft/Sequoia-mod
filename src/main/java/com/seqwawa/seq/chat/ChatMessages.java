package com.seqwawa.seq.chat;

import net.minecraft.client.GuiMessage;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public final class ChatMessages {
    private ChatMessages() {}

    static void show(LocalPlayer player, Component line) {
        player.displayClientMessage(line, false);
    }

    static GuiMessage withContent(GuiMessage original, Component content) {
        return new GuiMessage(original.addedTime(), content, original.signature(), original.tag());
    }

    public static GuiMessage.Line line(GuiMessage message, FormattedCharSequence text, boolean end) {
        return new GuiMessage.Line(message.addedTime(), text, message.tag(), end);
    }
}
