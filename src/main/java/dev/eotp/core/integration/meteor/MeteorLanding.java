package dev.eotp.core.integration.meteor;

import cn.howxu.mmcr.api.machine.definition.RecipeFinishContext;
import cn.howxu.mmcr.api.machine.definition.RecipeStartContext;
import cn.howxu.mmcr.api.recipe.ActiveMachineRecipe;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import cn.howxu.mmcr.internal.block.MachineControllerBlock;
import cn.howxu.mmcr.internal.tile.ItemInputBusBlockEntity;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import com.mojang.logging.LogUtils;
import dev.eotp.core.integration.meteor.MeteorPlan.Pos;
import dev.eotp.core.integration.meteor.MeteorPlan.Site;
import dev.eotp.core.integration.meteor.MeteorPlan.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;
import org.slf4j.Logger;

/** Server-only implementation. No world mutation from a KubeJS preview or client render. */
public final class MeteorLanding {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation MACHINE = ResourceLocation.parse(MeteorPlan.MACHINE);
    private static final ResourceLocation INPUT = ResourceLocation.parse("mmcr:item_input_bus");
    private static final Map<ResourceLocation, Type> RECIPES = java.util.Arrays.stream(Type.values())
            .collect(Collectors.toUnmodifiableMap(type -> ResourceLocation.parse(type.recipe), type -> type));
    private static final String KEY = "eotpMeteorBatch";
    private static final String RETRY = "eotpMeteorRetry";
    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final ThreadLocal<Boolean> BUSY = ThreadLocal.withInitial(() -> false);

    private MeteorLanding() {}

    static Type type(ResourceLocation id) {
        return id == null ? null : RECIPES.get(id);
    }

    public static boolean owns(MachineControllerBlockEntity controller, ActiveMachineRecipe order) {
        return order != null && order.getRecipe() != null && MACHINE.equals(order.getRecipe().recipePoolId())
                && controller != null && MACHINE.equals(controller.machineId())
                && type(order.getRecipe().id()) != null;
    }

    public static boolean admit(RecipeStartContext ctx) {
        Type type = type(ctx.recipeId());
        if (type == null || ctx.effectiveParallelism() != 1 || !ctx.outputs().isEmpty()) return false;
        // RecipeStartContext.requirements() returns a defensive copy of every requirement.
        var requirements = ctx.requirements();
        if (requirements.size() != 1 || !(requirements.getFirst() instanceof ItemRequirement req)
                || req.count() != 1 || req.consumeChance() != 0 || req.item() == null) return false;
        Work work = open(ctx.machineContext().controller(), type, () -> true);
        return work != null && req.item().test(new ItemStack(work.core)) && MeteorPlan.vacant(work);
    }

    public static boolean ready(RecipeFinishContext ctx) {
        if (ctx.effectiveParallelism() != 1 || !ctx.outputs().isEmpty()) return false;
        Work work = open(ctx.machineContext().controller(), type(ctx.recipeId()), () -> true);
        return work != null && MeteorPlan.vacant(work);
    }

    public static void freeze(MachineControllerBlockEntity controller, ActiveMachineRecipe order) {
        if (!owns(controller, order) || order.getParallelism() != 1 || order.getDataCompound().contains(KEY)) return;
        if (!(controller.getLevel() instanceof ServerLevel world) || !world.getServer().isSameThread()) return;
        Site site = site(controller, world, type(order.getRecipe().id()));
        if (site == null) return;
        var plan = MeteorPlan.draw(site, world.getRandom()::nextInt);
        order.getDataCompound().putByteArray(KEY, plan.encode(false));
        controller.setChanged();
    }

