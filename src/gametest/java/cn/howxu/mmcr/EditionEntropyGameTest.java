package cn.howxu.mmcr;

import appeng.api.stacks.KeyCounter;
import cn.howxu.mmcr.api.compat.appliedenergistics2.BulkPatternProvider;
import cn.howxu.mmcr.api.machine.BlockPredicate;
import cn.howxu.mmcr.api.recipe.ParallelTier;
import cn.howxu.mmcr.api.recipe.RecipeRegistry;
import cn.howxu.mmcr.publicapi.runtime.MachineLaneSnapshot;
import cn.howxu.mmcr.publicapi.runtime.MachineRuntime;
import cn.howxu.mmcr.registry.ModBlocks;
import dev.mmcrextra.MissionContent;
import dev.mmcrextra.api.enchant.IndustrialEnchanting;
import dev.mmcrextra.api.enchant.StatRange;
import dev.mmcrextra.api.enchant.StatRequirements;
import dev.mmcrextra.factory.IntegratedControllers;
import dev.mmcrextra.integration.CorePortEntity;
import dev.mmcrextra.integration.CorePortKind;
import dev.mmcrextra.integration.apotheosis.ApotheosisRequirement;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** Loaded only in fixtures with both AE2 and Apothic Enchanting. Uses the shipped provider data. */
final class EditionEntropyGameTest {
    private static final ResourceLocation ENTROPY = ResourceLocation.parse("eotp_core:entropy");
    private static final BlockPos PROBE = new BlockPos(1, 1, 0);
    private static final BlockPos POSITIVE = new BlockPos(2, 1, 0);
    private static final BlockPos NEGATIVE = new BlockPos(2, 1, 1);
    private static final StatRequirements REQUIRED = new StatRequirements(Map.of(ENTROPY, new StatRange(4.5D, 5.5D)));

    private EditionEntropyGameTest() {}

    private static boolean reads(CorePortEntity sensor, double value) {
        var reading = sensor.enchanting.sample();
        return reading.supports(ENTROPY) && reading.value(ENTROPY) == value;
    }

    private static void amethyst(GameTestHelper helper, NativePatternCpuFixture f, boolean present) {
        helper.setBlock(NEGATIVE, (present ? Blocks.AMETHYST_BLOCK : Blocks.STONE).defaultBlockState());
        f.controller.requestImmediateStructureCheck();
    }

    private static KeyCounter[] offer(NativePatternCpuFixture f, int amount) {
        var request = new KeyCounter();
        request.add(f.input, amount);
        return new KeyCounter[]{request};
    }

