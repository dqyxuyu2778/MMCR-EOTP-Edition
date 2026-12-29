package dev.eotp.core.integration.mining;

import cn.howxu.mmcr.api.machine.definition.MachineIoView;
import dev.eotp.core.integration.excavator.VeinExcavator;
import dev.mmcrextra.api.processing.ParallelLimits;

/** Keep the mining rules in the pack. Each hook reads current state and never consumes it. */
public final class MiningLimits {
    private MiningLimits() {}

    public static void registerMiner() {
        ParallelLimits.onRequest(MinerCompletion.MACHINE, MinerCompletion.RECIPE, MinerCompletion::capacity);
    }

    public static void registerExcavator() {
        ParallelLimits.onQuote(VeinExcavator.MACHINE, VeinExcavator.RECIPE,
                (host, execution, maximum) -> VeinExcavator.limit(host, maximum));
    }

    public static void registerDrill() {
        ParallelLimits.onQuote(ReservoirDrill.MACHINE, ReservoirDrill.RECIPE,
                (host, execution, maximum) -> ReservoirDrill.limit(
                        new MachineIoView(host.componentRuntime().capabilitySnapshot()), execution, maximum));
    }
}
