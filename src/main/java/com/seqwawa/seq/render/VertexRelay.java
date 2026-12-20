package com.seqwawa.seq.render;

import com.mojang.blaze3d.vertex.VertexConsumer;

abstract class VertexRelay implements VertexConsumer {
    protected VertexConsumer target;
}