    static void changedAfterQuote(GameTestHelper helper) {
        var block = MissionContent.PORT_BLOCKS.get(CorePortKind.ENTROPY_SENSOR).get();
        helper.setBlock(PROBE, block.defaultBlockState());
        helper.setBlock(POSITIVE, Blocks.OBSIDIAN.defaultBlockState());
        helper.setBlock(NEGATIVE, Blocks.AMETHYST_BLOCK.defaultBlockState());
        var f = new NativePatternCpuFixture(helper, "edition_entropy", false, 1, 1, ParallelTier.NORMAL, false,
                ModBlocks.BLOCKS.get("ae2_me_pattern_interface").get(), 0, Map.of(
                PROBE, new BlockPredicate.OfBlock(block),
                POSITIVE, new BlockPredicate.OfBlock(Blocks.OBSIDIAN),
                NEGATIVE, new BlockPredicate.AnyOf(List.of(new BlockPredicate.OfBlock(Blocks.AMETHYST_BLOCK),
                        new BlockPredicate.OfBlock(Blocks.STONE)))), List.of(new ApotheosisRequirement(REQUIRED, List.of())));
        f.controller.componentRuntime().mmcrExtra$bindFactory(IntegratedControllers.Mode.SHARED, f.controller);
        CorePortEntity sensor = helper.getBlockEntity(PROBE);
        var provider = f.host.getLogic();
        var quote = BulkPatternProvider.find(provider).orElseThrow();
        var unit = offer(f, 1);
        var real = offer(f, 4);
        var encoded = provider.getPatternInv().getStackInSlot(0).copy();
        var paused = new MachineLaneSnapshot[1];
        f.ready().thenWaitUntil(() -> helper.assertTrue(reads(sensor, 5)
                        && quote.suggestPatternCopies(provider.getAvailablePatterns().getFirst(), unit, 4) == 4,
                        "+10 and -5 qualify all four copies without multiplying the non-consuming sensor"))
                .thenExecute(() -> {
                    var reading = sensor.enchanting.published();
                    var unsupported = new StatRequirements(Map.of(IndustrialEnchanting.ETERNA, new StatRange(0D, 0D)));
                    var exact = new StatRequirements(Map.of(ENTROPY, new StatRange(5D, 5D)));
                    helper.assertTrue(reading.values().keySet().equals(Set.of(ENTROPY)) && REQUIRED.matches(reading)
                            && exact.matches(reading) && !unsupported.matches(reading) && unit[0].get(f.input) == 1
                            && f.host.hostedPatterns().isEmpty(), "Unsupported native zero cannot satisfy an exact-zero requirement");
                    amethyst(helper, f, false);
                }).thenWaitUntil(() -> helper.assertTrue(reads(sensor, 10), "Same shape now has excessive entropy"))
                .thenExecute(() -> {
                    var pattern = provider.getAvailablePatterns().getFirst();
                    var hints = RecipeRegistry.getRecipe(f.recipeId).machineOutputs();
                    helper.assertTrue(f.controller.probeHostedPattern(f.host.getBlockPos(), hints, null, Set.of()) == null
                            && quote.suggestPatternCopies(pattern, unit, 4) == 0 && !provider.pushPattern(pattern, real)
                            && real[0].get(f.input) == 4 && f.host.hostedPatterns().isEmpty()
                            && f.controller.recipeRuntime().mmcrExtra$room() == 4,
                            "No-input probe, quote and real push all recheck the previous quote and leave the sender intact");
                    amethyst(helper, f, true);
                }).thenWaitUntil(() -> helper.assertTrue(reads(sensor, 5)
                        && quote.suggestPatternCopies(provider.getAvailablePatterns().getFirst(), unit, 4) == 4,
                        "Restoring the source restores admission"))
                .thenExecute(() -> {
                    helper.assertTrue(provider.pushPattern(provider.getAvailablePatterns().getFirst(), real)
                            && real[0].isEmpty() && !f.host.hostedPatterns().isEmpty(),
                            "A legal push enters native escrow before dispatch");
                    amethyst(helper, f, false);
                }).thenWaitUntil(() -> helper.assertTrue(reads(sensor, 10), "Correct over-limit reading at the dispatch fence"))
                .thenIdle(45).thenExecute(() -> {
                    helper.assertTrue(f.host.hostedPatterns().groups().size() == 1
                            && f.host.hostedPatterns().groups().getFirst().materials().get(f.input) == 4
                            && f.controller.recipeRuntime().mmcrExtra$room() == 4 && f.stored(f.output) == 0
                            && f.stored(f.input) == f.total, "Stale escrow cannot start, produce output or lose ownership");
                    amethyst(helper, f, true);
                }).thenWaitUntil(() -> helper.assertTrue(f.host.hostedPatterns().isEmpty()
                        && f.controller.recipeRuntime().mmcrExtra$room() == 0 && reads(sensor, 5),
                        "Only a fresh eligible environment pays the batch"))
                // PREFLIGHT_INPUT is a live non-material input, checked both before payment and each tick.
                .thenExecute(() -> amethyst(helper, f, false))
                .thenWaitUntil(() -> helper.assertTrue(reads(sensor, 10), "A running batch lost its environment"))
                .thenIdle(15).thenExecute(() -> paused[0] = paidAndPaused(helper, f, encoded))
                .thenIdle(60).thenExecute(() -> {
                    var still = paidAndPaused(helper, f, encoded);
                    helper.assertTrue(still.tick() == paused[0].tick() && still.laneId().equals(paused[0].laneId())
                                    && reads(sensor, 10), "Excess entropy must pause the paid lane without a restart");
                    MMCR.LOG.info("Edition entropy hold tick={} lanes={} budgetLeft=0 escrow=0 gold=0",
                            still.tick(), still.parallelism());
                    amethyst(helper, f, true);
                }).thenWaitUntil(() -> helper.assertTrue(reads(sensor, 5) && f.stored(f.output) == 4
                        && f.controller.recipeRuntime().mmcrExtra$room() == 4,
                        "The same four-copy order must recover after the source is restored"))
                .thenIdle(60).thenExecute(() -> {
                    intact(helper, f, encoded);
                    helper.assertTrue(real[0].isEmpty() && f.stored(f.output) == 4 && reads(sensor, 5)
                                    && f.controller.runtimeSnapshot().factory().activeLaneCount() == 0
                                    && f.controller.recipeRuntime().mmcrExtra$room() == 4,
                            "No second debit, refund, output or orphaned budget after recovery");
                    MMCR.LOG.info("Edition entropy recovered gold=4 budgetLeft=4 idleTicks=60");
                }).thenSucceed();
    }

    private static MachineLaneSnapshot paidAndPaused(GameTestHelper helper, NativePatternCpuFixture f, ItemStack encoded) {
        intact(helper, f, encoded);
        var lanes = MachineRuntime.query(helper.getLevel(), f.controller.getBlockPos()).orElseThrow().lanes()
                .stream().filter(lane -> lane.recipeId() != null).toList();
        helper.assertTrue(lanes.size() == 1 && f.recipeId.equals(lanes.getFirst().recipeId())
                        && lanes.getFirst().parallelism() == 4 && lanes.getFirst().tick() < lanes.getFirst().totalTick()
                        && f.controller.recipeRuntime().mmcrExtra$room() == 0 && f.stored(f.output) == 0,
                "The four paid copies stay on one active lane with all budget held and no gold: " + lanes);
        return lanes.getFirst();
    }

    private static void intact(GameTestHelper helper, NativePatternCpuFixture f, ItemStack encoded) {
        helper.assertTrue(f.stored(f.input) == f.total && f.host.hostedPatterns().isEmpty()
                        && f.host.getLogic().getReturnInv().isEmpty() && !encoded.isEmpty()
                        && ItemStack.matches(f.host.getLogic().getPatternInv().getStackInSlot(0), encoded),
                "Physical inventory, empty escrow, unmodified pattern and empty returns after payment");
    }
}
