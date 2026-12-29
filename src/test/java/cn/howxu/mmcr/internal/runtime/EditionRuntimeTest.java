package cn.howxu.mmcr.internal.runtime;

import cn.howxu.mmcr.MMCR;
import cn.howxu.mmcr.api.machine.FactoryThreadSpec;
import cn.howxu.mmcr.api.machine.definition.RecipeBehavior;
import cn.howxu.mmcr.api.recipe.ActiveMachineRecipe;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.RecipeRegistry;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.internal.event.LevelTickFireEvents;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import cn.howxu.mmcr.test.ConfigTestSupport;
import cn.howxu.mmcr.test.RecipeTestMachine;
import cn.howxu.mmcr.test.RuntimeTestFixtures;
import cn.howxu.mmcr.test.ServerThreadTestScope;
import cn.howxu.mmcr.test.TestBootstrap;
import dev.mmcrextra.api.factory.FactoryRules;
import dev.mmcrextra.api.processing.ParallelLimits;
import dev.mmcrextra.api.processing.SettlementHook;
import dev.mmcrextra.api.processing.SettlementRules;
import dev.mmcrextra.factory.IntegratedControllers;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static cn.howxu.mmcr.test.RecipeTestMachine.item;
import static org.assertj.core.api.Assertions.assertThat;

class EditionRuntimeTest {
    private ServerThreadTestScope thread;
    private ServerLevel level;

    @BeforeAll static void bootstrap() throws Exception {
        TestBootstrap.bootstrap();
        TestBootstrap.bootstrapCapabilities();
        ConfigTestSupport.ensureServerConfigLoaded();
    }

    @BeforeEach void setup() throws Exception { thread = ServerThreadTestScope.open(); }

    @AfterEach void cleanup() throws Exception {
        try {
            if (level != null) LevelTickFireEvents.onLevelUnload(new LevelEvent.Unload(level));
            RecipeRegistry.clearForTesting();
        } finally {
            thread.close();
        }
    }

    private static MachineRecipe recipe(ResourceLocation id, ResourceLocation pool) {
        return MachineRecipe.fromCanonical(id, pool, 100, List.of(item(Items.IRON_INGOT)),
                List.of(), List.of(), 0, 4, false, true, false, Set.of());
    }

    private static List<Boolean> submit(MachineControllerBlockEntity owner, MachineRecipe recipe) {
        var receipts = new ArrayList<Boolean>();
        owner.submitRecipeCandidate(RuntimeTestFixtures.materialMatch(owner, recipe), receipts::add);
        return receipts;
    }

    @Test void named_lanes_reconcile_after_shrink_growth_and_native_nbt_restore() {
        var pool = MMCR.id("edition_named");
        var first = recipe(pool.withSuffix("_one"), pool);
        var second = recipe(pool.withSuffix("_two"), pool);
        if (!FactoryRules.registered(pool)) {
            FactoryRules.machine(pool).fallbackThreads(List.of(new FactoryThreadSpec("one", List.of(first.id())),
                    new FactoryThreadSpec("two", List.of(second.id())))).register();
        }
        var owner = RuntimeTestFixtures.formedFactory(pool, 3, 1, RuntimeTestFixtures.itemInput(BlockPos.ZERO.east()));
        level = (ServerLevel) owner.getLevel();
        RecipeRegistry.replaceDynamic(Map.of(first.id(), first, second.id(), second));
        var machine = owner.currentStructureSnapshot().machine();
        var factory = RuntimeTestFixtures.controllerRuntime(owner).factoryRuntime();
        factory.setLaneLimit(3);
        factory.syncCoreLanes(owner, machine, owner.recipesForMachine());
        assertNamed(factory);
        factory.setLaneLimit(1);
        assertThat(factory.laneCount()).isOne();
        factory.setLaneLimit(3);
        factory.syncCoreLanesIfNeeded(owner, machine, owner.recipesForMachine());
        assertNamed(factory);
        var saved = new CompoundTag();
        factory.save(saved, level.registryAccess());
        factory.load(saved, owner, level.registryAccess());
        assertNamed(factory);
        assertThat(FactoryRules.threads(pool, List.of(new FactoryThreadSpec("native", List.of(first.id())))))
                .extracting(FactoryThreadSpec::name).containsExactly("native");
    }

    private static void assertNamed(FactoryRuntime factory) {
        assertThat(factory.threadSnapshots()).filteredOn(FactoryRuntime.ThreadSnapshot::coreThread)
                .extracting(FactoryRuntime.ThreadSnapshot::laneId).containsExactly("core-one", "core-two");
    }

