package dev.eotp.core.integration.mining;

import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import net.minecraft.resources.ResourceLocation;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Simulate one drill for the entire batch. Only the paid-output callback actually wears it. */
public final class MinerCompletion {
    @FunctionalInterface
    public interface Drill {
        boolean use(BlockEntity controller, int lanes, boolean commit);
    }

    private static volatile Drill tool;

    static final ResourceLocation MACHINE = ResourceLocation.parse("kubejs:aether_miner");
    static final ResourceLocation RECIPE = ResourceLocation.parse("kubejs:aether_mining/gravitite");

    private MinerCompletion() {}

    public static boolean owns(MachineControllerBlockEntity host, MachineRecipe recipe) {
        return recipe != null && RECIPE.equals(recipe.id()) && MACHINE.equals(host.machineId());
    }

    public static void onDrill(Drill operation) {
        tool = Objects.requireNonNull(operation);
    }

    // Retain the entry point used by the old single-lane startup script.
    public static void onPaid(Predicate<BlockEntity> callback) {
        Objects.requireNonNull(callback);
        onDrill((controller, lanes, commit) -> lanes == 1 && (!commit || callback.test(controller)));
    }

    public static long capacity(BlockEntity controller, long maximum) {
        Drill op = tool;
        if (op == null) return 0L;
        for (int lanes = (int) Math.min(4, maximum); lanes > 0; --lanes) {
            if (op.use(controller, lanes, false)) return lanes;
        }
        return 0L;
    }

    public static boolean available(BlockEntity controller, long actual) {
        Drill op = tool;
        return op != null && actual > 0 && actual <= 4 && op.use(controller, (int) actual, false);
    }

    public static boolean settleOnce(CompoundTag receipt, BooleanSupplier debit) {
        if (receipt.getBoolean("eotpDrillPaid")) return true;
        // A thrown or reentrantly saved mutation has unknown effects. Never debit it a second time.
        if (receipt.getBoolean("eotpDrillInFlight")) return false;
        receipt.putBoolean("eotpDrillInFlight", true);
        boolean paid = debit.getAsBoolean();
        if (paid) receipt.putBoolean("eotpDrillPaid", true);
        receipt.remove("eotpDrillInFlight");
        return paid;
    }

    public static boolean settle(BlockEntity controller, long actual) {
        Drill op = tool;
        return op != null && actual > 0 && actual <= 4 && op.use(controller, (int) actual, true);
    }

    public static boolean settle(BlockEntity controller) {
        return settle(controller, 1L);
    }
}
