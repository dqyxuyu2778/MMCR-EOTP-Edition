package dev.eotp.edition.integration.hymn;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.eotp.core.EOTPCore;
import java.io.IOException;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;

/** Opaque two-sided view of a detached world. The rim and orbit layers use LiveInk. */
final class HymnSurface extends RenderType {
    private static ShaderInstance light;

    private HymnSurface(String name, VertexFormat format, VertexFormat.Mode mode, int size,
                        boolean crumbling, boolean sort, Runnable begin, Runnable end) {
        super(name, format, mode, size, crumbling, sort, begin, end);
    }

    static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(), EOTPCore.id("hymn_surface"),
                DefaultVertexFormat.POSITION_TEX_COLOR), shader -> light = shader);
    }

    static RenderType solid(ResourceLocation texture) { return layer(texture, false, true); }
    private static RenderType layer(ResourceLocation texture, boolean blend, boolean depth) {
        return create("hymn_" + texture.getPath(), DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS,
                1024, false, blend, CompositeState.builder()
                        .setShaderState(new ShaderStateShard(() -> light))
                        .setTextureState(new TextureStateShard(texture, true, false))
                        .setCullState(NO_CULL).setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setTransparencyState(blend ? TRANSLUCENT_TRANSPARENCY : NO_TRANSPARENCY)
                        .setWriteMaskState(depth ? COLOR_DEPTH_WRITE : COLOR_WRITE).createCompositeState(false));
    }
}
