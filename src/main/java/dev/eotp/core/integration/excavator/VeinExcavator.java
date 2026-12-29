package dev.eotp.core.integration.excavator;

import dev.eotp.core.integration.excavator.base.VeinReceipts;
import blusunrize.immersiveengineering.api.ApiUtils;
import blusunrize.immersiveengineering.api.excavator.ExcavatorHandler;
import blusunrize.immersiveengineering.api.excavator.MineralMix;
import blusunrize.immersiveengineering.api.excavator.MineralVein;
import blusunrize.immersiveengineering.api.excavator.MineralWorldInfo;
import blusunrize.immersiveengineering.common.config.IEServerConfig;
import cn.howxu.mmcr.api.machine.BlockRotator;
import cn.howxu.mmcr.api.machine.definition.RecipeStartContext;
import cn.howxu.mmcr.api.recipe.ActiveMachineRecipe;
import cn.howxu.mmcr.api.recipe.ItemOutput;
import cn.howxu.mmcr.api.recipe.requirement.EnergyRequirement;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.internal.block.MachineControllerBlock;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import cn.howxu.mmcr.internal.recipe.FrozenFinishBatch;
import com.mojang.datafixers.util.Pair;
import dev.mmcrextra.api.processing.SettlementHook.Delivery;
import dev.mmcrextra.api.processing.SettlementHook.Action;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Random;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** Up to eight independent IE buckets per native MMCR cycle. IE owns both the mineral recipe and the vein in the world. */
public final class VeinExcavator {
    public static final ResourceLocation MACHINE = ResourceLocation.fromNamespaceAndPath("kubejs", "vein_excavator");
    public static final ResourceLocation RECIPE = MACHINE.withSuffix("/bucket");
    public static final ResourceLocation CONTROLLER = ResourceLocation.fromNamespaceAndPath("mmcr", "vein_excavator_controller");
    public static final int MAX_PARALLEL = 8;
    public static final BlockPos AXLE = new BlockPos(-5, 2, 0);
    static final String TICKET = "eotp_core:vein_excavator_bucket";
    static final String SETTLED = "eotpExcavatorSettled";
    static final String DEBITED = "eotpExcavatorDebited";
    private static final String DROPS = "nonEmptyBuckets";
    // Only finite veins are held, for one synchronous delivery call including reentrant bus callbacks.
    private static final IdentityHashMap<MineralVein, Object> CLAIMS = new IdentityHashMap<>();

    private VeinExcavator() {}

    public static BlockPos probe(BlockPos controller, Direction facing) {
        return controller.offset(BlockRotator.rotateSouthTo(AXLE, facing)).below(4);
    }

    public static int ticksPerBucket(double degreesPerTick) {
        return Math.max(1, (int)Math.ceil(45D / degreesPerTick));
    }

    public static int duration() {
        return IEServerConfig.CONFIG_SPEC.isLoaded() ? ticksPerBucket(IEServerConfig.MACHINES.excavator_speed.get()) : 45;
    }

    public static int power() {
        return IEServerConfig.CONFIG_SPEC.isLoaded() ? IEServerConfig.MACHINES.excavator_consumption.get() : 4096;
    }

    // Check the current recipe manager: IE's vein object can retain its previous MineralMix through a reload.
    @Nullable private static MineralMix mix(ServerLevel level, ResourceLocation id) {
        return MineralMix.RECIPES.getById(level, id);
    }

    @Nullable static MineralVein choose(List<Pair<MineralVein, Integer>> eligible, Random random) {
        return new MineralWorldInfo(eligible).getMineralVein(random);
    }

    static ItemStack roll(MineralMix mix, MineralVein vein, BlockPos column, Random random) {
        // Same order and short-circuiting as ExcavatorLogic.fillBucket, including empty/spoil buckets.
        ItemStack ore = mix.getRandomOre(random);
        if (ore.isEmpty()) return ItemStack.EMPTY;
        if (random.nextFloat() < mix.failChance || random.nextFloat() < vein.getFailChance(column)) {
            return mix.getRandomSpoil(random).copy();
        }
        return ore.copy();
    }

    record Bucket(MineralVein vein, MineralMix mix, BlockPos column, long seed) {
        ItemStack drop() {
            return roll(mix, vein, column, new Random(seed));
        }
        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putString("recipe", vein.getMineralName().toString());
            tag.putInt("x", vein.getPos().x());
            tag.putInt("z", vein.getPos().z());
            tag.putInt("radius", vein.getRadius());
            tag.putLong("seed", seed);
            return tag;
        }

