package dev.eotp.edition.integration.crystals.client;

import com.simibubi.create.AllDataComponents;
import dev.eotp.core.EOTPCore;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/** Keep normal Ars builds on their original model. Only the fabricator's stone shell uses Athena. */
@EventBusSubscriber(modid="mmcr_extra", value=Dist.CLIENT, bus=EventBusSubscriber.Bus.MOD)
public final class GemCasingModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Boolean> PLAIN = new ModelProperty<>();
    private static final ResourceLocation STONE = ResourceLocation.parse("ars_nouveau:smooth_sourcestone");
    private static final ResourceLocation GEM = ResourceLocation.parse("ars_nouveau:source_gem_block");
    private static final ResourceLocation CONTROLLER = ResourceLocation.parse("mmcr:gem_fabricator_controller");
    private static final ModelResourceLocation ORIGINAL = ModelResourceLocation.standalone(
            ResourceLocation.parse("ars_nouveau:block/smooth_sourcestone"));
    private static final Direction[] SIDES = {Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.NORTH};
    private final BakedModel plain;
    private GemCasingModel(BakedModel connected, BakedModel plain) { super(connected); this.plain=plain; }
    @SubscribeEvent public static void additional(ModelEvent.RegisterAdditional event) {
        if (ModList.get().isLoaded("ars_nouveau")) event.register(ORIGINAL);
    }
    @SubscribeEvent public static void bake(ModelEvent.ModifyBakingResult event) {
        var base=event.getModels().get(ORIGINAL);
        if (base!=null) event.getModels().replaceAll((id,model) ->
                STONE.equals(id.id()) && !id.variant().equals("inventory") ? new GemCasingModel(model,base) : model);
    }
    static boolean isCore(BlockState state) { return GEM.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock())); }
    private static boolean belongs(BlockAndTintGetter world, BlockPos pos) {
        // Bounded reads in the meshing region. Never access mutable block entities or load chunks.
        var q = new BlockPos.MutableBlockPos();
        for (Direction side : SIDES) {
            int x=pos.getX()+side.getStepX()*2, z=pos.getZ()+side.getStepZ()*2;
            for (int offset=-1;offset<=1;offset++) {
                int bx=x+side.getStepZ()*offset, bz=z-side.getStepX()*offset;
                if (!isCore(world.getBlockState(q.set(bx,pos.getY(),bz)))) {
                    if (offset!=0 || (!isCore(world.getBlockState(q.set(bx,pos.getY()+1,bz)))
                            && !isCore(world.getBlockState(q.set(bx,pos.getY()-1,bz))))) continue;
                }
                for (int rise=0;rise<=4;rise++) {
                    int bottom=pos.getY()-rise;
                    if (!isCore(world.getBlockState(q.set(bx,bottom+2,bz)))) continue;
                    if (!isCore(world.getBlockState(q.set(bx,bottom,bz))) ||
                            !isCore(world.getBlockState(q.set(bx,bottom+4,bz)))) continue;
                    for (Direction front : SIDES) {
                        q.set(bx+2*front.getStepX(),bottom,bz+2*front.getStepZ());
                        if (CONTROLLER.equals(BuiltInRegistries.BLOCK.getKey(world.getBlockState(q).getBlock()))) return true;
                    }
                }
            }
        }
        return false;
    }
    @Override public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        if (STONE.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock())) && !belongs(level,pos))
            return plain.getModelData(level,pos,state,data).derive().with(PLAIN,true).build();
        return super.getModelData(level,pos,state,data);
    }
    @Override public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random, ModelData data, RenderType type) {
        return data.has(PLAIN) ? plain.getQuads(state,face,random,data,type) : super.getQuads(state,face,random,data,type);
    }
    @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
        if (!ModList.get().isLoaded("create")) return;
        event.enqueueWork(() -> BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("kubejs:incomplete_prismatic_matrix"))
                .ifPresent(item -> ItemProperties.register(item,EOTPCore.id("assembly_step"),(stack,level,entity,seed)->{
                    var step=stack.get(AllDataComponents.SEQUENCED_ASSEMBLY);
                    return step==null?0:step.step()/8.0f;
                })));
    }
}
