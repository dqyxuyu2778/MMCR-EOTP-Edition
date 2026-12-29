package dev.eotp.core.integration.refiner;

import cn.howxu.mmcr.api.machine.FactoryThreadSpec;
import cn.howxu.mmcr.api.recipe.helper.CraftingStatus;
import cn.howxu.mmcr.internal.recipe.FactoryRecipeThread;
import cn.howxu.mmcr.internal.runtime.FactorySnapshot;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import cn.howxu.mmcr.internal.tile.CombinedPortBlockEntity;
import cn.howxu.mmcr.internal.tile.ExtendedCombinedPortBlockEntity;
import cn.howxu.mmcr.internal.storage.LongItemStorage;
import cn.howxu.mmcr.util.IOType;
import net.minecraft.world.level.block.entity.BlockEntity;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** The native base lane processes the four outputs. Only the second lane may burn altar fuel. */
public final class AetherCokeOven {
    public static final ResourceLocation ID = ResourceLocation.parse("kubejs:aether_coke_oven");
    public static final ResourceLocation FUEL = ID.withSuffix("/altar_fuel");
    public static final List<FactoryThreadSpec> EXTRA = List.of(new FactoryThreadSpec("altar_fuel", List.of(FUEL)));
    private static final Set<ResourceLocation> SMELTING = Set.of(
            ID.withSuffix("/golden_amber_coke"), ID.withSuffix("/crystal_coke"),
            ID.withSuffix("/holiday_coke"), ID.withSuffix("/steel"));

    public static boolean accepts(FactoryRecipeThread lane, ResourceLocation recipe) {
        return accepts(lane.isBaseThread(), lane.isCoreThread(), lane.threadName(), recipe);
    }

    static boolean accepts(boolean base, boolean core, String name, ResourceLocation recipe) {
        if (base) return recipe != null && SMELTING.contains(recipe);
        return core && "altar_fuel".equals(name) && FUEL.equals(recipe);
    }

    // Shared refiner hook calls here only when the port was not a standard input bus.
    static LongItemStorage combinedFuelInput(ResourceLocation machine, ResourceLocation recipe, BlockEntity block) {
        if (!ID.equals(machine) || !FUEL.equals(recipe)) return null;
        if (block instanceof CombinedPortBlockEntity port && port.ioType() == IOType.INPUT)
            return port.nativeItemHandler();
        if (block instanceof ExtendedCombinedPortBlockEntity port && port.ioType() == IOType.INPUT)
            return port.nativeItemHandler();
        return null;
    }

    public static boolean fueled(MachineControllerBlockEntity oven) {
        if (!ID.equals(oven.machineId()) || !(oven.getLevel() instanceof ServerLevel)
                || oven.isRemoved() || oven.isRedstonePaused()) return false;
        var structure = oven.currentStructureSnapshot();
        return structure.formed() && structure.structureAreaLoaded()
                && supplied(oven.currentRuntimeSnapshot().factory());
    }

    static boolean supplied(FactorySnapshot factory) {
        if (factory.paused() || factory.laneLimit() != 2 || factory.presentationLanes().size() != 2) return false;
        var lane = factory.presentationLanes().get(1);
        if (!lane.coreThread() || !"core-altar_fuel".equals(lane.laneId()) || !lane.active()
                || lane.failure() != null || !FUEL.toString().equals(lane.recipeId())) return false;
        // MMCR compacts the state list when a lane has neither a recipe nor an error.
        // Match by recipe ID so the first batch starts while the base lane is still idle.
        for (var work : factory.lanes()) {
            if (FUEL.equals(work.recipeId())) return work.failure() == null
                    && work.totalTick() > 0 && work.tick() < work.totalTick()
                    && work.status().getStatus() == CraftingStatus.Status.CRAFTING;
        }
        return false;
    }

    private AetherCokeOven() {}
}
