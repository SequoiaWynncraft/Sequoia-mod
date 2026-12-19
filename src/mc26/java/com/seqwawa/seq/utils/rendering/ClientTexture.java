package com.seqwawa.seq.utils.rendering;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

public final class ClientTexture {
    private static final Map<Identifier, TextureResources> OWNED = new HashMap<>();

    static {
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            OWNED.values().forEach(TextureResources::close);
            OWNED.clear();
        });
    }

    private final Identifier id;
    private final TextureResources resources;

    public ClientTexture(Identifier id, int width, int height, boolean smooth) {
        this(id, create(id, width, height, smooth));
    }

    public ClientTexture(Identifier id, NativeImage image) {
        this(id, TextureResources.from2dImage(id::toString, image));
    }

    private ClientTexture(Identifier id, TextureResources resources) {
        this.id = id;
        this.resources = resources;
        try {
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(resources));
        } catch (Throwable failure) {
            resources.close();
            throw failure;
        }
        var previous = OWNED.put(id, resources);
        if (previous != null) previous.close();
    }

    private static TextureResources create(Identifier id, int width, int height, boolean smooth) {
        var device = RenderSystem.getDevice();
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(smooth ? FilterMode.LINEAR : FilterMode.NEAREST);
        var texture = device.createTexture(id::toString, GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        try {
            return new TextureResources(texture, device.createTextureView(texture), sampler);
        } catch (Throwable failure) {
            texture.close();
            throw failure;
        }
    }

    public static int maxSize() {
        return RenderSystem.getDevice().getDeviceInfo().limits().maxTextureSizeForFormat(GpuFormat.RGBA8_UNORM);
    }

    public Identifier id() {
        return id;
    }

    public boolean isRegistered() {
        return Minecraft.getInstance().getTextureManager().getTexture(id) == resources;
    }

    public GpuTextureView getTextureView() {
        return resources.textureView();
    }

    public void upload(ByteBuffer pixels, int x, int y, int width, int height) {
        RenderSystem.getDevice().createCommandEncoder()
                .writeToTexture(resources.texture(), pixels, 0, 0, x, y, width, height);
    }

    public void release() {
        if (OWNED.remove(id, resources)) {
            Minecraft.getInstance().getTextureManager().release(id);
            resources.close();
        }
    }
}
