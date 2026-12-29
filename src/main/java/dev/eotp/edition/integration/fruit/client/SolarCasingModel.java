package dev.eotp.edition.integration.fruit.client;

import cn.howxu.mmcr.client.model.MachineModelDataKeys;
import cn.howxu.mmcr.internal.block.MachineControllerBlock;
import dev.eotp.core.EOTPCore;
import dev.eotp.core.confluence.ConfluenceMaterials;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/** A cube with 16 reviewed border masks per face. MMCR invokes the very same source model
 * for its formed casing layer. Markings, indicator lights and item transforms stay native. */
final class SolarCasingModel extends BakedModelWrapper<BakedModel> {
    private static final ResourceLocation SOLAR = EOTPCore.id("solarnium_casing");
    static final Map<ResourceLocation,String> MODELS = models();
    private static final ModelProperty<Integer> NEIGHBOURS = new ModelProperty<>();
    private static final Direction[] DIRS = Direction.values();
    private final ResourceLocation shell;
    private final BakedModel[] bank;

    private static Map<ResourceLocation,String> models() {
        var paths = new HashMap<ResourceLocation,String>();
        paths.put(SOLAR,"block/citrus/solarnium_casing_");
        for (var name : ConfluenceMaterials.CASING_NAMES)
            paths.put(EOTPCore.id(name),"block/celestial/"+name+"_");
        return Map.copyOf(paths);
    }
    private SolarCasingModel(BakedModel original, ResourceLocation shell, BakedModel[] bank) {
        super(original);
        this.shell = shell;
        this.bank = bank;
    }
    private static ModelResourceLocation key(String prefix,int n) {
        return ModelResourceLocation.standalone(EOTPCore.id(prefix+n));
    }
    static void add(ModelEvent.RegisterAdditional event) {
        for (var prefix : MODELS.values())
            for (int i=1; i<16; i++) event.register(key(prefix,i));
    }
    static void bake(ModelEvent.ModifyBakingResult event) {
        // A fresh bank per casing and per resource reload. Mask 0 always uses the
        // baked blockstate model, which is also the preview in the inventory.
        var banks = new HashMap<ResourceLocation,BakedModel[]>();
        MODELS.forEach((id,prefix) -> {
            var tiles = new BakedModel[16];
            for (int i=1;i<16;i++) tiles[i]=event.getModels().get(key(prefix,i));
            banks.put(id,tiles);
        });
        event.getModels().replaceAll((id,model)->{
            if(id.variant().equals("inventory"))return model;
            var tiles = banks.get(id.id());
            if(tiles!=null)return new SolarCasingModel(model,id.id(),tiles);
            if(ConfluenceRenderer.isPendant(id.id()))return new Hanging(model);
            return model;
        });
    }
    static boolean linkedPort(ResourceLocation shell,ModelData data) {
        if(data==null || !Boolean.TRUE.equals(data.get(MachineModelDataKeys.PORT_LINKED)))return false;
        var skin=data.get(MachineModelDataKeys.PORT_TEXTURE_SOURCE);
        return skin!=null && shell.equals(skin.blockId());
    }
    private boolean joined(BlockAndTintGetter view, BlockPos pos, BlockState source, Direction side) {
        var other=pos.relative(side);
        var state=view.getBlockState(other);
        if(shell.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock())))return true;
        if(state.getBlock() instanceof MachineControllerBlock c) {
            if(!state.getValue(MachineControllerBlock.FORMED))return false;
            // Keep the confluence tree's original controller exception scoped to solar.
            if(shell.equals(SOLAR))return ConfluenceRenderer.ID.equals(c.machineId());
            var appearance=c.getAppearance(state,view,other,side.getOpposite(),source,pos);
            return shell.equals(BuiltInRegistries.BLOCK.getKey(appearance.getBlock()));
        }
        return state.hasBlockEntity() && linkedPort(shell,view.getModelData(other));
    }
    @Override public ModelData getModelData(BlockAndTintGetter view,BlockPos pos,BlockState state,ModelData in) {
        int bits=0;
        for(var side:DIRS) if(joined(view,pos,state,side))bits|=1<<side.ordinal();
        return in.derive().with(NEIGHBOURS,bits).build();
    }
    static int mask(Direction face,int bits) {
        var up=face==Direction.UP?Direction.NORTH:face==Direction.DOWN?Direction.SOUTH:Direction.UP;
        var right=face.getAxis().isVertical()?Direction.EAST:face.getCounterClockWise();
        return ((bits>>up.ordinal())&1) | (((bits>>right.ordinal())&1)<<1)
                | (((bits>>up.getOpposite().ordinal())&1)<<2) | (((bits>>right.getOpposite().ordinal())&1)<<3);
    }
    @Override public List<BakedQuad> getQuads(BlockState state,Direction side,RandomSource random,ModelData data,RenderType pass) {
        var adjacent=data.get(NEIGHBOURS);
        var model=side==null||adjacent==null ? null : bank[mask(side,adjacent)];
        return (model==null ? originalModel : model).getQuads(state,side,random,data,pass);
    }

    /** The controller hands just its own hanging cubes to the shrinking animation.
     * No world block, item model, light level or harvest data changes. */
    private static final class Hanging extends BakedModelWrapper<BakedModel> {
        private static final ModelProperty<Boolean> DYNAMIC = new ModelProperty<>();
        Hanging(BakedModel model) {super(model);}
        @Override public ModelData getModelData(BlockAndTintGetter view,BlockPos pos,BlockState state,ModelData in) {
            var data=originalModel.getModelData(view,pos,state,in);
            return ConfluenceRenderer.animated(pos,state) ? data.derive().with(DYNAMIC,true).build() : data;
        }
        @Override public List<BakedQuad> getQuads(BlockState state,Direction side,RandomSource random,ModelData data,RenderType layer) {
            return Boolean.TRUE.equals(data.get(DYNAMIC)) ? List.of() : originalModel.getQuads(state,side,random,data,layer);
        }
    }
}
