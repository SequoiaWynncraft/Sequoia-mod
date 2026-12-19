package com.seqwawa.seq.utils.rendering;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.Vec3;

public record WorldQuads(WorldRenderContext context) {
    public static void register(Consumer<WorldQuads> handler) {
        WorldRenderEvents.BEFORE_DEBUG_RENDER.register(context -> handler.accept(new WorldQuads(context)));
    }

    public Vec3 camera() {
        return Minecraft.getInstance().gameRenderer.getMainCamera().position();
    }

    public void draw(SubmitNodeCollector.CustomGeometryRenderer geometry) {
        geometry.render(context.matrices().last(), context.consumers().getBuffer(RenderTypes.debugQuads()));
    }
}
