package com.seqwawa.seq.images;

import com.seqwawa.seq.model.ChatEmoji;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** An index of the bundled PNGs. Only images actually used in chat are opened, on a worker. */
final class UnicodeEmojis {
    private static final Map<String, String> ASSETS = index();

    private UnicodeEmojis() {}

    private static Map<String, String> index() {
        var assets = new HashMap<String, String>();
        try (var stream = UnicodeEmojis.class.getResourceAsStream("/twemoji/index.txt")) {
            if (stream == null) return Map.of();
            var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.US_ASCII));
            for (String name; (name = reader.readLine()) != null; ) {
                var token = new StringBuilder();
                for (String point : name.split("-")) token.appendCodePoint(Integer.parseInt(point, 16));
                assets.put(token.toString().replace("\uFE0F", ""), "twemoji/" + name);
            }
        } catch (IOException | IllegalArgumentException badIndex) {
            return Map.of();
        }
        return Map.copyOf(assets);
    }

    static ChatEmoji.Unicode find(String token) {
        // Keep ordinary text symbols (©, arrows, numbers) in the player's font. VS16 explicitly
        // selects emoji presentation, VS15 selects text. Twemoji omits some VS16s in filenames.
        int first = token.codePointAt(0);
        if (token.indexOf('\uFE0E') >= 0) return null;
        if (first < 0x10000 && !Character.isEmojiPresentation(first) && first != 0x2764
                && token.indexOf('\uFE0F') < 0 && token.indexOf('\u20E3') < 0) return null;
        String id = ASSETS.get(token.replace("\uFE0F", ""));
        return id == null ? null : new ChatEmoji.Unicode(token, id);
    }

    static byte[] read(ChatEmoji.Unicode emoji) throws IOException {
        try (var stream = UnicodeEmojis.class.getResourceAsStream("/" + emoji.assetId() + ".png")) {
            if (stream == null) throw new IOException("Missing bundled emoji");
            return stream.readAllBytes();
        }
    }
}