    @Test void request_quote_and_shared_window_only_narrow_the_physical_budget() {
        var pool = MMCR.id("edition_budget");
        var first = recipe(pool.withSuffix("_first"), pool);
        var second = recipe(pool.withSuffix("_second"), pool);
        var third = recipe(pool.withSuffix("_third"), pool);
        var input = RuntimeTestFixtures.itemInput(BlockPos.ZERO.east());
        var owner = RuntimeTestFixtures.formedFactory(pool, 3, 4, input);
        level = (ServerLevel) owner.getLevel();
        owner.componentRuntime().mmcrExtra$bindFactory(IntegratedControllers.Mode.SHARED, owner);
        var budget = owner.recipeRuntime();
        var key = FactoryRules.machineId(owner);
        ParallelLimits.onRequest(key, first.id(), (host, max) -> Long.MAX_VALUE);
        ParallelLimits.onQuote(key, first.id(), (host, snapshot, max) -> 2);
        ParallelLimits.onQuote(key, first.id(), (host, snapshot, max) -> Long.MAX_VALUE);
        input.itemHandler().setContents(0, new ItemStack(Items.IRON_INGOT), 12);
        assertThat(budget.mmcrExtra$room()).isEqualTo(4);
        long prior = budget.mmcrExtra$exchangeLimit(3);
        try {
            assertThat(submit(owner, first)).containsExactly(true);
        } finally {
            budget.mmcrExtra$exchangeLimit(prior);
        }
        assertThat(input.itemHandler().amount(0)).isEqualTo(10);
        assertThat(budget.mmcrExtra$room()).isEqualTo(2);
        assertThat(submit(owner, second)).containsExactly(true);
        assertThat(input.itemHandler().amount(0)).isEqualTo(8);
        assertThat(budget.mmcrExtra$room()).isZero();
        assertThat(budget.freeSlots()).isZero();
        assertThat(submit(owner, third)).containsExactly(false);
        assertThat(input.itemHandler().amount(0)).isEqualTo(8);
        var active = RuntimeTestFixtures.controllerRuntime(owner).factoryRuntime().activeRuntimes();
        assertThat(active).hasSize(2).allSatisfy(lane -> assertThat(lane.mmcrExtra$claim()).isEqualTo(2));
        active.getFirst().invalidate();
        assertThat(budget.mmcrExtra$room()).isEqualTo(2);
    }

    @Test void an_unsettled_terminal_order_can_be_saved_and_rebound_without_paying_or_delivering_twice() {
        var cell = RecipeTestMachine.form("edition_settlement", 0, RecipeBehavior.defaults());
        level = cell.level();
        var owner = cell.owner();
        var recipe = MachineRecipe.fromCanonical(MMCR.id("edition_settle_once"), owner.currentRecipePoolId(), 1,
                List.of(item(Items.IRON_INGOT), MachineRequirement.itemOutput(new ItemStack(Items.GOLD_NUGGET))),
                List.of(), List.of(), 0, 1, false, false, false, Set.of());
        RecipeRegistry.replaceDynamic(Map.of(recipe.id(), recipe));
        var key = FactoryRules.machineId(owner);
        if (SettlementRules.find(key, recipe.id()) == null) SettlementRules.register(key, recipe.id(), new Receipt());
        var receipt = (Receipt) SettlementRules.find(key, recipe.id());
        receipt.payments = receipt.plans = receipt.closed = receipt.settlements = 0;
        cell.stock(Items.IRON_INGOT, 1);
        assertThat(submit(owner, recipe)).containsExactly(true);
        var lane = RuntimeTestFixtures.craftingRuntime(owner);
        for (int i = 0; i < 2; i++) {
            RuntimeTestFixtures.beginLevelTick(level, true);
            RuntimeTestFixtures.endLevelTick(level);
        }
        assertThat(lane.finishPending()).isTrue();
        assertThat(lane.ledger().state().outputPaid()).isTrue();
        assertThat(cell.output().itemHandler().amount(0)).isOne();
        assertThat(cell.input().itemHandler().amount(0)).isZero();
        var saved = new CompoundTag();
        lane.save(saved, level.registryAccess());
        assertThat(saved.getBoolean("active")).isTrue();
        lane.invalidate();
        lane.load(saved, owner.resourceDomain(), level.registryAccess());
        lane.rebindCurrentVersions();
        assertThat(lane.ledger().state().outputPaid()).isTrue();
        assertThat(lane.activeRecipe().getDataCompound().getInt("edition_price")).isEqualTo(7);
        lane.finish();
        lane.finish();
        assertThat(lane.active()).isFalse();
        assertThat(receipt.payments).isOne();
        assertThat(receipt.plans).isOne();
        assertThat(receipt.closed).isOne();
        assertThat(receipt.settlements).isEqualTo(2);
        assertThat(cell.output().itemHandler().amount(0)).isOne();
        assertThat(cell.input().itemHandler().amount(0)).isZero();
    }

    private static final class Receipt implements SettlementHook {
        int payments, plans, closed, settlements;

        @Override public void paid(CraftingRuntime lane, ActiveMachineRecipe order) {
            payments++;
            order.getDataCompound().putInt("edition_price", 7);
        }

        @Override public Delivery beforeOutput(CraftingRuntime lane, ActiveMachineRecipe order) {
            plans++;
            return new Delivery(Action.PROCEED, null, () -> closed++);
        }

        @Override public boolean settle(CraftingRuntime lane, ActiveMachineRecipe order, BooleanSupplier current) {
            assertThat(lane.ledger().state().outputPaid()).isTrue();
            assertThat(current.getAsBoolean()).isTrue();
            return ++settlements > 1;
        }
    }
}
