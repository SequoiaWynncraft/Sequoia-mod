package com.seqwawa.seq.chat;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.managers.PacketNameResolver;
import com.seqwawa.seq.utils.ComponentTextEditor;
import com.seqwawa.seq.utils.PacketTextNormalizer;
import com.seqwawa.seq.utils.WynncraftTextShaderColor;
import java.util.regex.Pattern;
import net.minecraft.client.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.ARGB;

record NicknameReveal(int end, Component suffix) {
    private static final NicknameReveal NONE = new NicknameReveal(0, null);
    private static final Cache<GuiMessage, NicknameReveal> REVEALS =
            CacheBuilder.newBuilder().weakKeys().maximumSize(512).build();

    static NicknameReveal forMessage(GuiMessage message) {
        if (!SeqClient.revealNicknamesSetting.getValue()) return NONE;
        NicknameReveal reveal = REVEALS.getIfPresent(message);
        if (reveal == null) {
            reveal = resolve(message.content());
            REVEALS.put(message, reveal);
        }
        return reveal;
    }

    private static NicknameReveal resolve(Component content) {
        if (BridgeLines.lineKind(content) == BridgeLines.LineKind.BRIDGE) return NONE;
        var fragments = ComponentTextEditor.flatten(content);
        int start = 0;
        for (int i = 0; i < fragments.size(); i++) {
            var fragment = fragments.get(i);
            if (!marked(fragment.style())) {
                start += fragment.text().length();
                continue;
            }
            int end = start + fragment.text().length();
            while (i + 1 < fragments.size() && marked(fragments.get(i + 1).style())) {
                end += fragments.get(++i).text().length();
            }
            String text = ComponentTextEditor.textOf(fragments);
            while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
            var name = PacketNameResolver.from(content).resolveRaw(
                    text, start, end, PacketNameResolver.Policy.CHAT, "chat.speaker");
            if (name.username() == null) return NONE;
            boolean insertionOnly = name.source() == PacketNameResolver.Source.INSERTION
                    && fragment.style().getHoverEvent() == null;
            if (name.source() != PacketNameResolver.Source.HOVER && !insertionOnly) return NONE;
            if (alreadyShown(text, start, end, name)) return NONE;

            Style style = fragments.get(i).style();
            int rgb = style.getColor() == null ? 0xFFFFFF : style.getColor().getValue();
            var dim = WynncraftTextShaderColor.safeTextColor(ARGB.scaleRGB(rgb, 0.72f));
            return new NicknameReveal(end, Component.literal(" " + name.username())
                    .withStyle(style.withItalic(false).withColor(dim)));
        }
        return NONE;
    }

    private static boolean marked(Style style) {
        return PacketNameResolver.extractHoverRealUsername(style) != null
                || (style.isItalic() && PacketNameResolver.extractInsertionUsername(style) != null);
    }

    private static boolean alreadyShown(String text, int start, int end, PacketNameResolver.Resolution name) {
        String before = PacketTextNormalizer.normalizeForParsing(text.substring(0, start));
        String after = PacketTextNormalizer.normalizeForParsing(text.substring(end));
        if (before.endsWith("/") || after.startsWith("/") || after.startsWith("(")) return true;

        Pattern account = Pattern.compile("(?i)\\b" + Pattern.quote(name.username()) + "\\b");
        return account.matcher(name.display()).find()
                || account.matcher(before.substring(before.lastIndexOf(' ') + 1)).matches()
                || account.matcher(after).lookingAt();
    }

    GuiMessage layout(GuiMessage message, Component content) {
        if (this == NONE) return content == message.content() ? message : ChatMessages.withContent(message, content);
        int insertAt = end;
        if (content != message.content()) {
            String original = message.content().getString();
            String tagged = content.getString();
            if (!tagged.regionMatches(0, original, 0, end)) insertAt += tagged.length() - original.length();
        }
        var fragments = ComponentTextEditor.insertAt(ComponentTextEditor.flatten(content), insertAt, suffix);
        return ChatMessages.withContent(message, ComponentTextEditor.toComponent(fragments));
    }
}
