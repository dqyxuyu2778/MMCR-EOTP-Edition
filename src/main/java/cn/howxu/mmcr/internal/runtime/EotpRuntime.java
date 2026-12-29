package cn.howxu.mmcr.internal.runtime;

import cn.howxu.mmcr.api.capability.CapabilitySnapshot;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.compat.ars_nouveau.SourceRequirement;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import dev.eotp.core.integration.resonance.SourceResonance;
import dev.eotp.edition.integration.resonance.ResonantOutput;
import dev.eotp.edition.integration.spiritus.SpiritusExtractor;
import dev.eotp.edition.integration.stone.StoneGenerator;
import dev.mmcrextra.Integrations;
import dev.mmcrextra.integration.CorePortCapability;
import dev.mmcrextra.integration.CorePortKind;
import java.util.List;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/** Optional machine bridges. First used by running controllers, after mod discovery. */
final class EotpRuntime {
    private static final boolean STONE = Integrations.has("kubejs", "aether", "deep_aether", "theaurorian");
    private static final boolean SPIRITUS = Integrations.has("neovitae", "kubejs");
    private static final boolean RESONANCE = Integrations.has("ars_nouveau", "kubejs", "aether");
    private static final boolean SPELLS = Integrations.has("irons_spellbooks");

    private EotpRuntime() {}

    static boolean deliverStone(CraftingRuntime lane) {
        return STONE && StoneGenerator.deliver(lane);
    }

    static boolean needsFluidCheck(MachineControllerBlockEntity controller, @Nullable MachineRecipe recipe,
                                   MachineRequirement requirement) {
        return STONE && recipe != null && StoneGenerator.recheck(recipe, requirement)
                && StoneGenerator.owner(controller) == StoneGenerator.find(recipe.recipePoolId());
    }

    static long timerDeadline(CraftingRuntime lane, ServerLevel level, long due) {
        if (!SPIRITUS || !lane.active() || lane.totalTick() != SpiritusExtractor.DURATION || lane.finishPending()) return due;
        var recipe = lane.recipe();
        if (!SpiritusExtractor.MACHINE.equals(recipe.recipePoolId()) || SpiritusExtractor.mask(recipe.id()) == 0
                || !SpiritusExtractor.owner(lane.controller())) return due;
        long remaining = lane.totalTick() - lane.tickCount();
        return remaining > 0 && due == level.getGameTime() + remaining + 1 ? due - 1 : due;
    }

    static boolean casting(ComponentRuntime components) {
        return SPELLS && casting(components.capabilitySnapshot());
    }

    static boolean casting(CapabilitySnapshot snapshot) {
        if (!SPELLS) return false;
        var capabilities = snapshot.capabilities();
        for (int i = 0; i < capabilities.size(); i++) {
            if (capabilities.get(i) instanceof CorePortCapability port
                    && port.port.portKind == CorePortKind.CONTINUOUS_SPELL_OUTPUT && port.port.casting.remaining() > 0) {
                return true;
            }
        }
        return false;
    }

    static boolean resonant(@Nullable MachineRecipe recipe) {
        return RESONANCE && recipe != null && Generation.matches(recipe);
    }

    /** Keep the optional Ars classes out of ordinary controller verification. */
    static final class Generation {
        private Generation() {}

        static boolean matches(MachineRecipe recipe) {
            return ResonantOutput.RECIPE.equals(recipe.id());
        }

        static List<MachineRequirement> requirements(MachineControllerBlockEntity host) {
            return List.of(SourceRequirement.input(10),
                    new ResonantOutput(GlobalPos.of(host.getLevel().dimension(), host.getBlockPos())));
        }

        static long rate(ServerLevel level, MachineControllerBlockEntity host) {
            return SourceResonance.output(level, host.getBlockPos());
        }
    }
}
