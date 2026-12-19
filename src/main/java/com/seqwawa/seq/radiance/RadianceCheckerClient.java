package com.seqwawa.seq.radiance;

import com.seqwawa.seq.client.SeqClient;
import com.seqwawa.seq.network.WynncraftServerPolicy;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

public final class RadianceCheckerClient {
    private RadianceCheckerClient() {}

    public static void initialize() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES)
                .registerReloader(
                        Identifier.fromNamespaceAndPath("seq", "radiance_pack_scanner"),
                        new ResourceManagerReloadListener() {
                            @Override
                            public void onResourceManagerReload(ResourceManager manager) {
                                ResourcePackModelScanner.reset();
                                ResourcePackModelScanner.scan(manager);
                            }
                        });

        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath("seq", "radiance_checker"),
                (guiGraphics, ignored) -> {
                    if (isEnabled()) {
                        PingRenderer.renderOverlay(guiGraphics);
                    }
                });
    }

    public static void tick(Minecraft client) {
        if (!isEnabled()) {
            reset();
            return;
        }

        EntityDebugTracker.tick(client);
        PingManager.tick(client);
        RadianceInvestigationProbe.tick(client);
    }

    public static boolean isEnabled() {
        return WynncraftServerPolicy.isCurrentServerAllowed()
                && (SeqClient.radianceCheckerSetting == null || SeqClient.radianceCheckerSetting.getValue());
    }

    public static void reset() {
        EntityDebugTracker.reset();
        PingManager.clear();
        RadianceInvestigationProbe.clear();
    }
}
