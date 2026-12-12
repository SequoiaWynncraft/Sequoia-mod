package com.seqwawa.seq.mixins;

import com.seqwawa.seq.managers.GuildRankNametagDecorator;
import com.seqwawa.seq.render.NametagOwner;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(SubmitNodeCollection.class)
public abstract class SubmitNodeCollectionMixin {

    @ModifyVariable(
            method =
                    "submitNameTag(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/world/phys/Vec3;ILnet/minecraft/network/chat/Component;ZIDLnet/minecraft/client/renderer/state/CameraRenderState;)V",
            at = @At("HEAD"),
            argsOnly = true,
            index = 4)
    private Component seq$showGuildRankOnNametag(Component nameTag) {
        return GuildRankNametagDecorator.decorate(NametagOwner.current(), nameTag);
    }
}
