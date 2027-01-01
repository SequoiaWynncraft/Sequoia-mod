package com.seqwawa.seq.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.config.ConfigManager;
import com.seqwawa.seq.images.BridgeMedia;
import com.seqwawa.seq.images.ImagePreviewSettings;
import com.seqwawa.seq.model.DiscordSticker;
import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImageBridgeIntegrationTest {
    private static final String BARE = "https://cdn.discordapp.com/attachments/1/2/test.gif";
    private static final String SIGNED = BARE + "?ex=abc&is=def&hm=123";
    private static final String VIDEO = "https://static.klipy.com/ii/test/preview.mp4";

    @TempDir
    Path directory;

    private ConnectionHarness harness;
    private final AtomicReference<ConnectionManager.DiscordChatMessage> received = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        harness = new ConnectionHarness(directory);
        ConnectionManager.listen(ConnectionManager.Inbound.DISCORD_CHAT, received::set);
        harness.connectAsMember();
        ImagePreviewSettings.setting().setValue(true);
        ImagePreviewSettings.mediaSetting().reset();
        BridgeMedia.clear();
    }

    @AfterEach
    void tearDown() {
        harness.close();
        ImagePreviewSettings.setting().reset();
        ImagePreviewSettings.mediaSetting().reset();
        BridgeMedia.clear();
    }

    private String payload(String type, String text, String media) {
        var json = new JsonObject();
        json.addProperty("type", type);
        json.addProperty("username", "BridgeTester");
        json.addProperty("discord_id", "123");
        if (text != null) json.addProperty("message", text);
        var urls = new JsonArray();
        urls.add(media);
        json.add("media_urls", urls);
        return json.toString();
    }

    @Test
    void stickerMetadataReplacesOnlyTheMatchingSuffixAndKeepsTheQuote() {
        harness.receive("""
                {"type":"discord_chat","username":"Oak","message":"Replying to Ash: hello",
                 "text":"hello\\nhttps://cdn.discordapp.com/stickers/7.png\\nhttps://cdn.discordapp.com/stickers/7.png\\n[Sticker: Cheer]",
                 "stickers":[{"name":"Wave","id":"7","format_type":1},{"name":"Cheer","id":"9","format_type":3}],
                 "reply":{"name":"Ash","excerpt":"[Sticker: Dance]","media_urls":["https://media.discordapp.net/stickers/8.gif"],
                          "stickers":[{"name":"Dance","id":"8","format_type":4}]}}""");
        var chat = received.get();
        assertEquals("hello\nhttps://cdn.discordapp.com/stickers/7.png", chat.message());
        assertEquals(List.of(new DiscordSticker("7", "Wave", 1), new DiscordSticker("9", "Cheer", 3)), chat.stickers());
        assertEquals(List.of(new DiscordSticker("8", "Dance", 4)), chat.reply().stickers());
        assertEquals("", chat.reply().excerpt());
        assertTrue(chat.reply().mediaUrls().isEmpty());
    }

    @Test
    void aStickerOnlyMessageKeepsItsSenderButHiddenMediaHidesIt() {
        String frame = """
                {"type":"discord_chat","username":"Oak","media_urls":[],
                 "message":"https://media.discordapp.net/stickers/42.webp?size=320&animated=true",
                 "stickers":[{"id":"42","name":"Good Luck","format_type":2}]}""";
        harness.receive(frame);
        assertEquals("Oak", received.get().username());
        assertEquals("", received.get().message());
        assertTrue(received.get().stickers().getFirst().animated());
        received.set(null);
        ImagePreviewSettings.mediaSetting().setValue(false);
        harness.receive(frame);
        assertNull(received.get());
        harness.receive(frame.replace("https:", "hello\\nhttps:"));
        assertEquals("hello", received.get().message());
        assertTrue(received.get().stickers().isEmpty());
    }

    @Test
    void malformedOrMismatchedMetadataLeavesTheLinkAlone() {
        String frame = """
                {"type":"discord_chat","username":"Oak","message":"https://cdn.discordapp.com/stickers/7.png",
                 "stickers":[{"name":"Wave","id":"8","format_type":1}]}""";
        for (String id : List.of("8", "../7", "7?x=1")) {
            received.set(null);
            harness.receive(frame.replace("8", id));
            assertEquals("https://cdn.discordapp.com/stickers/7.png", received.get().message());
            assertTrue(received.get().stickers().isEmpty());
        }
    }

    @Test
    void signedAttachmentReachesTheChatHandlerWithItsSender() throws Exception {
        harness.receive(payload("discord_chat", BARE, SIGNED));

        assertNotNull(received.get());
        assertEquals(SIGNED, received.get().message());
        assertEquals("BridgeTester", received.get().username());
        assertEquals("123", received.get().discordId());
        assertEquals(URI.create(SIGNED), BridgeMedia.resolve(URI.create(BARE)));
    }

    @Test
    void hiddenMediaDropsMediaOnlyMessagesBeforeDispatchAndPreservesTextAndIdentity() throws Exception {
        ImagePreviewSettings.mediaSetting().setValue(false);
        assertFalse(ImagePreviewSettings.enabled());
        harness.receive(payload("discord_chat", BARE, SIGNED));
        assertNull(received.get());
        harness.receive(payload("discord_media", null, VIDEO));
        assertNull(received.get());
        harness.receive(payload("discord_chat", "hello " + BARE + " https://example.com/help", SIGNED));
        assertEquals("hello https://example.com/help", received.get().message());
        assertEquals("BridgeTester", received.get().username());
        assertEquals("123", received.get().discordId());
    }

    @Test
    void mediaVisibilityPersistsWithoutLosingTheSavedPreviewOptIn() throws Exception {
        Files.writeString(directory.resolve("config.json"), "{\"chat.show_image_previews\":true}");
        ConfigManager config = SeqClient.configManager;
        config.register(ImagePreviewSettings.mediaSetting());
        config.register(ImagePreviewSettings.setting());
        config.load();
        assertTrue(ImagePreviewSettings.enabled(), "legacy preview opt-in must still work");
        ImagePreviewSettings.mediaSetting().setValue(false);
        config.save();
        ImagePreviewSettings.mediaSetting().reset();
        ImagePreviewSettings.setting().reset();
        config.load();
        assertTrue(ImagePreviewSettings.hidden());
        assertFalse(ImagePreviewSettings.enabled());
        assertTrue(ImagePreviewSettings.setting().getValue());
        ImagePreviewSettings.mediaSetting().setValue(true);
        assertTrue(ImagePreviewSettings.enabled());
        ImagePreviewSettings.setting().setValue(false);
        String original = payload("discord_chat", BARE, SIGNED);
        harness.receive(original);
        assertEquals(BARE, received.get().message(), "links mode must preserve the original URL");
    }

    @Test
    void mediaUpdatesRespectIgnoredBridgeUsers() throws Exception {
        SeqClient.configManager.addIgnoredBridgeUser("BridgeTester");
        harness.receive(payload("discord_media", null, VIDEO));
        assertNull(received.get());

        SeqClient.configManager.removeIgnoredBridgeUser("BridgeTester");
        harness.receive(payload("discord_media", null, VIDEO));
        assertNotNull(received.get());
        assertEquals(VIDEO, received.get().message());
        assertEquals("BridgeTester", received.get().username());
    }
}
