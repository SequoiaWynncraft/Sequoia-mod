package com.seqwawa.seq.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A Discord custom emoji in a bridged message, as the {@code discord_chat} field {@code emojis} lists it:
 * one entry for each {@code :name:} the message text holds, in order, repeats included.
 *
 * @param name the emoji's name, which the text shows between colons
 * @param id the emoji's Discord id
 * @param animated whether Discord serves it as an animation
 */
public record DiscordEmoji(String name, long id, boolean animated) implements ChatEmoji {
    @Override
    public String assetId() {
        return Long.toString(id);
    }

    /** Entries the backend sends at most; any after these are ignored. */
    public static final int MAX_PER_MESSAGE = 64;

    /** Discord's emoji names: letters, digits and underscores, up to 32. */
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,32}");
    private static final Pattern ID = Pattern.compile("[0-9]{1,19}");

    /**
     * The entries of a message's {@code emojis} field. An absent, null or malformed field gives none; an
     * entry without a valid name or a positive decimal id is skipped. Never throws.
     */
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

    /** One entry, or null when it is malformed. */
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

    /** A string or a number's own digits; anything else is null. */
    private static String string(JsonElement value) {
        if (value == null || !value.isJsonPrimitive()) return null;
        JsonPrimitive primitive = value.getAsJsonPrimitive();
        return primitive.isString() || primitive.isNumber() ? primitive.getAsString() : null;
    }

    /** The emoji as the message text shows it. */
    public String token() {
        return ":" + name + ":";
    }
}
