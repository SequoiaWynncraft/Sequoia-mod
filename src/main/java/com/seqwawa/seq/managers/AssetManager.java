package com.seqwawa.seq.managers;

import com.seqwawa.seq.utils.rendering.UiImage;
import com.seqwawa.seq.utils.rendering.UiRenderer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;

public final class AssetManager {
    private static Map<String, UiImage> images = Map.of();

    private AssetManager() {}

    public static void load() {
        var mod = FabricLoader.getInstance().getModContainer("seq").orElseThrow();
        Path root = mod.findPath("assets/seq").orElseThrow();
        try {
            for (String face : List.of(UiRenderer.FONT, UiRenderer.BOLD, UiRenderer.ICONS, UiRenderer.PIXEL)) {
                UiRenderer.registerFont(face, ByteBuffer.wrap(Files.readAllBytes(root.resolve("fonts/" + face + ".ttf"))));
            }
            Map<String, UiImage> loaded = new HashMap<>();
            for (String folder : List.of("", "textures/map", "textures/leaf", "textures/unlock", "textures/badges")) {
                String prefix = folder.equals("textures/badges") ? "badge:" : "";
                try (var files = Files.newDirectoryStream(root.resolve(folder), "*.png")) {
                    for (Path file : files) {
                        String name = file.getFileName().toString();
                        String key = prefix + name.substring(0, name.length() - 4).toLowerCase(Locale.ROOT);
                        UiImage image = UiRenderer.createImage(ByteBuffer.wrap(Files.readAllBytes(file)), true);
                        if (image != null) loaded.put(key, image);
                    }
                }
            }
            images = Map.copyOf(loaded);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static UiImage get(String name) {
        return name == null ? null : images.get(name);
    }
}
