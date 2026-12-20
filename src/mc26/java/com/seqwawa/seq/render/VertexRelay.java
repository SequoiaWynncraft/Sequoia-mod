package com.seqwawa.seq.render;

import com.mojang.blaze3d.vertex.VertexConsumer;

abstract class VertexRelay implements VertexConsumer {
    protected VertexConsumer target;

    @Override
    public VertexConsumer setUv3(float u, float v) {
        target.setUv3(u, v);
        return this;
    }
}
