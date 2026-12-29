package dev.eotp.core.integration.refiner;

import cn.howxu.mmcr.api.capability.MachineCapability;
import cn.howxu.mmcr.api.capability.plan.*;
import cn.howxu.mmcr.api.capability.status.BuiltinFailureReasons;
import cn.howxu.mmcr.api.capability.status.ExecutionStatus;
import cn.howxu.mmcr.api.compat.ars_nouveau.SourceViewFacet;
import cn.howxu.mmcr.api.recipe.modifier.RecipeModifier;
import cn.howxu.mmcr.api.recipe.requirement.*;
import cn.howxu.mmcr.compat.ars_nouveau.ArsSourceIds;
import cn.howxu.mmcr.api.capability.facet.TransferFacet;
import cn.howxu.mmcr.internal.tile.IOPortBlockEntity;
import cn.howxu.mmcr.internal.recipe.InputValidationOperation;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.eotp.core.compat.aurora.*;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import java.util.*;

public record RefinerRequirement(Kind kind, Optional<BlockPos> origin) implements MachineRequirement {
    public static final int STEAM_COST = 10;

    public enum Kind implements RequirementType<RefinerRequirement> {
        STEAM("hymn_steam_fuel"), GATE("hymn_fuel_condition"), BLUE_BOUNCE("blue_aercloud_bounce"),
        COKE_GATE("aether_coke_fuel_condition");
        private final ResourceLocation id;
        private final MapCodec<RefinerRequirement> codec;
        Kind(String name) {
            id = ResourceLocation.fromNamespaceAndPath("eotp_core",name);
            codec = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("type").forGetter(r -> r.kind().id().toString()),
                BlockPos.CODEC.optionalFieldOf("controller").forGetter(RefinerRequirement::origin)
            ).apply(i,(ignored,pos) -> new RefinerRequirement(this,pos)));
        }
        public ResourceLocation id() { return id; }
        public Set<ResourceLocation> capabilityIds() { return this != STEAM ? FluidRequirement.TYPE.capabilityIds() : Set.of(ArsSourceIds.SOURCE); }
        public MapCodec<RefinerRequirement> codec() { return codec; }
        public RequirementHandler<RefinerRequirement> handler() { return Handler.INSTANCE; }
        public RefinerRequirement copy(RefinerRequirement r) { return r; }
    }

    private enum Handler implements RequirementHandler<RefinerRequirement> {
        INSTANCE;

        @Override public RequirementPlan plan(RefinerRequirement value, List<MachineCapability> ports, PlanningContext c) {
            return value.plan(ports, c);
        }

        @Override public CapabilityResult checkStart(RefinerRequirement value, List<MachineCapability> ports, PlanningContext c) {
            if (value.kind == Kind.STEAM) return CapabilityResult.successful();
            // The native preflight runs before any fluid can be consumed, including on pattern starts.
            var matching = cn.howxu.mmcr.internal.recipe.RequirementPlanner.matchingCapabilities(value, ports);
            var planned = value.plan(matching, c);
            if (planned.failure() != null) return CapabilityResult.failure(planned.failure());
            return c.requestedParallelism() <= planned.maxParallelism()
                    ? CapabilityResult.successful() : CapabilityResult.failure(value.missing(c));
        }
    }

    public Kind type() { return kind; }
    public RecipeModifier.IOType io() { return RecipeModifier.IOType.INPUT; }

    private boolean permits(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof MachineControllerBlockEntity controller)) return false;
        return switch (kind) {
            case BLUE_BOUNCE -> level instanceof ServerLevel server && AercloudThreads.ID.equals(controller.machineId())
                    && dev.eotp.core.integration.resonance.SourceResonance.recentlyBounced(server, pos);
            case COKE_GATE -> AetherCokeOven.fueled(controller);
            case GATE -> HymnRefiner.fueled(controller);
            case STEAM -> false; // Real steam is paid through reserve(), never through this gate.
        };
    }

    private boolean permits(IOPortBlockEntity port) {
        var level = port.getLevel();
        if (level == null || port.isRemoved()) return false;
        var hosts = port.linkedControllerPositions();
        if (origin.isPresent()) return hosts.contains(origin.get()) && permits(level, origin.get());
        for (var pos : hosts) if (permits(level, pos)) return true;
        return false;
    }

    private RequirementPlan gate(List<MachineCapability> caps, PlanningContext c) {
        // A bound gate has one controller regardless of the number of its matched ports.
        // Only reuse a negative result in this plan. Preflight and commit check it again.
        Level rejected = null;
        var bound = origin.orElse(null);
        for (var cap : caps) {
            var transfer = cap.facet(TransferFacet.class).orElse(null);
            if (transfer == null) continue;
            var level = transfer.level();
            if (level == null || level == rejected) continue;
            var pos = transfer.position();
            if (pos == null || !level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof IOPortBlockEntity port)
                    || port.isRemoved() || port.getLevel() == null) continue;
            if (bound != null) {
                if (!port.linkedControllerPositions().contains(bound)) continue;
                if (!permits(port.getLevel(), bound)) {
                    rejected = port.getLevel();
                    continue;
                }
            } else if (!permits(port)) continue;
            return RequirementHandlerSupport.deferredPlan(c, 1, (count, reservations) ->
                    new RequirementPlan.OperationPlan(List.of(new InputValidationOperation(
                            () -> permits(port) ? CapabilityResult.successful() : CapabilityResult.failure(missing(c)))), null));
        }
        return new RequirementPlan(c.requirementIndex(), 0, List.of(), missing(c));
    }

    private ExecutionStatus missing(PlanningContext c) {
        return RequirementHandlerSupport.blocked(this,c,BuiltinFailureReasons.MISSING_INPUT,
            Map.of("resource",kind.id().toString()));
    }

    private RequirementPlan plan(List<MachineCapability> caps,PlanningContext c) {
        if (kind != Kind.STEAM) return gate(caps, c);
        for (var cap:caps) {
            var facet=cap.facet(SourceViewFacet.class).orElse(null);
            if (!(facet instanceof RefinerPort view)) continue;
            var store=view.eotp$sourceStore();
            if (store==null) continue;
            if (store.kind()!=SpecialSource.STEAM || c.reservations().nativeAmount(store,0,store.specialAmount())<STEAM_COST) continue;
            return RequirementHandlerSupport.deferredPlan(c,1,
                (n,res) -> reserve(store,c,res,true),
                RequirementHandlerSupport.reservationFactory((n,res) -> reserve(store,c,res,false)));
        }
        return new RequirementPlan(c.requirementIndex(),0,List.of(),missing(c));
    }

    private RequirementPlan.OperationPlan reserve(PortContents store,PlanningContext c,PlanningReservations res,boolean commit) {
        if (store.kind()!=SpecialSource.STEAM || !res.reserveNativeExtract(store,0,SpecialSource.STEAM,
                store.kind(),store.specialAmount(),STEAM_COST))
            return new RequirementPlan.OperationPlan(List.of(),missing(c));
        if (!commit) return new RequirementPlan.OperationPlan(List.of(),null);
        NativeCapabilityOperation debit=new NativeCapabilityOperation() {
            private boolean paid;
            public CapabilityResult commit() {
                if (paid) return CapabilityResult.successful();
                if (store.extract(SpecialSource.STEAM,STEAM_COST,true)!=STEAM_COST) return CapabilityResult.failure(missing(c));
                paid=store.extract(SpecialSource.STEAM,STEAM_COST,false)==STEAM_COST;
                return paid ? CapabilityResult.successful() : CapabilityResult.failure(missing(c));
            }
        };
        return new RequirementPlan.OperationPlan(List.of(debit),null);
    }

    @Override public RequirementExecutionPolicy execution() {
        // The gate and the bounce are live conditions. Only the steam module pays material up front.
        return kind == Kind.STEAM ? RequirementExecutionPolicy.START_MATERIAL : RequirementExecutionPolicy.PREFLIGHT_INPUT;
    }
    @Override public long batchAmount(int duration) { return kind == Kind.STEAM ? STEAM_COST : 0L; }
    @Override public float consumptionProbability() { return kind == Kind.STEAM ? 1F : Float.NaN; }
}
