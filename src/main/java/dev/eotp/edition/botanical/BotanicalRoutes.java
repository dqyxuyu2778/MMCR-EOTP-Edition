package dev.eotp.edition.botanical;

import dev.eotp.core.botanical.AlfheimFrame;
import dev.eotp.core.botanical.AlfheimTrade;
import dev.eotp.core.botanical.GatewayStyle;
import dev.eotp.core.botanical.PlatformRecipe;
import cn.howxu.mmcr.api.machine.MachineAppearanceSpec;
import cn.howxu.mmcr.internal.block.MachineControllerBlock;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import velrondevs.botania.api.state.BotaniaStateProperties;
import velrondevs.botania.api.state.enums.AlfheimPortalState;
import velrondevs.botania.common.block.block_entity.AlfheimPortalBlockEntity;

/** A physical recipe selector. The same keys classify live recipe objects and scanned cells. */
public final class BotanicalRoutes {
    public static final ResourceLocation PLATE = id("mechanical_terra_plate");
    public static final ResourceLocation GATE = id("mechanical_elven_gateway");
    public static final ResourceLocation WOOD = id("elven_gateway_livingwood");
    public static final ResourceLocation HAW = id("elven_gateway_crataegium");
    public static final ResourceLocation SUN = id("elven_gateway_blazing_starcore");
    private static final java.util.Map<ResourceLocation,MachineAppearanceSpec.TextureSource> SKINS =
            GatewayStyle.STYLES.stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                    GatewayStyle::pool, style -> new MachineAppearanceSpec.TextureSource(style.plain(), null)));
    private static final MachineAppearanceSpec.TextureSource WOOD_PORT =
            new MachineAppearanceSpec.TextureSource(ResourceLocation.parse("botania:livingwood_log"), null);
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("kubejs",path); }
    private BotanicalRoutes() {}

    record Bed(ResourceLocation pool, String center, String edge, String corner) {
        Bed(String name, String center, String edge, String corner) {
            this(id("terra_plate_" + name), center, edge, corner);
        }
        String at(int x, int z) { return x == 0 && z == 0 ? center : x == 0 || z == 0 ? edge : corner; }
        boolean accepts(PlatformRecipe.Platform rule) {
            return center.equals(key(rule.center())) && edge.equals(key(rule.edge())) && corner.equals(key(rule.corner()));
        }
    }

    static final List<Bed> BEDS = List.of(
            new Bed("livingrock","#botania:terra_plate_base","#c:storage_blocks/lapis","#botania:terra_plate_base"),
            new Bed("vinium","kubejs:vinium_block","ae2:fluix_block","kubejs:vinium_block"),
            new Bed("tri_realm","eotp_core:taiga_jauxum_block","eotp_core:taiga_ovium_block","eotp_core:taiga_karmesine_block"),
            new Bed("gravitite","aether:enchanted_gravitite","kubejs:aurorian_livingrock","aether:enchanted_gravitite"));

    private static String key(PlatformRecipe.Support support) {
        if (support.tag() != null) return "#" + support.tag().location();
        // Exact state and state-changing recipes must never be silently flattened into reusable beds.
        return support.block() == null ? "" : BuiltInRegistries.BLOCK.getKey(support.block()).toString();
    }
    static ResourceLocation forPlate(PlatformRecipe.Platform rule) {
        for (var bed : BEDS) if (bed.accepts(rule)) return bed.pool();
        return null;
    }
    static ResourceLocation customPool(AlfheimTrade.Frame rule) {
        if (rule.plain().block() == null || rule.glimmering().block() == null) return null;
        var style = GatewayStyle.find(BuiltInRegistries.BLOCK.getKey(rule.plain().block()),
                BuiltInRegistries.BLOCK.getKey(rule.glimmering().block()));
        return style == null ? null : style.pool();
    }

    public static boolean owns(ResourceLocation id) { return GATE.equals(id) || PLATE.equals(id); }

    static BlockPos center(BlockPos controller, Direction front, boolean gate) {
        return controller.relative(front.getOpposite(), gate ? 1 : 2).above(gate ? 1 : 0);
    }
    static AlfheimPortalState axis(Direction front) {
        if (!front.getAxis().isHorizontal()) return AlfheimPortalState.OFF;
        return front.getAxis() == Direction.Axis.X ? AlfheimPortalState.ON_X : AlfheimPortalState.ON_Z;
    }
    public static boolean open(AlfheimPortalState state, int ticks) {
        return state != AlfheimPortalState.OFF && ticks > 60;
    }

    // Null is an unloaded or unsupported cell. No implicit "closest" bed.
    static ResourceLocation bedAt(Function<BlockPos,String> sample, BlockPos center) {
        String material = sample.apply(center);
        next: for (Bed bed : BEDS) {
            if (!bed.center.equals(material)) continue;
            for (int x=-1;x<=1;x++) for (int z=-1;z<=1;z++) {
                if (!bed.at(x,z).equals(sample.apply(center.offset(x,0,z)))) continue next;
            }
            return bed.pool();
        }
        return null;
    }

    static ResourceLocation gateAt(Function<BlockPos,String> sample, BlockPos core, Direction front,
                                   AlfheimPortalState state, int ticks, boolean custom) {
        if (!open(state,ticks) || axis(front) != state) return null;
        String plain = null, lit = null;
        for (var slot : AlfheimFrame.PARTS) {
            String cell = sample.apply(AlfheimFrame.offset(core,state,slot.x(),slot.y(),0));
            if (custom) {
                if (cell == null) return null;
                if (slot.lit()) {
                    if (lit != null && !lit.equals(cell)) return null;
                    lit = cell;
                } else {
                    if (plain != null && !plain.equals(cell)) return null;
                    plain = cell;
                }
            } else if (!"#botania:glimmering_livingwood_logs".equals(cell)
                    && (slot.lit() || !"#botania:livingwood_logs".equals(cell))) return null;
        }
        if (!custom) return WOOD;
        var style = GatewayStyle.find(ResourceLocation.tryParse(plain), ResourceLocation.tryParse(lit));
        return style == null ? null : style.pool();
    }

    private static String sampleWood(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        BlockState state = level.getBlockState(pos);
        if (state.is(Wood.GLOW)) return "#botania:glimmering_livingwood_logs";
        if (state.is(Wood.PLAIN)) return "#botania:livingwood_logs";
        return null;
    }

    private static final class Wood {
        static final TagKey<Block> PLAIN =
                TagKey.create(Registries.BLOCK, ResourceLocation.parse("botania:livingwood_logs"));
        static final TagKey<Block> GLOW =
                TagKey.create(Registries.BLOCK, ResourceLocation.parse("botania:glimmering_livingwood_logs"));
    }

    public static ResourceLocation resolve(ResourceLocation machine, Level level, BlockPos controller, Direction front) {
        if (level == null || !front.getAxis().isHorizontal()) return null;
        var layouts = BotanicalLayouts.current();
        if (PLATE.equals(machine)) {
            var origin = center(controller,front,false);
            return layouts.matchBed(p -> level.hasChunkAt(p) ? level.getBlockState(p) : null,origin);
        }
        if (!GATE.equals(machine)) return null;
        var core = center(controller,front,true);
        if (!level.hasChunkAt(core) || !(level.getBlockEntity(core) instanceof AlfheimPortalBlockEntity tile)) return null;
        var state = tile.getBlockState().getValue(BotaniaStateProperties.ALFPORTAL_STATE);
        var frame = ((AlfheimFrame.Access)(Object)tile).eotp$currentFrame();
        if (frame == null) return gateAt(p -> sampleWood(level,p),core,front,state,tile.ticksOpen,false);
        // Trust only the actual ready Botania core and its still-valid, complete frame.
        if (!open(state,tile.ticksOpen) || axis(front) != state || frame.axis() != state || !frame.valid(level)) return null;
        return layouts.pool(frame.gate());
    }

    // The two item buses are the only linked ports above the base row. Keep the pool models intact.
    public static MachineAppearanceSpec.TextureSource port(ResourceLocation pool, BlockPos controller, BlockPos part,
                                                           MachineAppearanceSpec.TextureSource fallback) {
        if (part.getY() != controller.getY()+1 || part.distManhattan(controller) != 3) return fallback;
        if (WOOD.equals(pool)) return WOOD_PORT;
        if (pool == null) return fallback;
        var skin = SKINS.get(pool);
        if (skin != null) return skin;
        var block = BotanicalLayouts.primary(pool, false);
        return block == null ? fallback : new MachineAppearanceSpec.TextureSource(block, null);
    }

    // The controller has no linked-port field. Read only the two frame feet directly behind it
    // from the render region. They both lie within the one-block chunk render border.
    public static MachineAppearanceSpec.TextureSource controller(BlockState state, net.minecraft.world.level.BlockGetter region,
                                                                 BlockPos pos, MachineAppearanceSpec.TextureSource fallback) {
        if (!(state.getBlock() instanceof MachineControllerBlock block) || !GATE.equals(block.machineId())) return fallback;
        return controllerSkin(state.getValue(MachineControllerBlock.FORMED),pos,state.getValue(MachineControllerBlock.FACING),
                p -> BuiltInRegistries.BLOCK.getKey(region.getBlockState(p).getBlock()));
    }

    static MachineAppearanceSpec.TextureSource controllerSkin(boolean formed, BlockPos pos, Direction front,
                                                              Function<BlockPos, ResourceLocation> sample) {
        if (!formed || !front.getAxis().isHorizontal()) return WOOD_PORT;
        BlockPos feet = center(pos,front,true);
        var left = sample.apply(feet.relative(front.getClockWise()));
        if (left != null && left.equals(sample.apply(feet.relative(front.getCounterClockWise())))) {
            for (var skin : SKINS.values()) if (left.equals(skin.blockId())) return skin;
            if (BotanicalLayouts.isFrameMaterial(left)) return new MachineAppearanceSpec.TextureSource(left, null);
        }
        return WOOD_PORT;
    }

    // The block state turns on before Botania permits trading. Notify just the facing machine on the 60 -> 61 edge.
    public static void portalChanged(Level level, BlockPos core, boolean ready) {
        for (var front : Direction.Plane.HORIZONTAL) {
            var pos = core.below().relative(front);
            if (!level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof MachineControllerBlock block) || !GATE.equals(block.machineId())
                    || state.getValue(MachineControllerBlock.FACING) != front) continue;
            if (level.getBlockEntity(pos) instanceof MachineControllerBlockEntity controller) {
                if (!ready && controller.currentStructureSnapshot().formed()) controller.invalidateFormedStructure();
                controller.requestImmediateStructureCheck();
            }
        }
    }
}
