package com.seqwawa.seq.mixins;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.seqwawa.seq.chat.BridgeLines;
import com.seqwawa.seq.chat.ChatLines;
import com.seqwawa.seq.images.EmoteLineView;
import com.seqwawa.seq.integrations.WynntilsChatAccess;
import com.seqwawa.seq.managers.PrivateMessageGuildTagDecorator;
import com.seqwawa.seq.managers.PrivateMessageGuildTagView;
import java.util.List;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hands every chat line to {@link ChatLines} as it is added and as it is laid out, and
 * keeps this chat's views that lay private messages and emote lines out again in place.
 */
@Mixin(ChatComponent.class)
public class ChatComponentMixin {

    @Inject(method = "clearMessages", at = @At("HEAD"))
    private void seq$resetChatSequences(boolean clearSentMessages, CallbackInfo ci) {
        BridgeLines.resetChatSequences();
    }

    @Unique
    private final Runnable seq$refreshGuildTags = this::seq$updateGuildTagLines;

    @Unique
    private final PrivateMessageGuildTagView seq$guildTagView = new PrivateMessageGuildTagView(
            () -> PrivateMessageGuildTagDecorator.queueRefresh(seq$refreshGuildTags));

    /** Messages holding Discord emotes, laid out again in place when an emote's image arrives. */
    @Unique
    private final EmoteLineView seq$emoteLines = new EmoteLineView(this::seq$updateEmoteLines);

    @Unique
    private int seq$chatHistoryLimit = 100;

    @Shadow
    private List<GuiMessage.Line> trimmedMessages;

    @Shadow
    private int chatScrollbarPos;

    @Shadow
    public int getLinesPerPage() {
        throw new AssertionError();
    }

    @ModifyExpressionValue(method = "addMessageToDisplayQueue", at = @At(value = "CONSTANT", args = "intValue=100"))
    private int seq$captureHistoryLimit(int limit) {
        seq$chatHistoryLimit = limit;
        return limit;
    }

    @Unique
    private void seq$updateGuildTagLines() {
        chatScrollbarPos = seq$guildTagView.refresh(
                trimmedMessages, chatScrollbarPos, getLinesPerPage(), seq$chatHistoryLimit,
                WynntilsChatAccess::postAddedLine);
    }

    @Unique
    private void seq$updateEmoteLines() {
        chatScrollbarPos = seq$emoteLines.refresh(
                trimmedMessages, chatScrollbarPos, getLinesPerPage(), seq$chatHistoryLimit,
                WynntilsChatAccess::postAddedLine);
    }

    /** Every chat line, in the order {@link ChatLines#decorate} gives. */
    @ModifyVariable(
            method =
                    "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V",
            at = @At("HEAD"),
            argsOnly = true,
            index = 1)
    private Component seq$decorateChatLine(Component message) {
        return ChatLines.decorate(message);
    }

    /** Every visual line, laid out as {@link ChatLines#split} says. */
    @WrapOperation(
            method = "addMessageToDisplayQueue",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"))
    private List<FormattedCharSequence> seq$splitChatLine(
            GuiMessage message, Font font, int maxWidth, Operation<List<FormattedCharSequence>> split) {
        return ChatLines.split(message, font, maxWidth, seq$guildTagView, seq$emoteLines,
                (line, lineFont, width) -> split.call(line, lineFont, width));
    }
}
