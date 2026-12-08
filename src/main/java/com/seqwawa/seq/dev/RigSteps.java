package com.seqwawa.seq.dev;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;

/** The parts of {@link RigScript} that need no game: splitting steps and building request bodies. */
final class RigSteps {

    private static final Gson GSON = new Gson();

    private RigSteps() {}

    /** A step's first word and the rest of the line, empty when there is none. */
    record Step(String word, String argument) {

        static Step parse(String line) {
            String[] words = line.strip().split("\\s+", 2);
            return new Step(words[0], words.length > 1 ? words[1] : "");
        }

        /** The argument split the same way: its first word and the rest. */
        Step rest() {
            return parse(argument);
        }
    }

    /** {@code \n} becomes a newline and {@code \\} a backslash; every other character stays. */
    static String unescape(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                char escaped = text.charAt(i + 1);
                if (escaped == 'n' || escaped == '\\') {
                    out.append(escaped == 'n' ? '\n' : '\\');
                    i++;
                    continue;
                }
            }
            out.append(c);
        }
        return out.toString();
    }

    /** The rig's {@code POST /discord/messages} body for {@code discord AUTHOR TEXT}. */
    static String discordBody(String argument) {
        Step authorAndText = Step.parse(argument);
        if (authorAndText.word().isEmpty() || authorAndText.argument().isEmpty()) {
            throw new IllegalArgumentException("discord needs an author and a message: discord AUTHOR TEXT");
        }
        JsonObject body = new JsonObject();
        body.addProperty("author", authorAndText.word());
        body.addProperty("content", unescape(authorAndText.argument()));
        return GSON.toJson(body);
    }

    /**
     * A {@code set} value as a setting reads it from the config file: {@code true} and {@code false}
     * are booleans, a number is a number, a JSON string is that string, anything else is a string.
     */
    static JsonElement settingValue(String raw) {
        if (raw.equals("true") || raw.equals("false")) {
            return new JsonPrimitive(Boolean.parseBoolean(raw));
        }
        if (raw.startsWith("\"")) {
            try {
                JsonElement parsed = JsonParser.parseString(raw);
                if (parsed.isJsonPrimitive() && parsed.getAsJsonPrimitive().isString()) {
                    return parsed;
                }
            } catch (JsonParseException ignored) {
                // Not a whole JSON string: the text as it is.
            }
            return new JsonPrimitive(raw);
        }
        try {
            return new JsonPrimitive(new BigDecimal(raw));
        } catch (NumberFormatException notANumber) {
            return new JsonPrimitive(raw);
        }
    }

    /**
     * Whether a setting took {@code wanted}: what it now saves is the same, a colour in any case.
     * Settings ignore values of the wrong type or out of range, so this catches typos.
     */
    static boolean accepted(JsonElement wanted, JsonElement saved) {
        if (wanted.equals(saved)) {
            return true;
        }
        return wanted.isJsonPrimitive()
                && saved.isJsonPrimitive()
                && wanted.getAsJsonPrimitive().isString()
                && saved.getAsJsonPrimitive().isString()
                && wanted.getAsString().equalsIgnoreCase(saved.getAsString());
    }
}
