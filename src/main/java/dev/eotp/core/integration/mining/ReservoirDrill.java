package dev.eotp.core.integration.mining;

import cn.howxu.mmcr.api.controller.ControllerScreenTextScope;
import cn.howxu.mmcr.api.machine.BlockRotator;
import cn.howxu.mmcr.api.machine.definition.MachineIoView;
import cn.howxu.mmcr.api.machine.definition.RecipeStartContext;
import cn.howxu.mmcr.api.recipe.FluidOutput;
import cn.howxu.mmcr.api.recipe.requirement.EnergyRequirement;
import cn.howxu.mmcr.api.recipe.requirement.FluidRequirement;
import cn.howxu.mmcr.internal.block.MachineControllerBlock;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import flaxbeard.immersivepetroleum.api.reservoir.Reservoir;
import flaxbeard.immersivepetroleum.api.reservoir.ReservoirHandler;
import flaxbeard.immersivepetroleum.api.reservoir.ReservoirType;
import flaxbeard.immersivepetroleum.common.cfg.IPServerConfig;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

/** One MMCR execution represents one second of IP's infinite pumpjack, per paid parallel. */
public final class ReservoirDrill {
    public static final ResourceLocation MACHINE = ResourceLocation.parse("kubejs:reservoir_drill");
    public static final ResourceLocation RECIPE = MACHINE.withSuffix("/pump");
    public static final int MAX_PARALLEL = 8;
    public static final BlockPos FOOT = new BlockPos(0, -1, -2);
    private static final ResourceLocation STATUS = MACHINE.withSuffix("/reservoir");

    private ReservoirDrill() {}

    public static BlockPos probe(BlockPos controller, Direction facing) {
        return controller.offset(BlockRotator.rotateSouthTo(FOOT, facing)).below();
    }

    public static int duration() { return 20; }

    public static int power() {
        return IPServerConfig.ALL.isLoaded() ? IPServerConfig.EXTRACTION.pumpjack_consumption.get() : 1024;
    }

    // IP stores flow on the individual reservoir. "fluidtrace" and pumpjack_speed describe finite wells.
    // Resolve the current recipe by the saved ID: cached region objects can survive a data reload.
    static FluidStack product(@Nullable Reservoir well) {
        if (well == null || !well.isInfinite()) return FluidStack.EMPTY;
        var type = ReservoirType.map.get(well.getType().id());
        if (type == null) return FluidStack.EMPTY;
        var fluid = type.value().getFluid();
        int flow = well.getInfinityFlowRate();
        if (fluid == null || fluid == Fluids.EMPTY || flow <= 0 || flow > 10_000) return FluidStack.EMPTY;
        return new FluidStack(fluid, flow * duration());
    }

    private static FluidStack sample(MachineControllerBlockEntity machine) {
        if (!(machine.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || machine.isRemoved()) return FluidStack.EMPTY;
        var state = machine.getBlockState();
        if (!state.getOptionalValue(MachineControllerBlock.FORMED).orElse(false)) return FluidStack.EMPTY;
        var facing = state.getOptionalValue(MachineControllerBlock.FACING).orElse(null);
        if (facing == null || !facing.getAxis().isHorizontal()) return FluidStack.EMPTY;
        var below = probe(machine.getBlockPos(), facing);
        if (!level.hasChunkAt(below)) return FluidStack.EMPTY;
        return product(ReservoirHandler.getReservoir(level, below));
    }

    static long fit(MachineIoView io, FluidStack output, long maximum) {
        if (maximum < 1 || output.isEmpty()) return 0;
        return Math.min(Math.min(maximum, MAX_PARALLEL), io.fluidOutputCapacity(output) / output.getAmount());
    }

    public static void beforeStart(RecipeStartContext ctx) {
        var context = ctx.machineContext();
        var machine = context.controller();
        if (machine == null || !MACHINE.equals(machine.machineId()) || !RECIPE.equals(ctx.recipeId())
                || ctx.effectiveParallelism() < 1 || ctx.effectiveParallelism() > MAX_PARALLEL) {
            ctx.cancel();
            return;
        }
        FluidStack output = sample(machine);
        boolean ready = fit(context.ioView(), output, ctx.effectiveParallelism()) > 0;
        Component text = output.isEmpty() ? Component.translatable("status.kubejs.reservoir_drill.empty")
                : ready ? Component.translatable("status.kubejs.reservoir_drill.flow", output.getHoverName(),
                        output.getAmount() / duration())
                : Component.translatable("status.kubejs.reservoir_drill.full", output.getHoverName());
        context.screenText().append(ControllerScreenTextScope.CONTROLLER, STATUS, text);
        if (!ready) {
            ctx.cancel();
            return;
        }
        prepare(ctx, output, power());
    }

    static void prepare(RecipeStartContext ctx, FluidStack output, int power) {
        ctx.setDuration(duration());
        ctx.setRequirements(List.of(new EnergyRequirement(power), FluidRequirement.output(new FluidOutput(output))));
    }

    // MMCR's ordinary start planner quotes inputs only. Limit it to the volume that can be delivered.
    // A tank that fills later remains protected by the native MMCR finish/retry ledger.
    public static long limit(MachineIoView io, RecipeStartContext.ExecutionSnapshot execution, long maximum) {
        var rules = execution.requirements();
        if (rules.size() != 2 || !(rules.get(1) instanceof FluidRequirement fluid) || fluid.io().isInput()) return 0;
        return fit(io, fluid.stack(), maximum);
    }
}