        static boolean matches(CompoundTag tag, MineralVein vein) {
            return tag.getInt("x") == vein.getPos().x() && tag.getInt("z") == vein.getPos().z()
                    && tag.getInt("radius") == vein.getRadius() && tag.getString("recipe").equals(vein.getMineralName().toString());
        }
    }

    // Resolve only the paid prefix when a hatch has enough FE for fewer than eight operations.
    // A vein with three digs left may be selected at most three times, including at an overlap.
    static List<Bucket> draw(List<Pair<MineralVein, Integer>> veins, Function<MineralVein, MineralMix> recipes,
                             BlockPos column, int requested, ListTag saved, @Nullable Random random) {
        int count = Math.min(requested, MAX_PARALLEL);
        if (count < 1 || veins.isEmpty()) return List.of();
        var eligible = new ArrayList<Pair<MineralVein, Integer>>();
        var mixes = new IdentityHashMap<MineralVein, MineralMix>();
        for (var entry : veins) {
            var vein = entry.getFirst();
            if (entry.getSecond() <= 0 || vein.isDepleted()) continue;
            MineralMix mix = recipes.apply(vein);
            if (mix != null) {
                mixes.put(vein, mix);
                eligible.add(entry);
            }
        }
        var used = new IdentityHashMap<MineralVein, Integer>();
        var batch = new ArrayList<Bucket>(count);
        for (int i = 0; i < count && !eligible.isEmpty(); i++) {
            MineralVein pick = null;
            var previous = saved.getCompound(i);
            if (previous.contains("seed", Tag.TAG_LONG)) {
                for (var pair : eligible) {
                    if (Bucket.matches(previous, pair.getFirst())) {
                        pick = pair.getFirst();
                        break;
                    }
                }
            }
            long seed;
            if (pick != null) seed = previous.getLong("seed");
            else {
                if (random == null) return List.of(); // Delivery must never reroll a stale or exhausted vein.
                pick = choose(eligible, random);
                if (pick == null) break;
                seed = random.nextLong();
            }
            batch.add(new Bucket(pick, mixes.get(pick), column, seed));
            int limit = ExcavatorHandler.mineralVeinYield;
            if (limit > 0 && used.merge(pick, 1, Integer::sum) >= limit - pick.getDepletion()) {
                MineralVein exhausted = pick;
                eligible.removeIf(entry -> entry.getFirst() == exhausted);
            }
        }
        return random == null && batch.size() != count ? List.of() : batch;
    }

    static CompoundTag saveBatch(List<Bucket> batch, ResourceLocation dimension, BlockPos column) {
        var tag = new CompoundTag();
        tag.putLong("probe", column.asLong());
        tag.putString("dimension", dimension.toString());
        var list = new ListTag();
        for (Bucket pick : batch) list.add(pick.save());
        tag.put("rolls", list);
        return tag;
    }

    private static List<Bucket> batch(MachineControllerBlockEntity machine, int count, int skip,
                                      @Nullable List<ItemStack> drops) {
        boolean create = drops != null;
        if (count < 1 || count > MAX_PARALLEL || skip < 0 || skip >= count) return List.of();
        if (!(machine.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread() || machine.isRemoved()) return List.of();
        var state = machine.getBlockState();
        if (!state.hasProperty(MachineControllerBlock.FACING) || !state.getOptionalValue(MachineControllerBlock.FORMED).orElse(false)) return List.of();
        var facing = state.getValue(MachineControllerBlock.FACING);
        if (!facing.getAxis().isHorizontal()) return List.of();
        var column = probe(machine.getBlockPos(), facing);
        if (!level.hasChunkAt(column)) return List.of();
        var info = ExcavatorHandler.getMineralWorldInfo(level, column);
        var data = machine.getPersistentData();
        var old = data.getCompound(TICKET);
        var dim = level.dimension().location();
        boolean sameWorld = old.contains("probe", Tag.TAG_LONG) && old.getString("dimension").equals(dim.toString());
        // Moving a blocked order within one deposit may change the axle column.
        // Recheck every saved vein under the actual wheel. Keep the old probe for
        // the original fail chance of a legacy roll, even at the new position.
        boolean moved = sameWorld && old.getLong("probe") != column.asLong();
        var saved = sameWorld && (!create || !moved) ? old.getList("rolls", Tag.TAG_COMPOUND) : new ListTag();
        if (!create && saved.size() < count) return List.of();
        // A failed IE callback may already have debited a prefix. Never require its depleted veins again.
        if (skip > 0) {
            saved = saved.copy();
            saved.subList(0, skip).clear();
        }
        var selected = draw(info == null ? List.of() : info.getAllVeins(), vein -> mix(level, vein.getMineralName()),
                !create && moved ? BlockPos.of(old.getLong("probe")) : column, count - skip, saved,
                create ? ApiUtils.RANDOM : null);
        if (create) {
            if (selected.isEmpty()) clear(machine);
            else {
                var next = saveBatch(selected, dim, column);
                for (var pick : selected) drops.add(pick.drop());
                // MMCR preserves the actual output stacks. Only the positions of empty digs are missing.
                next.putInt(DROPS, nonEmpty(drops));
                if (!old.equals(next)) {
                    data.put(TICKET, next);
                    machine.setChanged();
                }
            }
        }
        return selected;
    }

    public static long limit(MachineControllerBlockEntity machine, long allowed) {
        int available = machine.getPersistentData().getCompound(TICKET).getList("rolls", Tag.TAG_COMPOUND).size();
        return Math.min(allowed, Math.min(available, MAX_PARALLEL));
    }

    public static void beforeStart(RecipeStartContext ctx) {
        var machine = ctx.machineContext().controller();
        if (machine == null || !MACHINE.equals(machine.machineId()) || !RECIPE.equals(ctx.recipeId())
                || ctx.effectiveParallelism() < 1 || ctx.effectiveParallelism() > MAX_PARALLEL) {
            ctx.cancel();
            return;
        }
        var drops = new ArrayList<ItemStack>((int)ctx.effectiveParallelism());
        var selected = batch(machine, (int)ctx.effectiveParallelism(), 0, drops);
        if (selected.isEmpty()) {
            ctx.cancel();
            return;
        }
        prepare(ctx, drops, duration(), power());
    }

    static void prepare(RecipeStartContext ctx, List<ItemStack> drops, int duration, int power) {
        // One energy rate per craft. The MMCR planner scales FE to the actual number it can run.
        var rules = new ArrayList<MachineRequirement>(1 + drops.size());
        rules.add(new EnergyRequirement(power));
        for (var stack : drops) if (!stack.isEmpty()) rules.add(ItemRequirement.output(new ItemOutput(stack)));
        ctx.setDuration(duration);
        ctx.setRequirements(rules);
    }

    public static boolean owns(MachineControllerBlockEntity controller, @Nullable ActiveMachineRecipe active) {
        return active != null && active.getRecipe() != null && RECIPE.equals(active.getRecipe().id()) && MACHINE.equals(controller.machineId());
    }

    static int nonEmpty(List<ItemStack> drops) {
        int bits = 0;
        for (int i = 0; i < drops.size(); i++) if (!drops.get(i).isEmpty()) bits |= 1 << i;
        return bits;
    }

    // Use the immutable MMCR execution snapshot even if a mineral mix was reloaded while blocked.
    @Nullable static FrozenFinishBatch frozen(ActiveMachineRecipe active, int mask) {
        long paid = active.getParallelism();
        if (!active.hasEffectiveExecutionSnapshot() || paid < 1 || paid > MAX_PARALLEL
                || mask < 0 || mask >= (1 << MAX_PARALLEL)) return null;
        var snapshot = active.effectiveRequirements();
        if (snapshot.isEmpty() || !(snapshot.getFirst() instanceof EnergyRequirement)
                || snapshot.size() - 1 != Integer.bitCount(mask)) return null;
        int earned = Integer.bitCount(mask & ((1 << paid) - 1));
        long[] amounts = new long[snapshot.size() - 1];
        for (int i = 0; i < earned; i++) {
            if (!(snapshot.get(i + 1) instanceof ItemRequirement output) || output.io().isInput()) return null;
            amounts[i] = output.stack().getCount();
        }
        return new FrozenFinishBatch(amounts);
    }

    public static void paid(MachineControllerBlockEntity controller, ActiveMachineRecipe active) {
        if (ExcavatorHandler.mineralVeinYield > 0) ticket(controller, active);
    }

    @Nullable private static CompoundTag ticket(MachineControllerBlockEntity controller, ActiveMachineRecipe active) {
        if (ExcavatorHandler.mineralVeinYield <= 0) return controller.getPersistentData().getCompound(TICKET);
        if (!(controller.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) return null;
        if (!FiniteDigs.sameDimension(controller.getPersistentData(), active.getDataCompound(),
                level.dimension().location().toString())) return null;
        return FiniteDigs.bind(controller.getPersistentData(), active.getDataCompound(), controller.getBlockPos().asLong(),
                (int)active.getParallelism(), VeinReceipts.existing(level));
    }

    public static Delivery beginDelivery(MachineControllerBlockEntity controller, ActiveMachineRecipe active) {
        int paid = (int)active.getParallelism();
        var ticket = ticket(controller, active);
        if (ticket == null) return Delivery.RETRY;
        var selected = batch(controller, paid, 0, null);
        if (selected.isEmpty()) {
            // A missing chunk or temporarily missing mix is retryable. Only a proven loss of yield
            // cancels the stale dig. Neither path can substitute a fresh random draw.
            if (!exhausted(controller, ticket, paid)) return Delivery.RETRY;
            clear(controller);
            return Delivery.CANCEL;
        }
        if (ExcavatorHandler.mineralVeinYield > 0 && !FiniteDigs.available((ServerLevel)controller.getLevel(), selected))
            return Delivery.RETRY;
        if (!ticket.contains(DROPS, Tag.TAG_INT)) {
            // Legacy ticket: replay its stored seeds once, matching the original effective snapshot.
            var drops = selected.stream().map(Bucket::drop).toList();
            var output = totals(active, drops);
            if (output == null) return Delivery.RETRY;
            return claim(selected, output);
        }
        var output = frozen(active, ticket.getInt(DROPS));
        return output == null ? Delivery.RETRY : claim(selected, output);
    }

    private static boolean exhausted(MachineControllerBlockEntity controller, CompoundTag ticket, int count) {
        int limit = ExcavatorHandler.mineralVeinYield;
        if (limit <= 0 || !(controller.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || !ticket.getString("dimension").equals(level.dimension().location().toString())) return false;
        var column = BlockPos.of(ticket.getLong("probe"));
        if (!level.hasChunkAt(column)) return false;
        var info = ExcavatorHandler.getMineralWorldInfo(level, column);
        if (info == null) return false;
        var saved = ticket.getList("rolls", Tag.TAG_COMPOUND);
        var used = new IdentityHashMap<MineralVein, Integer>();
        for (int i = 0; i < Math.min(count, saved.size()); i++) {
            for (var pair : info.getAllVeins()) {
                var vein = pair.getFirst();
                if (!Bucket.matches(saved.getCompound(i), vein)) continue;
                if (used.merge(vein, 1, Integer::sum) > limit - vein.getDepletion()) return true;
                break;
            }
        }
        return false;
    }

    static Delivery claim(List<Bucket> selected, FrozenFinishBatch output) {
        int limit = ExcavatorHandler.mineralVeinYield;
        if (limit <= 0) return Delivery.frozen(output);
        synchronized (CLAIMS) {
            var used = new IdentityHashMap<MineralVein, Integer>();
            for (var pick : selected) {
                var vein = pick.vein();
                if (CLAIMS.containsKey(vein) || used.merge(vein, 1, Integer::sum) > limit - vein.getDepletion())
                    return Delivery.RETRY;
            }
            var owner = new Object();
            for (var vein : used.keySet()) CLAIMS.put(vein, owner);
            return new Delivery(Action.PROCEED, output, () -> {
                synchronized (CLAIMS) {
                    for (var vein : used.keySet()) CLAIMS.remove(vein, owner);
                }
            });
        }
    }

    // The normal MMCR rule is "per-craft outputs × parallelism". Here every bucket already
    // contains its own independent IE roll. Empty digs consume one share but add no output.
    // Later candidates that were not powered contribute zero, even after a blocked output reload.
    @Nullable static FrozenFinishBatch totals(ActiveMachineRecipe active, List<ItemStack> paid) {
        if (!active.hasEffectiveExecutionSnapshot() || paid.isEmpty() || paid.size() > MAX_PARALLEL
                || active.getParallelism() != paid.size()) return null;
        var snapshot = active.effectiveRequirements();
        if (snapshot.isEmpty() || !(snapshot.getFirst() instanceof EnergyRequirement)) return null;
        long[] amounts = new long[snapshot.size() - 1];
        int index = 0;
        for (var stack : paid) if (!stack.isEmpty()) {
            if (index >= amounts.length || !(snapshot.get(index + 1) instanceof ItemRequirement output)
                    || output.io().isInput() || !ItemStack.matches(output.stack(), stack)) return null;
            amounts[index++] = stack.getCount();
        }
        return new FrozenFinishBatch(amounts);
    }

    public static void clear(MachineControllerBlockEntity controller) {
        var data = controller.getPersistentData();
        if (data.contains(TICKET)) {
            data.remove(TICKET);
            controller.setChanged();
        }
    }

    static boolean debitOnce(ActiveMachineRecipe active, List<Bucket> remaining) {
        return debit(active.getDataCompound(), active.getParallelism(), remaining, Bucket::vein);
    }

    static <T> boolean debit(CompoundTag receipt, long paid, List<T> remaining, Function<T, MineralVein> source) {
        int completed = receipt.getInt(DEBITED);
        if (receipt.getBoolean(SETTLED) || completed < 0 || paid < 1 || paid > MAX_PARALLEL
                || remaining.size() + completed != paid) return false;
        int limit = ExcavatorHandler.mineralVeinYield;
        if (limit > 0) {
            var used = new IdentityHashMap<MineralVein, Integer>();
            for (var pick : remaining) {
                var vein = source.apply(pick);
                if (used.merge(vein, 1, Integer::sum) > limit - vein.getDepletion()) return false;
            }
            for (var pick : remaining) {
                var vein = source.apply(pick);
                int before = vein.getDepletion();
                // IE 12.4 increments before invoking MARK_SAVE_DATA_DIRTY, which may throw.
                // Record only observed changes. A retry resumes after this exact paid prefix.
                try {
                    vein.deplete();
                } catch (RuntimeException failure) {
                    // Depletion changed even if IE's save notification failed before marking its data.
                    if (vein.getDepletion() > before) blusunrize.immersiveengineering.common.IESaveData.markInstanceDirty();
                    throw failure;
                } finally {
                    if (vein.getDepletion() > before) receipt.putInt(DEBITED, ++completed);
                }
                if (vein.getDepletion() == before) return false;
            }
        }
        receipt.putBoolean(SETTLED, true);
        return true;
    }

    public static boolean settle(MachineControllerBlockEntity controller, ActiveMachineRecipe active) {
        var data = active.getDataCompound();
        if (data.getBoolean(SETTLED)) return true;
        int paid = (int)active.getParallelism();
        var ticket = ticket(controller, active);
        if (ticket == null && controller.getLevel() instanceof ServerLevel world)
            ticket = FiniteDigs.movedReceipt(world, controller.getPersistentData(), data, paid);
        if (ticket == null) return false;
        List<Bucket> remaining;
        ServerLevel level = ExcavatorHandler.mineralVeinYield > 0 ? (ServerLevel)controller.getLevel() : null;
        var previous = level == null ? null : VeinReceipts.existing(level);
        var id = previous == null ? null : ticket.getUUID(VeinReceipts.TRANSACTION);
        if (previous != null && !previous.enter(id)) return false;
        try {
            int completed = data.getInt(DEBITED);
            if (level != null && ticket.contains(DROPS, Tag.TAG_INT)) {
                // The paid prefix and its display stack are frozen. Do not resolve the mix
                // or use today's wheel position to re-select an already delivered vein.
                remaining = List.of();
                if (!debit(data, paid, FiniteDigs.paidVeins(level, ticket, completed, paid), vein -> vein)) return false;
            } else {
                remaining = batch(controller, paid, completed, null);
                if (level != null && remaining.size() + completed != paid) {
                    if (!debit(data, paid, FiniteDigs.paidVeins(level, ticket, completed, paid), vein -> vein)) return false;
                } else if (!debitOnce(active, remaining)) return false;
            }
        } finally {
            if (previous != null) previous.leave(id);
            if (level != null) {
                var book = VeinReceipts.existing(level);
                if (book == null && !data.getBoolean(SETTLED) && data.getInt(DEBITED) < paid) book = VeinReceipts.of(level);
                if (book != null) {
                    FiniteDigs.record(book, controller.getBlockPos().asLong(), ticket, paid, data);
                    book.detachIfEmpty(level);
                }
            }
        }
        var visible = ItemStack.EMPTY;
        if (ticket.contains(DROPS, Tag.TAG_INT)) {
            if ((ticket.getInt(DROPS) & ((1 << paid) - 1)) != 0 && active.effectiveRequirements().size() > 1
                    && active.effectiveRequirements().get(1) instanceof ItemRequirement item) visible = item.stack();
        } else {
            for (var pick : remaining) {
                visible = pick.drop();
                if (!visible.isEmpty()) break;
            }
        }
        clear(controller);
        BucketLoad.send(controller, visible);
        return true;
    }
}
