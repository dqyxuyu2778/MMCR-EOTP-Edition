package dev.eotp.core.integration.mining;

import cn.howxu.mmcr.api.recipe.ActiveMachineRecipe;
import cn.howxu.mmcr.internal.runtime.CraftingRuntime;
import dev.eotp.core.integration.excavator.VeinExcavator;
import dev.eotp.core.integration.meteor.MeteorLanding;
import dev.eotp.core.integration.meteor.MeteorWatch;
import dev.mmcrextra.api.processing.SettlementHook;
import dev.mmcrextra.api.processing.SettlementRules;
import java.util.function.BooleanSupplier;
import net.minecraft.resources.ResourceLocation;

/** Called by Core only after the corresponding optional integrations have been selected. */
public final class EotpSettlements {
    private EotpSettlements() {}

    public static void registerMiner() {
        SettlementRules.register(MinerCompletion.MACHINE, MinerCompletion.RECIPE, new Miner());
    }

    public static void registerExcavator() {
        Excavator.register();
    }

    public static void registerMeteor() {
        var machine = ResourceLocation.parse("kubejs:aether_meteor");
        var hook = new Meteor();
        SettlementRules.register(machine, machine.withSuffix("/meteor_core"), hook);
        SettlementRules.register(machine, machine.withSuffix("/call"), hook);
    }

    private static final class Miner implements SettlementHook {
        @Override public Delivery beforeOutput(CraftingRuntime lane, ActiveMachineRecipe order) {
            // KubeJS beforeFinish runs only for the first successful plan. The drill can then be removed.
            return MinerCompletion.available(lane.controller(), order.getParallelism()) ? Delivery.PROCEED : Delivery.RETRY;
        }

        @Override public boolean settle(CraftingRuntime lane, ActiveMachineRecipe order, BooleanSupplier current) {
            return MinerCompletion.settleOnce(order.getDataCompound(),
                    () -> current.getAsBoolean() && MinerCompletion.settle(lane.controller(), order.getParallelism()));
        }
    }

    /** Keep optional IE classes outside the miner and meteor registration paths. */
    private static final class Excavator implements SettlementHook {
        static void register() {
            SettlementRules.register(VeinExcavator.MACHINE, VeinExcavator.RECIPE, new Excavator());
        }

        @Override public void paid(CraftingRuntime lane, ActiveMachineRecipe order) {
            VeinExcavator.paid(lane.controller(), order);
        }

        @Override public Delivery beforeOutput(CraftingRuntime lane, ActiveMachineRecipe order) {
            return VeinExcavator.beginDelivery(lane.controller(), order);
        }

        @Override public boolean settle(CraftingRuntime lane, ActiveMachineRecipe order, BooleanSupplier current) {
            return current.getAsBoolean() && VeinExcavator.settle(lane.controller(), order);
        }
    }

    private static final class Meteor implements SettlementHook {
        @Override public void paid(CraftingRuntime lane, ActiveMachineRecipe order) {
            MeteorLanding.freeze(lane.controller(), order);
        }

        @Override public void bound(CraftingRuntime lane, ActiveMachineRecipe order) {
            MeteorWatch.watch(lane);
        }

        @Override public boolean settle(CraftingRuntime lane, ActiveMachineRecipe order, BooleanSupplier current) {
            if (!MeteorLanding.settle(lane.controller(), order, current)) return false;
            MeteorWatch.completed(lane, order);
            return true;
        }
    }
}
