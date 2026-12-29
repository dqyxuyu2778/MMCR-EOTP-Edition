package dev.eotp.core.integration.refiner;

import cn.howxu.mmcr.internal.block.MachineControllerBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class AetherControllerCasings {
    private AetherControllerCasings() {}

    public static boolean matches(BlockState state) {
        if (!(state.getBlock() instanceof MachineControllerBlock controller)) return false;
        var id = controller.machineId();
        if (id == null || !id.getNamespace().equals("kubejs")) return false;
        return switch (id.getPath()) {
            case "aether_coke_oven" -> true;
            case "gem_fabricator", "source_resonance_generator", "source_distillation_tower", "hymn_refiner", "hymn_altar_module", "hymn_steam_module", "gravitite_module" -> true;
            case "large_centrifuge", "large_chemical_reactor" -> true;
            case "stormflash_electric_furnace", "stormflash_electric_blast_furnace", "stormflash_electric_altar" -> true;
            default -> false;
        };
    }
}
