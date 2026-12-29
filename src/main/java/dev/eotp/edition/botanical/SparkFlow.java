package dev.eotp.edition.botanical;

import cn.howxu.mmcr.api.capability.MachineCapability;
import cn.howxu.mmcr.api.capability.plan.PlanningContext;
import cn.howxu.mmcr.api.capability.plan.RequirementPlan;
import cn.howxu.mmcr.api.recipe.modifier.RecipeModifier;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.api.recipe.requirement.RequirementExecutionPolicy;
import cn.howxu.mmcr.api.recipe.requirement.RequirementHandler;
import cn.howxu.mmcr.api.recipe.requirement.RequirementHandlerRegistry;
import cn.howxu.mmcr.api.recipe.requirement.RequirementType;
import cn.howxu.mmcr.compat.botania.ManaRequirement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;

/** Use MMCR's own mana reservation and transfer path, but schedule it like an energy input. */
public record SparkFlow(int rate, int ticks) implements MachineRequirement {
    public static final int RATE = 1000;
    public static final ResourceLocation ID = ResourceLocation.parse("eotp_core:terra_plate_spark");
    public SparkFlow {
        if (rate < 1 || rate > RATE || ticks < 1) throw new IllegalArgumentException("Bad mana flow");
    }
    public static void registerType() {
        if (RequirementHandlerRegistry.typeFor(ID) == null) RequirementHandlerRegistry.register(Kind.FLOW);
    }
    public static int time(int mana) { return Math.max(1, Math.ceilDiv(mana,RATE)); }
    @Override public Kind type() { return Kind.FLOW; }
    @Override public RecipeModifier.IOType io() { return RecipeModifier.IOType.INPUT; }
    @Override public RequirementExecutionPolicy execution() { return RequirementExecutionPolicy.TICK_IO; }
    @Override public float consumptionProbability() { return 1F; }
    @Override public long batchAmount(int duration) { return (long) rate * duration; }
    @Override public Object derivationVersion() { return ManaRequirement.input(rate).derivationVersion(); }
    @Override public MachineRequirement searchProjection() { return ManaRequirement.input(rate); }

    public enum Kind implements RequirementType<SparkFlow> {
        FLOW;
        private final MapCodec<SparkFlow> codec = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("type").forGetter(r -> ID.toString()),
                Codec.intRange(1,RATE).fieldOf("rate").forGetter(SparkFlow::rate),
                Codec.intRange(1,Integer.MAX_VALUE).fieldOf("ticks").forGetter(SparkFlow::ticks)
        ).apply(i,(type,rate,ticks) -> new SparkFlow(rate,ticks)));
        @Override public ResourceLocation id() { return ID; }
        @Override public Set<ResourceLocation> capabilityIds() { return ManaRequirement.TYPE.capabilityIds(); }
        @Override public MapCodec<SparkFlow> codec() { return codec; }
        @Override public SparkFlow copy(SparkFlow value) { return value; }
        @Override public RequirementHandler<SparkFlow> handler() { return Pay.INSTANCE; }
    }

    private enum Pay implements RequirementHandler<SparkFlow> {
        INSTANCE;
        @Override public RequirementExecutionPolicy execution(SparkFlow value) { return value.execution(); }
        @Override public RequirementPlan plan(SparkFlow value, List<MachineCapability> ports, PlanningContext ctx) {
            return ManaRequirement.TYPE.handler().plan(ManaRequirement.input(value.rate),ports,ctx);
        }
        @Override public List<ResourceWakeup> resourceWakeups(SparkFlow value) {
            return ManaRequirement.TYPE.handler().resourceWakeups(ManaRequirement.input(value.rate));
        }
    }
}
