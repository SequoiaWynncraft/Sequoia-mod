package com.seqwawa.seq.utils.rendering;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.Vec3;

public record WorldQuads(LevelSubmitContext context) {
    public static void register(Consumer<WorldQuads> handler) {
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> handler.accept(new WorldQuads(context)));
    }

    public Vec3 camera() {
        return context.levelState().cameraRenderState.pos;
    }

    public void draw(SubmitNodeCollector.CustomGeometryRenderer geometry) {
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.debugQuads(), geometry);
    }
}
