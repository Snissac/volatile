package com.volatilelib.mod.core.platform;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;

/** A quad that covers the screen. Client only. */
public final class ScreenQuad {
    private ScreenQuad() {}

    public static VertexBuffer create() {
        BufferBuilder builder = new BufferBuilder(64);
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        builder.vertex(-1, -1, 0).endVertex();
        builder.vertex(1, -1, 0).endVertex();
        builder.vertex(1, 1, 0).endVertex();
        builder.vertex(-1, 1, 0).endVertex();
        VertexBuffer quad = new VertexBuffer(VertexBuffer.Usage.STATIC);
        quad.bind();
        quad.upload(builder.end());
        VertexBuffer.unbind();
        return quad;
    }
}