    public static boolean settle(MachineControllerBlockEntity controller, ActiveMachineRecipe order, BooleanSupplier current) {
        if (!owns(controller, order) || order.getParallelism() != 1 || BUSY.get()
                || !(controller.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) return false;
        CompoundTag data = order.getDataCompound();
        long now = level.getGameTime();
        long next = data.getLong(RETRY);
        if (next > now && next - now <= 20) return false;
        BUSY.set(true);
        try {
            Work work = open(controller, type(order.getRecipe().id()), current);
            if (work == null) return false;
            var saved = MeteorPlan.restore(work.site, data.getByteArray(KEY));
            if (saved == null) return false; // Invalid or missing state never grants a new roll on finish.
            work.plan = saved.plan();
            work.data = data;
            if (MeteorPlan.commit(saved, work)) {
                data.remove(RETRY);
                return true;
            }
            data.putLong(RETRY, now + 20);
            return false;
        } catch (RuntimeException e) {
            data.putLong(RETRY, now + 20);
            LOG.error("Meteor batch at {} could not finish", controller.getBlockPos(), e);
            return false;
        } finally {
            BUSY.remove();
        }
    }

    private static Site site(MachineControllerBlockEntity c, ServerLevel level, Type type) {
        if (type == null || c.isRemoved() || !MACHINE.equals(c.machineId())) return null;
        var state = c.getBlockState();
        if (!state.hasProperty(MachineControllerBlock.FACING) || !state.hasProperty(MachineControllerBlock.FORMED)
                || !state.getValue(MachineControllerBlock.FORMED)) return null;
        Direction d = state.getValue(MachineControllerBlock.FACING);
        if (!d.getAxis().isHorizontal()) return null;
        BlockPos p = c.getBlockPos();
        return new Site(level.dimension().location().toString(), new Pos(p.getX(), p.getY(), p.getZ()),
                d.getStepX(), d.getStepZ(), type);
    }

    private static Work open(MachineControllerBlockEntity c, Type type, BooleanSupplier current) {
        if (c == null || !(c.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) return null;
        Site site = site(c, level, type);
        if (site == null) return null;
        Item core = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(type.core)).orElse(null);
        if (core == null) return null;
        List<BlockState> palette = new ArrayList<>(type.blocks.size());
        for (String name : type.blocks) {
            Block block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(name)).orElse(null);
            if (block == null) return null;
            var state = block.defaultBlockState();
            if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) return null;
            palette.add(state);
        }
        return new Work(c, level, site, current, core, palette);
    }

    private static BlockPos pos(Pos v) {
        return new BlockPos(v.x(), v.y(), v.z());
    }

    private static final class Work implements MeteorPlan.Landing {
        final MachineControllerBlockEntity controller;
        final ServerLevel level;
        final Site site;
        final BooleanSupplier current;
        final Item core;
        final List<BlockState> palette;
        final FakePlayer placer;
        final BlockPos base;
        final BlockPos port;
        final AABB shaft;
        final List<BlockSnapshot> snapshots = new ArrayList<>();
        MeteorPlan plan;
        CompoundTag data;
        ItemInputBusBlockEntity bus;
        int slot;
        long count;
        ItemStack item;
        boolean attempted;
        byte[] pending;

        Work(MachineControllerBlockEntity c, ServerLevel world, Site site,
             BooleanSupplier current, Item core, List<BlockState> palette) {
            this.controller = c;
            this.level = world;
            this.site = site;
            this.current = current;
            this.core = core;
            this.palette = palette;
            this.placer = FakePlayerFactory.getMinecraft(world);
            this.base = pos(site.world(new Pos(0, 0, 0)));
            this.port = pos(site.bus());
            this.shaft = new AABB(base.getX() - 6, base.getY(), base.getZ() - 6,
                    base.getX() + 7, base.getY() + 11, base.getZ() + 7);
        }

        private boolean loaded(BlockPos p) {
            return level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) != null;
        }

        // Validate the current MMCR formation, orientation, controller and physical bus.
        private boolean valid() {
            if (!current.getAsBoolean() || !site.equals(site(controller, level, site.type()))
                    || !loaded(controller.getBlockPos()) || level.getBlockEntity(controller.getBlockPos()) != controller
                    || !loaded(port) || !INPUT.equals(BuiltInRegistries.BLOCK.getKey(level.getBlockState(port).getBlock()))
                    || !(level.getBlockEntity(port) instanceof ItemInputBusBlockEntity input) || input.isRemoved()) return false;
            var runtime = controller.currentRuntimeSnapshot();
            var structure = runtime.structure();
            if (!structure.formed() || !structure.structureAreaLoaded() || structure.dirty()
                    || structure.facing() != controller.getBlockState().getValue(MachineControllerBlock.FACING)
                    || !runtime.linkedPortPositions().contains(port)) return false;
            if (bus != null && bus != input) return false;
            bus = input;
            return true;
        }

        private boolean stock() {
            var store = bus.itemHandler();
            for (int s = 0; s < store.size(); s++) {
                if (store.amount(s) > 0 && store.resource(s).is(core) && store.forceExtract(s, 1L, true) == 1L) {
                    slot = s;
                    count = store.amount(s);
                    item = store.resource(s).copyWithCount(1);
                    return true;
                }
            }
            return false;
        }

        private boolean freeOfEntities() {
            return level.getEntities((Entity) null, shaft, entity -> !entity.isRemoved()).isEmpty();
        }

        @Override public boolean ready() {
            if (level.captureBlockSnapshots || level.restoringBlockSnapshots || !level.capturedBlockSnapshots.isEmpty()
                    || !valid() || !stock()) return false;
            if (!level.isInWorldBounds(base.offset(-6, 0, -6)) || !level.isInWorldBounds(base.offset(6, 10, 6))) return false;
            for (int x = (base.getX() - 6) >> 4; x <= (base.getX() + 6) >> 4; ++x) {
                for (int z = (base.getZ() - 6) >> 4; z <= (base.getZ() + 6) >> 4; ++z) {
                    if (level.getChunkSource().getChunkNow(x, z) == null || !level.areEntitiesLoaded(ChunkPos.asLong(x, z))) return false;
                }
            }
            return freeOfEntities() && !level.getBlockCollisions(null, shaft).iterator().hasNext();
        }

        private boolean writable(BlockPos p) {
            return level.isInWorldBounds(p) && loaded(p) && level.getWorldBorder().isWithinBounds(p)
                    && level.mayInteract(placer, p);
        }

        private boolean air(BlockPos p) {
            if (!writable(p)) return false;
            var state = level.getBlockState(p);
            return (state.is(Blocks.AIR) || state.is(Blocks.CAVE_AIR) || state.is(Blocks.VOID_AIR))
                    && state.getFluidState().isEmpty() && !state.hasBlockEntity() && level.getBlockEntity(p) == null;
        }

        @Override public boolean clear(Pos local) {
            return air(pos(site.world(local)));
        }

        @Override public boolean stage(int index) {
            var p = pos(plan.target(index));
            if (!air(p) || level.captureBlockSnapshots || !level.capturedBlockSnapshots.isEmpty()) return false;
            var block = palette.get(plan.kind(index));
            // Capture only our own write. Never append to or clear another mod's transaction.
            level.captureBlockSnapshots = true;
            boolean ok;
            try {
                ok = level.setBlock(p, block, FLAGS);
            } finally {
                level.captureBlockSnapshots = false;
                if (!level.capturedBlockSnapshots.isEmpty() && level.capturedBlockSnapshots.getFirst().getPos().equals(p)) {
                    snapshots.add(level.capturedBlockSnapshots.removeFirst());
                }
            }
            return ok && snapshots.size() == index + 1 && level.capturedBlockSnapshots.isEmpty()
                    && level.getBlockState(p) == block;
        }

        @Override public boolean approve() {
            if (snapshots.size() != MeteorPlan.SIZE || !valid()) return false;
            // Per-position permission listeners often inspect only the first block of a multi-place event.
            for (BlockSnapshot snap : snapshots) {
                if (!writable(snap.getPos()) || EventHooks.onBlockPlace(placer, snap, Direction.UP)) return false;
            }
            if (EventHooks.onMultiBlockPlace(placer, List.copyOf(snapshots), Direction.UP)
                    || !valid() || !freeOfEntities()) return false;
            int i = 0;
            for (Pos local : MeteorPlan.CLEARANCE) {
                if (i < MeteorPlan.SIZE && local.equals(MeteorPlan.BALL.get(i))) {
                    BlockPos p = snapshots.get(i).getPos();
                    if (!writable(p) || level.getBlockState(p) != palette.get(plan.kind(i))) return false;
                    ++i;
                } else if (!clear(local)) return false;
            }
            return i == MeteorPlan.SIZE && stock();
        }

        @Override public boolean pay() {
            if (!valid() || !stock()) return false;
            pending = data.getByteArray(KEY).clone();
            if (!java.util.Arrays.equals(pending, plan.encode(false))) return false;
            attempted = true;
            var store = bus.itemHandler();
            return store.forceExtract(slot, 1L, false) == 1L && store.amount(slot) == count - 1
                    && current.getAsBoolean() && !bus.isRemoved();
        }

        @Override public void receipt(byte[] completed) {
            data.putByteArray(KEY, completed);
            bus.setChanged();
            controller.setChanged();
        }

        @Override public void rollback() {
            boolean prior = level.restoringBlockSnapshots;
            try {
                level.restoringBlockSnapshots = true;
                for (int i = snapshots.size() - 1; i >= 0; --i) {
                    BlockSnapshot snap = snapshots.get(i);
                    BlockPos p = snap.getPos();
                    try {
                        if (!loaded(p)) {
                            LOG.error("Meteor rollback cannot touch unloaded position {}", p);
                        } else if (level.getBlockState(p) == palette.get(plan.kind(i))) {
                            if (!snap.restore(FLAGS)) LOG.error("Failed to roll back meteor block at {}", p);
                        }
                    } catch (RuntimeException problem) {
                        LOG.error("Rollback listener failed at {}. Continuing with the other meteor cells", p, problem);
                    }
                }
            } finally {
                level.restoringBlockSnapshots = prior;
                if (attempted) {
                    data.putByteArray(KEY, pending);
                    var store = bus.itemHandler();
                    if (store.amount(slot) == count - 1 && (count == 1
                            || ItemStack.isSameItemSameComponents(item, store.resource(slot)))) {
                        store.setContents(slot, item, count);
                        bus.setChanged();
                    }
                    controller.setChanged();
                }
            }
        }

        @Override public void publish() {
            for (int i = 0; i < snapshots.size(); ++i) {
                var snap = snapshots.get(i);
                BlockPos p = snap.getPos();
                try {
                    if (!loaded(p)) continue;
                    BlockState before = snap.getState();
                    BlockState after = level.getBlockState(p);
                    if (after != palette.get(plan.kind(i))) continue;
                    after.onPlace(level, p, before, false);
                    level.markAndNotifyBlock(p, level.getChunkAt(p), before, after, FLAGS, 512);
                } catch (RuntimeException problem) {
                    LOG.error("Meteor was settled but a block notification failed at {}", p, problem);
                }
            }
        }
    }
}
