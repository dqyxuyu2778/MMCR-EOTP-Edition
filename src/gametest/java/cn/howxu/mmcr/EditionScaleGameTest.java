package cn.howxu.mmcr;

import cn.howxu.mmcr.api.machine.BlockArray;
import cn.howxu.mmcr.api.machine.BlockPredicate;
import cn.howxu.mmcr.api.machine.DynamicMachine;
import cn.howxu.mmcr.api.machine.MachineControllerSpec;
import cn.howxu.mmcr.api.machine.MachineRegistry;
import cn.howxu.mmcr.api.machine.PortRequirementSpec;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.RecipeRegistry;
import cn.howxu.mmcr.api.recipe.modifier.RecipeModifier;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.internal.block.MachineControllerBlock;
import cn.howxu.mmcr.internal.tile.ItemInputBusBlockEntity;
import cn.howxu.mmcr.internal.tile.ItemOutputBusBlockEntity;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import cn.howxu.mmcr.registry.ModBlocks;
import dev.mmcrextra.factory.IntegratedControllers;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;

/** Counts real controller work for a bounded batch, with no simulated clock or recipe-thread shortcuts. */
final class EditionScaleGameTest {
    private static final int MACHINES = 32;
    private static final List<Item> INPUTS = List.of(Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.REDSTONE);
    private static final int BUDGET = 4;

    private EditionScaleGameTest() {}

    private record Cell(MachineControllerBlockEntity controller, ItemInputBusBlockEntity input,
                        ItemOutputBusBlockEntity output) {}

    private static List<Cell> setup(GameTestHelper helper, String pool, int duration) {
        var id = MMCR.id(pool);
        var inputBlock = ModBlocks.BLOCKS.get("item_input_bus").get();
        var outputBlock = ModBlocks.BLOCKS.get("item_output_bus").get();
        var machine = new DynamicMachine(id, "block.mmcr.test_cube", new BlockArray(Map.of(
                BlockPos.ZERO.east(), new BlockPredicate.OfBlock(inputBlock),
                BlockPos.ZERO.west(), new BlockPredicate.OfBlock(outputBlock))),
                MachineControllerSpec.defaultsFor(id), PortRequirementSpec.none(), List.of(), Map.of(),
                BUDGET, true, true, INPUTS.size());
        if (!MachineRegistry.containsStatic(id)) MachineRegistry.register(machine);
        for (int i = 0; i < INPUTS.size(); i++) {
            var recipeId = id.withSuffix("_" + i);
            if (RecipeRegistry.containsStatic(recipeId)) continue;
            var input = new ItemRequirement(RecipeModifier.IOType.INPUT, Ingredient.of(INPUTS.get(i)), 1, ItemStack.EMPTY);
            RecipeRegistry.registerStatic(MachineRecipe.fromCanonical(recipeId, id, duration,
                    List.of(input, MachineRequirement.itemOutput(new ItemStack(Items.GOLD_NUGGET))), List.of(), List.of(),
                    0, INPUTS.size(), false, true, false, Set.of()));
        }
        var cells = new ArrayList<Cell>(MACHINES);
        for (int i = 0; i < MACHINES; i++) {
            var at = new BlockPos(2 + 4 * (i % 8), 2, 2 + 3 * (i / 8));
            helper.setBlock(at.east(), inputBlock.defaultBlockState());
            helper.setBlock(at.west(), outputBlock.defaultBlockState());
            helper.setBlock(at, ModBlocks.controllerFor(MMCR.id("test_cube")).get().defaultBlockState()
                    .setValue(MachineControllerBlock.FACING, Direction.SOUTH));
            MachineControllerBlockEntity controller = helper.getBlockEntity(at);
            controller.componentRuntime().mmcrExtra$bindFactory(IntegratedControllers.Mode.SHARED, controller);
            controller.setMachine(machine);
            controller.requestImmediateStructureCheck();
            cells.add(new Cell(controller, helper.getBlockEntity(at.east()), helper.getBlockEntity(at.west())));
        }
        return cells;
    }

    private static void assertFormed(GameTestHelper helper, List<Cell> cells) {
        for (var cell : cells) helper.assertTrue(cell.controller.currentStructureSnapshot().formed()
                && cell.controller.hasFactoryController() && cell.controller.getMaxParallelism() == BUDGET,
                "Every controller forms with its integrated scheduler and four shared copies");
    }

    private static void feed(List<Cell> cells, int amount) {
        for (var cell : cells) {
            for (int i = 0; i < INPUTS.size(); i++) {
                cell.input.itemHandler().setContents(i, new ItemStack(INPUTS.get(i)), amount);
            }
            cell.input.flushStorageChanges();
        }
    }

    private static void assertOccupied(GameTestHelper helper, List<Cell> cells) {
        for (var cell : cells) {
            var controller = cell.controller;
            helper.assertTrue(controller.runtimeSnapshot().factory().activeLaneCount() == INPUTS.size()
                    && controller.recipeRuntime().mmcrExtra$room() == 0 && controller.recipeRuntime().freeSlots() == 0,
                    "All 128 real jobs hold exactly one share each");
        }
    }

    private static void assertDelivered(GameTestHelper helper, List<Cell> cells, int batches) {
        for (var cell : cells) {
            var output = cell.output.itemHandler();
            long amount = 0;
            for (int slot = 0; slot < output.size(); slot++) {
                if (output.amount(slot) == 0) continue;
                helper.assertTrue(output.resource(slot).is(Items.GOLD_NUGGET), "No unrelated output remains");
                amount += output.amount(slot);
            }
            for (int i = 0; i < INPUTS.size(); i++) {
                helper.assertTrue(cell.input.itemHandler().amount(i) == 0, "No unpaid input remains");
            }
            helper.assertTrue(amount == INPUTS.size() * batches && cell.controller.recipeRuntime().mmcrExtra$room() == BUDGET
                            && cell.controller.runtimeSnapshot().factory().activeLaneCount() == 0,
                    "Each controller delivered the exact paid quantity and recovered its complete budget");
        }
    }

