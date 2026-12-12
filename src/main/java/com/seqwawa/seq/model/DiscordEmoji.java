package com.seqwawa.seq.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public record DiscordEmoji(String name, long id, boolean animated) implements ChatEmoji {
    @Override
    public String assetId() {
        return Long.toString(id);
    }

    public static final int MAX_PER_MESSAGE = 64;

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,32}");
    private static final Pattern ID = Pattern.compile("[0-9]{1,19}");

    public static List<DiscordEmoji> parseAll(JsonElement field) {
        if (field == null || !field.isJsonArray()) return List.of();
        JsonArray entries = field.getAsJsonArray();
        List<DiscordEmoji> emojis = new ArrayList<>(Math.min(entries.size(), MAX_PER_MESSAGE));
        for (int index = 0; index < entries.size() && index < MAX_PER_MESSAGE; index++) {
            DiscordEmoji emoji = parse(entries.get(index));
            if (emoji != null) emojis.add(emoji);
        }
        return List.copyOf(emojis);
    }

    static DiscordEmoji parse(JsonElement entry) {
        if (entry == null || !entry.isJsonObject()) return null;
        JsonObject object = entry.getAsJsonObject();
        String name = string(object.get("name"));
        String id = string(object.get("id"));
        if (name == null || id == null || !NAME.matcher(name).matches() || !ID.matcher(id).matches()) return null;
        long value;
        try {
            value = Long.parseLong(id);
        } catch (NumberFormatException tooLarge) {
            return null;
        }
        if (value <= 0) return null;
        JsonElement animated = object.get("animated");
        boolean isAnimated = animated != null
                && animated.isJsonPrimitive()
                && animated.getAsJsonPrimitive().isBoolean()
                && animated.getAsBoolean();
        return new DiscordEmoji(name, value, isAnimated);
    }

    private static String string(JsonElement value) {
        if (value == null || !value.isJsonPrimitive()) return null;
        JsonPrimitive primitive = value.getAsJsonPrimitive();
        return primitive.isString() || primitive.isNumber() ? primitive.getAsString() : null;
    }

    public String token() {
        return ":" + name + ":";
    }
}
