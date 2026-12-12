package com.seqwawa.seq.model;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/**
 * The message a bridged Discord message replies to, as the {@code discord_chat} field {@code reply} sends it.
 *
 * @param name its author, named as the bridge names senders
 * @param excerpt its text on one line, cut by the backend; empty when it had no text
 * @param emojis the custom emojis behind the excerpt's {@code :name:} tokens, in order
 * @param mediaUrls the original message's image attachments, never the reply's own
 */
public record DiscordReply(String name, String excerpt, List<DiscordEmoji> emojis, List<String> mediaUrls) {
    public DiscordReply(String name, String excerpt, List<DiscordEmoji> emojis) {
        this(name, excerpt, emojis, List.of());
    }

    public DiscordReply {
        emojis = emojis == null ? List.of() : List.copyOf(emojis);
        mediaUrls = mediaUrls == null ? List.of() : List.copyOf(mediaUrls);
    }

    /**
     * The field's reply, or null when it is absent or has no name, so the message shows as it did before
     * replies. The excerpt is kept to one line. Never throws.
     */
    public static DiscordReply parse(JsonElement field) {
        if (field == null || !field.isJsonObject()) return null;
        JsonObject object = field.getAsJsonObject();
        String name = string(object.get("name"));
        if (name == null || name.isBlank()) return null;
        JsonElement excerpt = object.get("excerpt");
        String text = excerpt == null || excerpt.isJsonNull() ? "" : string(excerpt);
        if (text == null) return null;
        var media = new ArrayList<String>();
        JsonElement links = object.get("media_urls");
        if (links != null && links.isJsonArray()) {
            for (var entry : links.getAsJsonArray()) {
                String url = string(entry);
                if (url != null && !url.isBlank()) media.add(url);
                if (media.size() == 4) break;
            }
        }
        return new DiscordReply(name, text.strip().replaceAll("\\s+", " "),
                DiscordEmoji.parseAll(object.get("emojis")), media);
    }

    private static String string(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString()
                : null;
    }
}
