package com.seqwawa.seq.chat;

import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

public final class TestChatMessages {
    private TestChatMessages() {}

    public static GuiMessage message(int time, Component text, GuiMessageTag tag) {
        return new GuiMessage(time, text, null, GuiMessageSource.SYSTEM_CLIENT, tag);
    }

    public static GuiMessage.Line line(int time, String text) {
        return ChatMessages.line(message(time, Component.literal(text), null), FormattedCharSequence.forward(text, Style.EMPTY), true);
    }
}
