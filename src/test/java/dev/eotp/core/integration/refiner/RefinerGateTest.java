package dev.eotp.core.integration.refiner;

import cn.howxu.mmcr.api.capability.plan.PlanningContext;
import cn.howxu.mmcr.api.capability.status.BuiltinFailureReasons;
import cn.howxu.mmcr.api.recipe.requirement.RequirementExecutionPolicy;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RefinerGateTest {
    @org.junit.jupiter.api.BeforeAll
    @SuppressWarnings("deprecation")
    static void boot() {
        net.minecraft.SharedConstants.tryDetectVersion();
        if (net.neoforged.fml.loading.LoadingModList.get() == null)
            net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), java.util.Map.of());
        if (net.neoforged.fml.ModList.get() == null) net.neoforged.fml.ModList.of(List.of(), List.of());
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void anyBoundOrUnboundReadOnlyGateNeedsItsOwnPort() {
        for (var kind : List.of(RefinerRequirement.Kind.GATE, RefinerRequirement.Kind.COKE_GATE,
                RefinerRequirement.Kind.BLUE_BOUNCE)) {
            for (var origin : List.of(Optional.<BlockPos>empty(), Optional.of(BlockPos.ZERO))) {
                var requirement = new RefinerRequirement(kind, origin);
                assertSame(RequirementExecutionPolicy.PREFLIGHT_INPUT, requirement.execution());
                assertEquals(0, requirement.batchAmount(100));
                var ctx = new PlanningContext(1, 2);
                assertFalse(kind.handler().checkStart(requirement, List.of(), ctx).success());
                var plan = kind.handler().plan(requirement, List.of(), ctx);
                assertEquals(2, plan.requirementIndex());
                assertEquals(0, plan.maxParallelism());
                assertSame(BuiltinFailureReasons.MISSING_INPUT, plan.failure().reason());
                assertTrue(plan.operations().isEmpty());
            }
        }
    }

    @Test void steamRequiresRealPaymentAfterPreflight() {
        var kind = RefinerRequirement.Kind.STEAM;
        var requirement = new RefinerRequirement(kind, Optional.empty());
        assertSame(RequirementExecutionPolicy.START_MATERIAL, requirement.execution());
        assertEquals(10, requirement.batchAmount(20));
        var ctx = new PlanningContext(1, 0);
        assertTrue(kind.handler().checkStart(requirement, List.of(), ctx).success());
        var plan = kind.handler().plan(requirement, List.of(), ctx);
        assertEquals(0, plan.maxParallelism());
        assertSame(BuiltinFailureReasons.MISSING_INPUT, plan.failure().reason());
        assertTrue(plan.operations().isEmpty());
    }
}
