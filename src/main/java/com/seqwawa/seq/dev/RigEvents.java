package com.seqwawa.seq.dev;

import com.seqwawa.seq.client.SeqClient;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

final class RigEvents {

    static final String URL_PROPERTY = "seq.events.url";
    static final String PATH = "/api/events/active";

    private static final Pattern STAMP = Pattern.compile("@now([+-])([^@]+)@");
    private static final AtomicInteger SERVED = new AtomicInteger();

    private static HttpServer server;
    private static volatile byte[] answer = "{\"events\":[]}".getBytes(StandardCharsets.UTF_8);

    private RigEvents() {}

    static String stamp(String fixture, Instant now) {
        Matcher matcher = STAMP.matcher(fixture);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            Duration offset = Duration.parse(matcher.group(2));
            Instant at = matcher.group(1).equals("+") ? now.plus(offset) : now.minus(offset);
            matcher.appendReplacement(out, at.toString());
        }
        matcher.appendTail(out);
        return out.toString();
    }

    static synchronized void serve(Path fixture) throws IOException {
        answer = stamp(Files.readString(fixture), Instant.now()).getBytes(StandardCharsets.UTF_8);
        if (server != null) return;
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext(PATH, exchange -> {
            byte[] body = answer;
            boolean bearer = String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")).startsWith("Bearer ");
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
            SeqClient.LOGGER.info("[Bridge rig] Served the events fixture (bearer token sent: {})", bearer);
            SERVED.incrementAndGet();
        });
        server.start();
        System.setProperty(URL_PROPERTY, "http://127.0.0.1:" + server.getAddress().getPort() + PATH);
    }

    static int served() {
        return SERVED.get();
    }

    static boolean refetch() {
        try {
            Class<?> service = Class.forName("com.seqwawa.seq.managers.GuildEventsService");
            Object current = service.getMethod("getInstance").invoke(null);
            service.getMethod("refreshNow").invoke(current);
            return true;
        } catch (ClassNotFoundException before) {
            SeqClient.LOGGER.info("[Bridge rig] This revision has no guild events");
            return false;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    static Screen screen() {
        try {
            return (Screen) Class.forName("com.seqwawa.seq.ui.EventsScreen").getConstructor(Screen.class)
                    .newInstance((Screen) null);
        } catch (ClassNotFoundException before) {
            return new com.seqwawa.seq.ui.QuestBoardScreen(null);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    static Component raidLine(String player, String raid) {
        return Component.literal("")
                .withStyle(ChatFormatting.AQUA)
                .append(Component.literal(WynncraftGuildChatLine.GUILD_ARROW)
                        .withStyle(Style.EMPTY.withFont(WynncraftGuildChatLine.MARKER_FONT)))
                .append(Component.literal(" " + player + " finished " + raid
                        + " and claimed 2x Aspects, 2048x Emeralds, and +10367m Guild Experience"));
    }
}
