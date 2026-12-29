package dev.eotp.edition.integration.excavator.client;

import dev.eotp.core.EOTPCore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/** A position-specific skin. No IE block, item model, atlas sprite or collision shape is replaced. */
@EventBusSubscriber(modid = "mmcr_extra", value = Dist.CLIENT)
public final class ExcavatorSkin extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Boolean> MEMBER = new ModelProperty<>();
    private static final Map<String, Character> BLOCKS = Map.of(
            "heavy_engineering", 'H', "light_engineering", 'L', "radiator", 'R',
            "generator", 'V', "sheetmetal_electrum", 'G', "steel_scaffolding_grate_top", 'T',
            "storage_steel", 'X', "steel_scaffolding_standard", 'F');
    private static final String[] FACES = {"heavy_engineering", "light_engineering", "radiator", "generator",
            "sheetmetal_electrum", "steel_scaffolding", "steel_scaffolding_top_grate_top"};
    private final char glyph;
    private final Map<ResourceLocation, TextureAtlasSprite> replacement;
    private final Map<BakedQuad, BakedQuad> cache = new ConcurrentHashMap<>();

    private ExcavatorSkin(BakedModel model, char glyph, Map<ResourceLocation, TextureAtlasSprite> replacement) {
        super(model);
        this.glyph = glyph;
        this.replacement = replacement;
    }

    @SubscribeEvent public static void bake(ModelEvent.ModifyBakingResult event) {
        Map<ResourceLocation, TextureAtlasSprite> sprites = new HashMap<>();
        for (var name : FACES) {
            var id = EOTPCore.id("block/vein_excavator/formed/" + name);
            var sprite = event.getTextureGetter().apply(new Material(InventoryMenu.BLOCK_ATLAS, id));
            if (sprite.contents().name().equals(id)) {
                String folder = name.equals("sheetmetal_electrum") ? "metal" : "metal_decoration";
                sprites.put(ie("block/" + folder + "/" + name), sprite);
            }
        }
        var changes = Map.copyOf(sprites);
        BLOCKS.forEach((name, code) -> BuiltInRegistries.BLOCK.getOptional(ie(name)).ifPresent(block -> {
            for (var state : block.getStateDefinition().getPossibleStates()) {
                event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                        (key, original) -> original instanceof ExcavatorSkin ? original : new ExcavatorSkin(original, code, changes));
            }
        }));
    }

    private static ResourceLocation ie(String path) {
        return ResourceLocation.fromNamespaceAndPath("immersiveengineering", path);
    }

    @Override public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        var original = super.getModelData(level, pos, state, data);
        return WheelScene.matches(level, pos, glyph) ? original.derive().with(MEMBER, true).build() : original;
    }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType layer) {
        if (!data.has(MEMBER)) return super.getQuads(state, side, random, data, layer);
        if (glyph == 'X' || glyph == 'F') return List.of(); // IE's animated OBJ replaces all 29 construction blocks.
        var original = super.getQuads(state, side, random, data, layer);
        if (original.isEmpty()) return original;
        var result = new ArrayList<BakedQuad>(original.size());
        for (var quad : original) {
            var target = replacement.get(quad.getSprite().contents().name());
            if (target == null) result.add(quad);
            else if (cache.size() < 128) result.add(cache.computeIfAbsent(quad, q -> reskin(q, target)));
            else result.add(reskin(quad, target));
        }
        return result;
    }

    static BakedQuad reskin(BakedQuad q, TextureAtlasSprite target) {
        var old = q.getSprite();
        int[] v = q.getVertices().clone();
        for (int uv = IQuadTransformer.UV0; uv < v.length; uv += IQuadTransformer.STRIDE) {
            v[uv] = Float.floatToRawIntBits(target.getU(old.getUOffset(Float.intBitsToFloat(v[uv]))));
            v[uv + 1] = Float.floatToRawIntBits(target.getV(old.getVOffset(Float.intBitsToFloat(v[uv + 1]))));
        }
        return new BakedQuad(v, q.getTintIndex(), q.getDirection(), target, q.isShade(), q.hasAmbientOcclusion());
    }
}
