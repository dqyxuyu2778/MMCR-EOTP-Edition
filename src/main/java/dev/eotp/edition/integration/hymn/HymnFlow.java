package dev.eotp.edition.integration.hymn;

import cn.howxu.mmcr.api.capability.MachineCapability;
import cn.howxu.mmcr.api.capability.plan.*;
import cn.howxu.mmcr.api.recipe.modifier.RecipeModifier.IOType;
import cn.howxu.mmcr.api.recipe.requirement.*;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.eotp.core.EOTPCore;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.FluidIngredient;

/** Ordinary fluid requirements are paid once at start. A distinct type stays in MMCR's tick plan. */
public record HymnFlow(FluidIngredient fluid, int amount) implements MachineRequirement {
    private static final ResourceLocation ID = EOTPCore.id("hymn_flow");
    private static final MapCodec<HymnFlow> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
        Codec.STRING.fieldOf("type").forGetter(r -> ID.toString()),
        FluidIngredient.CODEC.fieldOf("fluid").forGetter(HymnFlow::fluid),
        Codec.intRange(1, Integer.MAX_VALUE).fieldOf("amount").forGetter(HymnFlow::amount)
    ).apply(i, (id, fluid, amount) -> new HymnFlow(fluid, amount)));
    private FluidRequirement nativeInput() { return new FluidRequirement(IOType.INPUT, fluid, amount, FluidStack.EMPTY); }
    private static final RequirementHandler<HymnFlow> HANDLER = new RequirementHandler<>() {
        public RequirementPlan plan(HymnFlow r, List<MachineCapability> caps, PlanningContext context) {
            return FluidRequirement.TYPE.handler().plan(r.nativeInput(), caps, context);
        }
        public List<ResourceWakeup> resourceWakeups(HymnFlow r) {
            return FluidRequirement.TYPE.handler().resourceWakeups(r.nativeInput());
        }
    };
    public static final RequirementType<HymnFlow> TYPE = new RequirementType<>() {
        public ResourceLocation id() { return ID; }
        public MapCodec<HymnFlow> codec() { return CODEC; }
        public RequirementHandler<HymnFlow> handler() { return HANDLER; }
        public Set<ResourceLocation> capabilityIds() { return FluidRequirement.TYPE.capabilityIds(); }
        public HymnFlow copy(HymnFlow value) { return value; }
    };
    public static void register() { RequirementHandlerRegistry.register(TYPE); }
    public RequirementType<HymnFlow> type() { return TYPE; }
    public IOType io() { return IOType.INPUT; }
}