package com.seqwawa.seq.model;

import com.google.gson.JsonElement;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public record DiscordSticker(String id, String name, int format) implements ChatEmoji {
    public static List<DiscordSticker> parseAll(JsonElement field) {
        if (field == null || !field.isJsonArray() || field.getAsJsonArray().size() > 3) return List.of();
        var stickers = new ArrayList<DiscordSticker>();
        for (var item : field.getAsJsonArray()) {
            if (!item.isJsonObject()) return List.of();
            var object = item.getAsJsonObject();
            String id = string(object.get("id"));
            String name = string(object.get("name"));
            var format = object.get("format_type");
            if (!id.matches("[1-9][0-9]{0,19}") || name.isBlank() || name.length() > 60
                    || name.chars().anyMatch(Character::isISOControl) || name.contains("§")
                    || format == null || !format.isJsonPrimitive() || !format.getAsJsonPrimitive().isNumber()
                    || !format.getAsString().matches("[0-9]{1,3}")) return List.of();
            stickers.add(new DiscordSticker(id, name, format.getAsInt()));
        }
        return List.copyOf(stickers);
    }

    private static String string(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : "";
    }

    @Override public String token() {
        return "[Sticker: " + name + "]";
    }

    @Override public String assetId() {
        return "sticker/" + format + "/" + id;
    }

    @Override public boolean animated() {
        return format == 2 || format == 4;
    }

    public URI picture() {
        return switch (format) {
            case 1 -> URI.create("https://cdn.discordapp.com/stickers/" + id + ".png");
            case 2 -> webp(320);
            case 4 -> URI.create("https://media.discordapp.net/stickers/" + id + ".gif");
            default -> null;
        };
    }

    public URI webp(int size) {
        return URI.create("https://media.discordapp.net/stickers/" + id + ".webp?size=" + size + "&animated=true");
    }

    public static String withoutFallback(String body, List<DiscordSticker> stickers) {
        if (stickers.isEmpty()) return body;
        String suffix = stickers.stream().map(s -> s.picture() == null ? s.token() : s.picture().toString())
                .collect(Collectors.joining("\n"));
        if (body.equals(suffix)) return "";
        return body.endsWith("\n" + suffix) ? body.substring(0, body.length() - suffix.length() - 1) : body;
    }
}