    static void sharedFactories(GameTestHelper helper) {
        var cells = setup(helper, "edition_scale_factory", 200);
        var sample = new Sample();
        helper.startSequence().thenWaitUntil(() -> assertFormed(helper, cells))
                .thenIdle(40).thenExecute(() -> sample.begin(helper, cells))
                .thenIdle(100).thenExecute(() -> {
                    sample.report(helper, cells, "idle");
                    feed(cells, 1);
                }).thenWaitUntil(() -> {
                    assertOccupied(helper, cells);
                    for (var cell : cells) {
                        for (int i = 0; i < INPUTS.size(); i++) {
                            helper.assertTrue(cell.input.itemHandler().amount(i) == 0, "Each physical input paid once");
                        }
                    }
                }).thenExecute(() -> {
                    // Fill after start. No early recipe rejection or manual change to a lane can satisfy this test.
                    for (var cell : cells) {
                        var output = cell.output.itemHandler();
                        for (int slot = 0; slot < output.size(); slot++) {
                            output.forceInsert(slot, new ItemStack(Items.COBBLESTONE), output.capacity(slot), false);
                        }
                        cell.output.flushStorageChanges();
                    }
                }).thenIdle(40).thenExecute(() -> sample.begin(helper, cells))
                .thenIdle(100).thenExecute(() -> {
                    sample.report(helper, cells, "processing");
                    assertOccupied(helper, cells);
                }).thenIdle(100).thenExecute(() -> {
                    assertOccupied(helper, cells);
                    sample.begin(helper, cells);
                }).thenIdle(100).thenExecute(() -> {
                    sample.report(helper, cells, "output_full");
                    assertOccupied(helper, cells);
                    for (var cell : cells) {
                        var output = cell.output.itemHandler();
                        for (int slot = 0; slot < output.size(); slot++) {
                            helper.assertTrue(output.resource(slot).is(Items.COBBLESTONE)
                                    && output.amount(slot) == output.capacity(slot), "Output block remained intact");
                            output.forceExtract(slot, output.amount(slot), false);
                        }
                        cell.output.flushStorageChanges();
                    }
                }).thenWaitUntil(() -> assertDelivered(helper, cells, 1))
                .thenIdle(30).thenExecute(() -> assertDelivered(helper, cells, 1)).thenSucceed();
    }

    static void sustained(GameTestHelper helper) {
        var cells = setup(helper, "edition_scale_sustained", 24);
        var sample = new Sample();
        helper.startSequence().thenWaitUntil(() -> assertFormed(helper, cells))
                .thenExecute(() -> feed(cells, 12))
                .thenWaitUntil(() -> assertOccupied(helper, cells))
                .thenIdle(40).thenExecute(() -> sample.begin(helper, cells))
                .thenIdle(100).thenExecute(() -> sample.report(helper, cells, "continuous"))
                .thenWaitUntil(() -> assertDelivered(helper, cells, 12))
                .thenIdle(30).thenExecute(() -> assertDelivered(helper, cells, 12))
                .thenExecute(() -> MMCR.LOG.info("Edition sustained machines={} input={} output={} excessOutputs=0",
                        MACHINES, MACHINES * INPUTS.size() * 12, MACHINES * INPUTS.size() * 12)).thenSucceed();
    }

    // Whole server tick samples, including the enclosing GameTest. Never modify the live ring or enable allocation tracking.
    private static final class Sample {
        private long startTick, startNanos, startBytes, collections, submissions, placements;

        private static long allocation() {
            return ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
                    && bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled()
                    ? bean.getThreadAllocatedBytes(Thread.currentThread().threadId()) : -1L;
        }

        void begin(GameTestHelper helper, List<Cell> cells) {
            collections = submissions = placements = 0;
            for (var cell : cells) {
                var runtime = cell.controller.recipeRuntime();
                collections -= runtime.collectionsForTesting();
                submissions -= runtime.submissionsForTesting();
                placements -= runtime.slotPlacementsForTesting();
            }
            startTick = helper.getLevel().getServer().getTickCount();
            startBytes = allocation();
            startNanos = System.nanoTime();
        }

        void report(GameTestHelper helper, List<Cell> cells, String stage) {
            long elapsed = System.nanoTime() - startNanos;
            long currentBytes = allocation();
            var server = helper.getLevel().getServer();
            var times = server.getTickTimesNanos().clone();
            Arrays.sort(times);
            int n = times.length;
            double medianMs = (times[(n - 1) / 2] + times[n / 2]) / 2_000_000D;
            double p95Ms = times[(int) Math.ceil(n * 0.95) - 1] / 1_000_000D;
            for (var cell : cells) {
                var runtime = cell.controller.recipeRuntime();
                collections += runtime.collectionsForTesting();
                submissions += runtime.submissionsForTesting();
                placements += runtime.slotPlacementsForTesting();
            }
            MMCR.LOG.info("Edition sample stage={} machines={} warmupTicks=40 elapsedTicks={} tickRing={} "
                            + "medianMspt={} p95Mspt={} serverThreadBytesPerSecond={} collections={} submissions={} placements={}",
                    stage, MACHINES, server.getTickCount() - startTick, n, medianMs, p95Ms,
                    startBytes < 0 || currentBytes < startBytes ? "unsupported"
                            : (long) ((currentBytes - startBytes) * 1_000_000_000D / Math.max(1, elapsed)),
                    collections, submissions, placements);
        }
    }
}
