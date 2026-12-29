package cn.howxu.mmcr.client.model;

import cn.howxu.mmcr.api.machine.MachineAppearanceSpec;
import cn.howxu.mmcr.test.TestBootstrap;
import com.google.common.collect.ImmutableList;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EditionPortOverlayTest {
    @BeforeAll static void bootstrap() throws Exception {
        TestBootstrap.bootstrap();
    }

    private static MachineAppearanceSpec.TextureSource source(String name) {
        var block = ResourceLocation.parse(name);
        return new MachineAppearanceSpec.TextureSource(block, block.withPrefix("block/"));
    }

    @Test void onlyApprovedPortLayersUseComposedFaces() {
        var freezer = source("kubejs:frostproof_machine_casing");
        var knight = source("kubejs:knightmetal_machine_casing");
        var other = source("other:frostproof_machine_casing");
        var item = ResourceLocation.parse("mmcr:block/overlay/type/item");
        var fluid = ResourceLocation.parse("mmcr:block/overlay/type/fluid");
        var power = ResourceLocation.parse("mmcr:block/overlay/type/energy");
        var output = ResourceLocation.parse("mmcr:block/overlay/direction/output");
        assertEquals(ImmutableList.of(ResourceLocation.parse("kubejs:block/flash_freezer/hatch_output")),
                DynamicOverlayBakedModel.portTextures(null, freezer, ImmutableList.of(item, output)).overlays());
        assertEquals(ImmutableList.of(ResourceLocation.parse("kubejs:block/flash_freezer/hatch_fluid")),
                DynamicOverlayBakedModel.portTextures(null, freezer, ImmutableList.of(fluid)).overlays());
        assertEquals(ImmutableList.of(ResourceLocation.parse("kubejs:block/knightmetal_assembly_line/hatch_power")),
                DynamicOverlayBakedModel.portTextures(null, knight, ImmutableList.of(power)).overlays());
        assertEquals(ImmutableList.of(power),
                DynamicOverlayBakedModel.portTextures(null, freezer, ImmutableList.of(power)).overlays());
        assertEquals(ImmutableList.of(fluid, output),
                DynamicOverlayBakedModel.portTextures(null, knight, ImmutableList.of(fluid, output)).overlays());
        assertEquals(ImmutableList.of(item),
                DynamicOverlayBakedModel.portTextures(null, other, ImmutableList.of(item)).overlays());
    }
}
