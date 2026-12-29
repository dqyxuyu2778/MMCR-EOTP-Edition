package dev.eotp.edition.integration.resonance;

import dev.eotp.core.integration.resonance.SourceResonance;
import cn.howxu.mmcr.api.capability.MachineCapability;
import cn.howxu.mmcr.api.capability.plan.*;
import cn.howxu.mmcr.api.recipe.modifier.RecipeModifier.IOType;
import cn.howxu.mmcr.api.recipe.requirement.*;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Set;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

// Evaluated during the live tick plan, so MMCR does not compile a constant rate for the entire run.
public record ResonantOutput(GlobalPos origin) implements MachineRequirement {
    public static final ResourceLocation RECIPE = ResourceLocation.parse("kubejs:source_resonance_generator/generate");
    private static final ResourceLocation ID = ResourceLocation.parse("eotp_core:resonant_output");
    private static final MapCodec<ResonantOutput> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.STRING.fieldOf("type").forGetter(r -> ID.toString()),
            GlobalPos.CODEC.fieldOf("origin").forGetter(ResonantOutput::origin)
    ).apply(i, (ignored, pos) -> new ResonantOutput(pos)));
    // Seven immutable rates. Every plan and every resource reservation remains native and live.
    private static final class Rates {
        static final EnergyRequirement[] OUTPUTS = new EnergyRequirement[SourceResonance.MAX_TYPES + 1];
        static {
            for (int n = 0; n < OUTPUTS.length; n++)
                OUTPUTS[n] = new EnergyRequirement(IOType.OUTPUT, SourceResonance.rate(n));
        }
    }

    private static final RequirementHandler<ResonantOutput> HANDLER = new RequirementHandler<>() {
        public RequirementPlan plan(ResonantOutput value, List<MachineCapability> caps, PlanningContext ctx) {
            var server = ServerLifecycleHooks.getCurrentServer();
            var level = server == null ? null : server.getLevel(value.origin.dimension());
            if (level == null) return RequirementHandlerSupport.blockedPlan(value, ctx,
                    cn.howxu.mmcr.api.capability.status.BuiltinFailureReasons.MISSING_OUTPUT);
            int types = SourceResonance.sourceTypes(level, value.origin.pos());
            return EnergyRequirement.TYPE.handler().plan(Rates.OUTPUTS[types], caps, ctx);
        }
        public List<ResourceWakeup> resourceWakeups(ResonantOutput value) {
            return EnergyRequirement.TYPE.handler().resourceWakeups(Rates.OUTPUTS[0]);
        }
    };
    public static final RequirementType<ResonantOutput> TYPE = new RequirementType<>() {
        public ResourceLocation id() { return ID; }
        public MapCodec<ResonantOutput> codec() { return CODEC; }
        public RequirementHandler<ResonantOutput> handler() { return HANDLER; }
        public Set<ResourceLocation> capabilityIds() { return EnergyRequirement.TYPE.capabilityIds(); }
        public ResonantOutput copy(ResonantOutput r) { return r; }
    };
    public RequirementType<ResonantOutput> type() { return TYPE; }
    public IOType io() { return IOType.OUTPUT; }
}
