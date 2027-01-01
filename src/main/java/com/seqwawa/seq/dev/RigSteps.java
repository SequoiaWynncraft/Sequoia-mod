package com.seqwawa.seq.dev;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.math.BigDecimal;

final class RigSteps {

    private RigSteps() {}

    record Step(String word, String argument) {

        static Step parse(String line) {
            String[] words = line.strip().split("\\s+", 2);
            return new Step(words[0], words.length > 1 ? words[1] : "");
        }

        Step rest() {
            return parse(argument);
        }
    }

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
            }
            return new JsonPrimitive(raw);
        }
        try {
            return new JsonPrimitive(new BigDecimal(raw));
        } catch (NumberFormatException notANumber) {
            return new JsonPrimitive(raw);
        }
    }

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
