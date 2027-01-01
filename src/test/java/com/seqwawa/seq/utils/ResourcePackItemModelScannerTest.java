package com.seqwawa.seq.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;

class ResourcePackItemModelScannerTest {
    private final List<String> opened = new ArrayList<>();

    @Test
    void opensAModelOnlyWhenItsTextureIsAskedFor() {
        ResourceManager pack = pack(Map.of(
                "items/oak_boat.json", """
                        {"model": {"entries": [
                            {"threshold": 5, "model": {"model": "minecraft:item/ring"}},
                            {"threshold": 6, "model": {"model": "minecraft:item/ring"}},
                            {"threshold": 7, "model": {"model": "minecraft:item/missing"}},
                            {"threshold": 8, "model": {"model": "minecraft:item/Not A Path"}}]}}""",
                "models/item/ring.json", "{\"textures\": {\"0\": \"item/ring_texture\"}}"));
        ResourcePackItemModelScanner scanner = new ResourcePackItemModelScanner();

        assertTrue(scanner.scan(pack));
        assertEquals(Set.of(5, 6, 7, 8), scanner.getThresholds("oak_boat"));
        assertEquals(List.of("items/oak_boat.json"), opened);

        assertEquals("item/ring_texture", scanner.getTextureForThreshold("oak_boat", 5));
        assertEquals("item/ring_texture", scanner.getTextureForThreshold("oak_boat", 6));
        assertEquals("item/ring_texture", scanner.getTextureForThreshold("oak_boat", 65536 + 5));
        assertNull(scanner.getTextureForThreshold("oak_boat", 7));
        assertNull(scanner.getTextureForThreshold("oak_boat", 8));
        assertNull(scanner.getTextureForThreshold("oak_boat", 9));
        assertEquals(List.of("items/oak_boat.json", "models/item/ring.json"), opened);

        scanner.reset();
        assertNull(scanner.getTextureForThreshold("oak_boat", 5));
    }

    private ResourceManager pack(Map<String, String> files) {
        Map<Identifier, Resource> resources = new HashMap<>();
        files.forEach((path, text) -> resources.put(Identifier.fromNamespaceAndPath("minecraft", path),
                new Resource(null, () -> {
                    opened.add(path);
                    return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
                })));
        return new ResourceManager() {
            @Override public Set<String> getNamespaces() { return Set.of("minecraft"); }
            @Override public Optional<Resource> getResource(Identifier id) { return Optional.ofNullable(resources.get(id)); }
            @Override public List<Resource> getResourceStack(Identifier id) { return getResource(id).stream().toList(); }
            @Override public Map<Identifier, Resource> listResources(String folder, Predicate<Identifier> filter) {
                Map<Identifier, Resource> found = new HashMap<>(resources);
                found.keySet().removeIf(id -> !id.getPath().startsWith(folder + "/") || !filter.test(id));
                return found;
            }
            @Override public Map<Identifier, List<Resource>> listResourceStacks(String folder, Predicate<Identifier> filter) { return Map.of(); }
            @Override public Stream<PackResources> listPacks() { return Stream.empty(); }
        };
    }
}
