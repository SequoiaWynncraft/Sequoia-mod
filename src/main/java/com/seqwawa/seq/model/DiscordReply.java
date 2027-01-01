package com.seqwawa.seq.model;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

public record DiscordReply(String name, String excerpt, List<DiscordEmoji> emojis, List<String> mediaUrls,
                           List<DiscordSticker> stickers) {
    public DiscordReply(String name, String excerpt, List<DiscordEmoji> emojis, List<String> mediaUrls) {
        this(name, excerpt, emojis, mediaUrls, List.of());
    }

    public DiscordReply(String name, String excerpt, List<DiscordEmoji> emojis) {
        this(name, excerpt, emojis, List.of());
    }

    public DiscordReply {
        stickers = List.copyOf(stickers);
        emojis = emojis == null ? List.of() : List.copyOf(emojis);
        mediaUrls = mediaUrls == null ? List.of() : List.copyOf(mediaUrls);
    }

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
        var stickers = DiscordSticker.parseAll(object.get("stickers"));
        if (!stickers.isEmpty()) {
            String labels = String.join(" ", stickers.stream().map(DiscordSticker::token).toList());
            if (text.equals(labels)) text = "";
            for (var sticker : stickers) {
                if (sticker.picture() != null) media.remove(sticker.picture().toString());
            }
        }
        return new DiscordReply(name, text.strip().replaceAll("\\s+", " "),
                DiscordEmoji.parseAll(object.get("emojis")), media, stickers);
    }

    private static String string(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString()
                : null;
    }
}
