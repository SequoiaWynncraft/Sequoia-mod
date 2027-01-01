package com.seqwawa.seq.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seqwawa.seq.RegistryTest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ResourcePackItemModelScannerTest extends RegistryTest {
    @TempDir
    Path pack;

    @Test
    void opensAModelOnceAndOnlyWhenItsTextureIsAskedFor() throws IOException {
        write("items/oak_boat.json", """
                {"model": {"entries": [
                    {"threshold": 5, "model": {"model": "minecraft:item/ring"}},
                    {"threshold": 6, "model": {"model": "minecraft:item/ring"}},
                    {"threshold": 7, "model": {"model": "minecraft:item/missing"}},
                    {"threshold": 8, "model": {"model": "minecraft:item/Not A Path"}}]}}""");
        try (var resources = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, List.of(new PathPackResources(
                new PackLocationInfo("test", Component.literal("test"), PackSource.BUILT_IN, Optional.empty()), pack)))) {
            ResourcePackItemModelScanner scanner = new ResourcePackItemModelScanner();
            assertTrue(scanner.scan(resources));
            assertEquals(Set.of(5, 6, 7, 8), scanner.getThresholds("oak_boat"));

            Path model = write("models/item/ring.json", "{\"textures\": {\"0\": \"item/ring_texture\"}}");
            assertEquals("item/ring_texture", scanner.getTextureForThreshold("oak_boat", 5));
            Files.delete(model);
            assertEquals("item/ring_texture", scanner.getTextureForThreshold("oak_boat", 6));
            assertEquals("item/ring_texture", scanner.getTextureForThreshold("oak_boat", 65536 + 5));
            assertNull(scanner.getTextureForThreshold("oak_boat", 7));
            assertNull(scanner.getTextureForThreshold("oak_boat", 8));
            assertNull(scanner.getModelContent("oak_boat", 7));
            assertNull(scanner.getModelContent("oak_boat", 8));
            assertNull(scanner.getTextureForThreshold("oak_boat", 9));

            scanner.reset();
            assertNull(scanner.getTextureForThreshold("oak_boat", 5));
        }
    }

    private Path write(String path, String text) throws IOException {
        Path file = pack.resolve("assets/minecraft").resolve(path);
        Files.createDirectories(file.getParent());
        return Files.writeString(file, text);
    }
}
