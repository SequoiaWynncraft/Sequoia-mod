package com.seqwawa.seq.model;

import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.List;

/** An explicit Discord user or role mention. The start is a UTF-16 offset in the displayed body. */
public record DiscordMention(int start, String name, String id, boolean role) {
    public int end() {
        return start + 1 + name.length();
    }

    /** Ignore metadata that no longer agrees with the text, for example after hiding media. */
    public static List<DiscordMention> parseAll(JsonElement field, String text) {
        if (field == null || !field.isJsonArray()) return List.of();
        var result = new ArrayList<DiscordMention>();
        int cursor = 0;
        for (var entry : field.getAsJsonArray()) {
            if (!entry.isJsonObject()) continue;
            var object = entry.getAsJsonObject();
            String name = string(object.get("name"));
            String id = string(object.get("id"));
            var position = object.get("start");
            if (name == null || name.isBlank() || id == null || !id.matches("[0-9]{1,20}")
                    || position == null || !position.isJsonPrimitive()
                    || !position.getAsJsonPrimitive().isNumber()) continue;
            int start;
            try {
                start = Integer.parseInt(position.getAsString());
            } catch (NumberFormatException invalid) {
                continue;
            }
            if (start < cursor || !text.startsWith("@" + name, start)) continue;
            var role = object.get("role");
            var mention = new DiscordMention(start, name, id, role != null && role.isJsonPrimitive() && role.getAsBoolean());
            result.add(mention);
            cursor = mention.end();
            if (result.size() == 64) break;
        }
        return List.copyOf(result);
    }

    private static String string(JsonElement entry) {
        return entry != null && entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()
                ? entry.getAsString() : null;
    }
}
