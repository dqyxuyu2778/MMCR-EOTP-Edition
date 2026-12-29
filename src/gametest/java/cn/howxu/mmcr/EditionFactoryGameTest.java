package cn.howxu.mmcr;

import appeng.api.stacks.KeyCounter;
import appeng.api.config.LockCraftingMode;
import appeng.api.config.Settings;
import appeng.menu.locator.MenuLocators;
import cn.howxu.mmcr.compat.appliedenergistics2.loaded.menu.PatternInterfaceMenu;
import cn.howxu.mmcr.compat.appliedenergistics2.loaded.tile.PatternInterfaceBlockEntity;
import cn.howxu.mmcr.internal.menu.InputIsolationMenuState;
import dev.mmcrextra.pattern.ExtraPatternMenu;
import dev.mmcrextra.pattern.PatternExpansion;
import cn.howxu.mmcr.api.compat.appliedenergistics2.BulkPatternProvider;
import cn.howxu.mmcr.api.recipe.ActiveMachineRecipe;
import cn.howxu.mmcr.api.recipe.ParallelTier;
import cn.howxu.mmcr.api.recipe.RecipeRegistry;
import cn.howxu.mmcr.internal.block.MachineControllerBlock;
import cn.howxu.mmcr.internal.runtime.CraftingRuntime;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import dev.mmcrextra.api.processing.SettlementHook;
import dev.mmcrextra.api.processing.SettlementRules;
import dev.mmcrextra.factory.IntegratedControllers;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.gametest.framework.GameTestHelper;

/** Uses the native pattern interface, host, lane reservations and return inventory. Test source set only. */
final class EditionFactoryGameTest {
    private EditionFactoryGameTest() {}

    private static net.minecraft.world.level.block.Block expandedBlock() {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("mmcr_extra:pattern_interface_144")).orElseThrow();
    }

    private static KeyCounter[] iron(NativePatternCpuFixture f, long amount) {
        var inputs = new KeyCounter();
        inputs.add(f.input, amount);
        return new KeyCounter[]{inputs};
    }

    private static NativePatternCpuFixture shared(GameTestHelper helper, String name, boolean expanded) {
        var f = expanded ? new NativePatternCpuFixture(helper, name + "_expanded", false, 1, 1,
                ParallelTier.NORMAL, false, expandedBlock(), 143)
                : new NativePatternCpuFixture(helper, name, false, 1, 1, ParallelTier.NORMAL, false);
        // Scope the mode to this instance. Other upstream fixtures use the same test_cube registry key.
        f.controller.componentRuntime().mmcrExtra$bindFactory(IntegratedControllers.Mode.SHARED, f.controller);
        return f;
    }

    static void sharedOneRound(GameTestHelper helper, boolean expanded) {
        var f = shared(helper, "edition_one_round", expanded);
        long cap = ParallelTier.NORMAL.maxParallelism();
        var provider = f.host.getLogic();
        var quote = BulkPatternProvider.find(provider).orElseThrow();
        var unit = iron(f, 1);
        f.ready().thenWaitUntil(() -> helper.assertTrue(
                quote.suggestPatternCopies(provider.getAvailablePatterns().getFirst(), unit, 99) == cap,
                "Ready native host quotes one entire shared budget"))
                .thenExecute(() -> {
                    var first = iron(f, cap);
                    helper.assertTrue(provider.pushPattern(provider.getAvailablePatterns().getFirst(), first)
                            && first[0].isEmpty(), "The first real delivery changes owner");
                }).thenWaitUntil(() -> helper.assertTrue(f.controller.runtimeSnapshot().factory().activeLaneCount() == 1
                        && f.host.hostedPatterns().isEmpty() && f.controller.recipeRuntime().mmcrExtra$room() == 0,
                        "A paid four-copy job occupies all parallelism and no unpaid materials"))
                .thenExecute(() -> {
                    var pattern = provider.getAvailablePatterns().getFirst();
                    var hints = RecipeRegistry.getRecipe(f.recipeId).machineOutputs();
                    var probe = f.controller.previewHostedPattern(f.host.getBlockPos(), hints, null, Set.of(), f.recipeId);
                    helper.assertTrue(probe != null && !probe.laneAvailable() && probe.laneLimit() == cap
                            && f.controller.probeHostedPattern(f.host.getBlockPos(), hints, null, Set.of()) == null
                            && f.controller.recipeRuntime().freeSlots() == 0, "Busy preview grants no dispatch permission");
                    helper.assertTrue(quote.suggestPatternCopies(pattern, unit, 99) == cap
                            && quote.suggestPatternCopies(pattern, unit, 99) == cap
                            && unit[0].get(f.input) == 1 && f.host.hostedPatterns().isEmpty(),
                            "Read-only quote permits a single round without paying or reserving anything");
                    var oversized = iron(f, cap + 1);
                    helper.assertTrue(!provider.pushPattern(pattern, oversized)
                            && oversized[0].get(f.input) == cap + 1 && f.host.hostedPatterns().isEmpty(),
                            "Compressed over-delivery stays with the sender");
                    var next = iron(f, cap);
                    helper.assertTrue(provider.pushPattern(pattern, next) && next[0].isEmpty()
                            && f.host.hostedPatterns().group(pattern.getDefinition()).materials().get(f.input) == cap,
                            "Only the next round is entrusted to the native host");
                    helper.assertTrue(quote.suggestPatternCopies(pattern, unit, 99) == 0
                            && !provider.pushPattern(pattern, unit) && unit[0].get(f.input) == 1
                            && f.controller.recipeRuntime().mmcrExtra$room() == 0,
                            "Another copy cannot enter escrow or borrow the occupied budget");
                }).thenWaitUntil(() -> helper.assertTrue(f.stored(f.output) == 2 * cap && f.stored(f.input) == f.total
                        && f.host.hostedPatterns().isEmpty() && f.host.getLogic().getReturnInv().isEmpty()
                        && f.controller.recipeRuntime().mmcrExtra$room() == cap,
                        "Both jobs deliver once and release the complete budget")).thenSucceed();
    }

    static void lockedCpu(GameTestHelper helper, boolean expanded, boolean cancel) {
        var name = cancel ? "edition_cancel_expanded" : "edition_cpu_expanded";
        var f = expanded ? new NativePatternCpuFixture(helper, name, false, 1, 2,
                ParallelTier.NORMAL, true, expandedBlock(), 143)
                : new NativePatternCpuFixture(helper, "edition_cpu", false, 1, 2, ParallelTier.NORMAL);
        f.controller.componentRuntime().mmcrExtra$bindFactory(IntegratedControllers.Mode.SHARED, f.controller);
        f.host.getLogic().getConfigManager().putSetting(Settings.LOCK_CRAFTING_MODE, LockCraftingMode.LOCK_UNTIL_RESULT);
        f.calculate().thenExecute(() -> {
            f.submit();
            f.cpu().setJobSuspended(false);
        }).thenWaitUntil(() -> helper.assertTrue(f.host.getLogic().getCraftingLockedReason() == LockCraftingMode.LOCK_UNTIL_RESULT
                        && f.controller.runtimeSnapshot().factory().activeLaneCount() == 1
                        && f.host.hostedPatterns().isEmpty() && f.provider.accepted == 1,
                        "The first job has paid and the result lock is still active"))
                .thenIdle(2).thenExecute(() -> {
                    var request = iron(f, 1);
                    var provider = f.host.getLogic();
                    helper.assertTrue(!provider.pushPattern(provider.getAvailablePatterns().getFirst(), request)
                            && request[0].get(f.input) == 1 && f.host.hostedPatterns().isEmpty()
                            && f.cpu().getStored(f.input) == 1 && f.cpu().getWaitingFor(f.output) == 1,
                            "With this lock the second input is still on the real CPU, not prefetched");
                    if (cancel) f.cpu().cancel();
                }).thenWaitUntil(() -> {
                    if (cancel) {
                        helper.assertTrue(!f.cpu().hasJob() && f.cpu().getStored(f.input) == 0
                                && f.provider.accepted == 1 && f.stored(f.input) == 1 && f.stored(f.output) == 1
                                && f.host.hostedPatterns().isEmpty() && f.host.getLogic().getReturnInv().isEmpty()
                                && f.controller.recipeRuntime().mmcrExtra$room() == 4,
                                "One unissued input is returned, the single accepted job completes independently");
                    } else {
                        f.assertSettled(2);
                    }
                    helper.assertTrue(f.host.getLogic().getCraftingLockedReason() == LockCraftingMode.NONE,
                            "The returning product unlocks the original provider");
                }).thenSucceed();
    }

    static void safeDismantle(GameTestHelper helper, boolean expanded) {
        var f = shared(helper, "edition_safe_break", expanded);
        var player = AE2PatternInterfaceGameTest.makePlayerWithConnection(helper);
        f.ready().thenExecute(() -> {
            var pos = f.host.getBlockPos();
            player.setPos(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
            f.host.openMenu(player, MenuLocators.forBlockEntity(f.host));
            var menu = (PatternInterfaceMenu) player.containerMenu;
            var provider = f.host.getLogic();
            var pattern = provider.getAvailablePatterns().getFirst();
            var input = iron(f, 4);
            helper.assertTrue(provider.pushPattern(pattern, input) && input[0].isEmpty() && menu.hasHostedMaterials(),
                    "The player can see the outstanding delivery before any payment");
            f.storage.insertionLimit = f.total;
            helper.assertTrue(menu.clickMenuButton(player, PatternInterfaceMenu.REFUND_HOSTED)
                            && !f.host.hostedPatterns().canAccept(pattern.getDefinition())
                            && f.host.hostedPatterns().group(pattern.getDefinition()).materials().get(f.input) == 4
                            && f.stored(f.input) == f.total, "The native menu retires but cannot insert into a full network");
            player.closeContainer();
            helper.assertTrue(!menu.clickMenuButton(player, PatternInterfaceMenu.REFUND_HOSTED),
                    "An old menu cannot manipulate outstanding materials");
            f.disconnectHost();
        }).thenWaitUntil(() -> helper.assertTrue(!f.host.hostedOnline(), "Host went offline before any refund"))
                .thenExecute(() -> {
                    f.host.requestGroupHostedRefund();
                    helper.assertTrue(f.stored(f.input) == f.total && f.host.hostedPatterns().groups().size() == 1
                            && f.host.hostedPatterns().groups().getFirst().materials().get(f.input) == 4,
                            "Offline refund is retained by the original host");
                    f.storage.insertionLimit = f.total + 2;
                    f.reconnectHost();
                }).thenWaitUntil(() -> helper.assertTrue(f.host.hostedOnline() && f.stored(f.input) == f.total + 2
                        && f.host.hostedPatterns().groups().size() == 1
                        && f.host.hostedPatterns().groups().getFirst().materials().get(f.input) == 2,
                        "Reconnection inserts only the accepted part"))
                .thenIdle(45).thenExecute(() -> {
                    helper.assertTrue(f.controller.runtimeSnapshot().factory().activeLaneCount() == 0
                            && f.stored(f.input) == f.total + 2 && f.stored(f.output) == 0
                            && f.host.hostedPatterns().groups().getFirst().materials().get(f.input) == 2,
                            "An unpaid retired group never starts or duplicates during capacity retries");
                    f.storage.insertionLimit = Long.MAX_VALUE;
                }).thenWaitUntil(() -> helper.assertTrue(!f.host.hasGroupHostedMaterials()
                        && f.stored(f.input) == f.total + 4 && f.host.getLogic().getReturnInv().isEmpty(),
                        "All four unpaid inputs have returned before dismantling"))
                .thenExecute(() -> {
                    helper.setBlock(NativePatternCpuFixture.PORT, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                    f.host.dropContents();
                    helper.assertTrue(f.stored(f.input) == f.total + 4 && f.stored(f.output) == 0
                            && f.host.hostedPatterns().isEmpty(), "A repeated removal path cannot refund a second time");
                }).thenSucceed();
    }

    static void dismantleSuper(GameTestHelper helper) {
        var f = shared(helper, "edition_dismantle", true);
        f.ready().thenExecute(() -> {
            var request = iron(f, 4);
            var provider = f.host.getLogic();
            helper.assertTrue(provider.pushPattern(provider.getAvailablePatterns().getFirst(), request)
                    && request[0].isEmpty() && !f.host.hostedPatterns().isEmpty()
                    && f.controller.runtimeSnapshot().factory().activeLaneCount() == 0,
                    "The interface still owns the whole unpaid delivery");
            helper.setBlock(NativePatternCpuFixture.PORT, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            f.host.dropContents();
            helper.assertTrue(f.stored(f.input) == f.total + 4 && f.host.hostedPatterns().isEmpty()
                    && f.stored(f.output) == 0, "Online dismantle returns all unpaid material to an accepting network once");
        }).thenIdle(45).thenExecute(() -> helper.assertTrue(f.stored(f.input) == f.total + 4 && f.stored(f.output) == 0,
                "A detached interface cannot replay an old delivery or a pending refund")).thenSucceed();
    }

    private static PatternInterfaceMenu openSuper(GameTestHelper helper, NativePatternCpuFixture f, ServerPlayer player) {
        var pos = f.host.getBlockPos();
        player.setPos(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
        f.host.openMenu(player, MenuLocators.forBlockEntity(f.host));
        var menu = (PatternInterfaceMenu) player.containerMenu;
        var pages = menu.pages();
        boolean extended = net.neoforged.fml.ModList.get().isLoaded("extendedae");
        helper.assertTrue(menu.getType() == PatternExpansion.MENU.get() && pages != null && pages.page() == 0
                && pages.patterns().size() == 144 && pages.pages() == (extended ? 4 : 16)
                && pages.pageSize() == (extended ? 36 : 9), "Opening a super host uses the installed native profile");
        return menu;
    }

    private static void selectPage(GameTestHelper helper, PatternInterfaceMenu menu, ServerPlayer player, int page) {
        var pages = menu.pages();
        helper.assertTrue(menu.clickMenuButton(player, ExtraPatternMenu.PAGE + page) && pages.page() == page,
                "The live menu accepts an in-range page");
        for (int i = 0; i < pages.patterns().size(); i++) {
            helper.assertTrue(pages.patterns().get(i).isActive() == (i / pages.pageSize() == page),
                    "Only the selected page can be edited");
        }
    }

    static void superPagesAndReload(GameTestHelper helper) {
        var f = shared(helper, "edition_pages", true);
        var player = AE2PatternInterfaceGameTest.makePlayerWithConnection(helper);
        f.ready().thenExecute(() -> {
            var menu = openSuper(helper, f, player);
            var pages = menu.pages();
            var patterns = pages.patterns();
            for (int i = 0; i < pages.pages(); i++) selectPage(helper, menu, player, i);
            helper.assertTrue(!menu.clickMenuButton(player, ExtraPatternMenu.PAGE + pages.pages())
                            && !pages.setPage(-1) && pages.page() == pages.pages() - 1,
                    "An invalid button does not change the active page");
            var encoded = patterns.getLast().remove(1);
            helper.assertTrue(!encoded.isEmpty() && !patterns.getLast().hasItem(), "Take the last encoded pattern");
            selectPage(helper, menu, player, 0);
            patterns.getFirst().set(encoded);
            player.closeContainer();
            helper.assertTrue(!menu.clickMenuButton(player, ExtraPatternMenu.PAGE + 1)
                            && !menu.clickMenuButton(player, PatternInterfaceMenu.REFUND_HOSTED),
                    "Closed menus cannot flip pages or refund escrow");
            var reopened = openSuper(helper, f, player);
            helper.assertTrue(ItemStack.matches(encoded, reopened.pages().patterns().getFirst().getItem())
                    && !reopened.pages().patterns().getLast().hasItem(), "The move survived a real menu round trip");
            var moved = reopened.pages().patterns().getFirst().remove(1);
            selectPage(helper, reopened, player, reopened.pages().pages() - 1);
            reopened.pages().patterns().getLast().set(moved);
            helper.assertTrue(reopened.inputIsolation().supported()
                    && reopened.clickMenuButton(player, InputIsolationMenuState.ENABLE)
                    && f.host.isInputIsolated() && reopened.clickMenuButton(player, InputIsolationMenuState.DISABLE)
                    && !f.host.isInputIsolated(), "Super slots preserve ordinary input isolation controls");
            player.closeContainer();
            f.host.getLogic().updatePatterns();
        }).thenWaitUntil(() -> helper.assertTrue(f.host.getLogic().getAvailablePatterns().size() == 1,
                        "Only the pattern in slot 144 remains"))
                .thenExecute(() -> {
                    var input = iron(f, 4);
                    var provider = f.host.getLogic();
                    helper.assertTrue(provider.pushPattern(provider.getAvailablePatterns().getFirst(), input) && input[0].isEmpty(),
                            "A job from the last page leaves the sender");
                }).thenWaitUntil(() -> helper.assertTrue(f.host.hostedPatterns().isEmpty()
                            && f.controller.recipeRuntime().mmcrExtra$room() == 0, "First order was paid"))
                .thenExecute(() -> {
                    var input = iron(f, 4);
                    var provider = f.host.getLogic();
                    helper.assertTrue(provider.pushPattern(provider.getAvailablePatterns().getFirst(), input) && input[0].isEmpty(),
                            "One unpaid batch is saved with the host");
                    reload(helper, f, true);
                }).thenWaitUntil(() -> helper.assertTrue(f.host.getMainNode().getNode() != null && !f.host.hostedOnline()
                            && f.returnAmount(f.output) == 4 && f.host.hostedPatterns().groups().size() == 1
                            && f.host.hostedPatterns().groups().getFirst().materials().get(f.input) == 4,
                            "An offline return cannot run or refund the next batch"))
                .thenExecute(() -> {
                    var inventory = f.host.getLogic().getPatternInv();
                    helper.assertTrue(!inventory.getStackInSlot(143).isEmpty() && inventory.getStackInSlot(0).isEmpty(),
                            "Slot 144 and the empty first slot survive native BE unload/load");
                    f.reconnectHost();
                }).thenWaitUntil(() -> helper.assertTrue(f.stored(f.output) == 8 && f.stored(f.input) == f.total
                        && f.host.hostedPatterns().isEmpty() && f.host.getLogic().getReturnInv().isEmpty()
                        && f.controller.recipeRuntime().mmcrExtra$room() == 4,
                        "Four paid and four prefetched jobs deliver exactly once after reconnect")).thenSucceed();
    }

    static void refundNextRound(GameTestHelper helper, boolean expanded) {
        var f = shared(helper, "edition_refund", expanded);
        long cap = ParallelTier.NORMAL.maxParallelism();
        var provider = f.host.getLogic();
        f.ready().thenExecute(() -> {
            var first = iron(f, cap);
            helper.assertTrue(provider.pushPattern(provider.getAvailablePatterns().getFirst(), first) && first[0].isEmpty(),
                    "The first delivery leaves the sender");
        }).thenWaitUntil(() -> helper.assertTrue(f.controller.runtimeSnapshot().factory().activeLaneCount() == 1
                        && f.controller.recipeRuntime().mmcrExtra$room() == 0 && f.host.hostedPatterns().isEmpty(),
                        "First round paid before the next delivery"))
                .thenExecute(() -> {
                    var pattern = provider.getAvailablePatterns().getFirst();
                    var next = iron(f, cap);
                    helper.assertTrue(provider.pushPattern(pattern, next) && next[0].isEmpty(),
                            "The host owns the complete next round");
                    f.storage.insertionLimit = f.total + 2;
                    f.host.markLocalHostedRefund();
                    f.host.tryLocalHostedRefund();
                    f.host.tryLocalHostedRefund();
                    var rest = f.host.hostedPatterns().group(pattern.getDefinition());
                    helper.assertTrue(f.stored(f.input) == f.total + 2 && rest != null
                            && rest.materials().get(f.input) == cap - 2 && !f.host.hostedPatterns().canAccept(pattern.getDefinition()),
                            "Refund retry cannot duplicate the accepted half or start the refund-only remainder");
                    f.storage.insertionLimit = Long.MAX_VALUE;
                    f.host.tryLocalHostedRefund();
                    f.host.tryLocalHostedRefund();
                }).thenWaitUntil(() -> helper.assertTrue(f.stored(f.input) == f.total + cap && f.stored(f.output) == cap
                        && f.host.hostedPatterns().isEmpty() && provider.getReturnInv().isEmpty()
                        && f.controller.recipeRuntime().mmcrExtra$room() == cap,
                        "Four paid plus four refunded, no outstanding or duplicated materials")).thenSucceed();
    }

    static void reloadExternalReceipt(GameTestHelper helper) {
        var f = shared(helper, "edition_terminal", false);
        var key = ((MachineControllerBlock) f.controller.getBlockState().getBlock()).machineId();
        if (SettlementRules.find(key, f.recipeId) == null) SettlementRules.register(key, f.recipeId, new Receipt());
        var receipt = (Receipt) SettlementRules.find(key, f.recipeId);
        receipt.reset();
        f.ready().thenExecute(() -> {
            var batch = iron(f, 1);
            helper.assertTrue(f.host.getLogic().pushPattern(f.host.getLogic().getAvailablePatterns().getFirst(), batch)
                    && batch[0].isEmpty(), "Host accepts one external job");
        }).thenWaitUntil(() -> helper.assertTrue(receipt.attempts > 0 && receipt.commits == 0
                        && f.stored(f.output) == 1 && f.host.hostedPatterns().isEmpty()
                        && f.controller.recipeRuntime().mmcrExtra$room() == ParallelTier.NORMAL.maxParallelism() - 1,
                        "Unsettled output has already returned but the paid lane stays occupied"))
                .thenExecute(() -> {
                    helper.assertTrue(receipt.payments == 1 && receipt.claims == 1 && receipt.releases == 1,
                            "A failed side effect releases the claim and keeps the single native payment");
                    reload(helper, f, false);
                    receipt.allow = true;
                }).thenWaitUntil(() -> helper.assertTrue(receipt.commits == 1 && receipt.attempts >= 2
                        && f.stored(f.output) == 1 && f.stored(f.input) == f.total
                        && f.controller.runtimeSnapshot().factory().activeLaneCount() == 0
                        && f.controller.recipeRuntime().mmcrExtra$room() == ParallelTier.NORMAL.maxParallelism(),
                        "A restored terminal order retries only its outstanding side effect"))
                .thenExecute(() -> helper.assertTrue(receipt.payments == 1 && receipt.claims == 1 && receipt.releases == 1
                        && receipt.valid, "No second input payment, output plan or stale settlement")).thenSucceed();
    }

    private static void reload(GameTestHelper helper, NativePatternCpuFixture f, boolean reloadHost) {
        var access = helper.getLevel().registryAccess();
        var previous = f.controller;
        var saved = previous.saveWithFullMetadata(access);
        var host = f.host;
        var savedHost = reloadHost ? host.saveWithFullMetadata(access) : null;
        previous.onChunkUnloaded();
        if (reloadHost) {
            host.onChunkUnloaded();
            helper.getLevel().removeBlockEntity(host.getBlockPos());
        }
        var pos = previous.getBlockPos();
        helper.getLevel().removeBlockEntity(pos);
        f.controller = (MachineControllerBlockEntity) previous.getType().create(pos, previous.getBlockState());
        f.controller.setLevel(helper.getLevel());
        f.controller.componentRuntime().mmcrExtra$bindFactory(IntegratedControllers.Mode.SHARED, f.controller);
        f.controller.setMachine(f.machine);
        if (reloadHost) {
            f.host = (PatternInterfaceBlockEntity) host.getType().create(host.getBlockPos(), host.getBlockState());
            f.host.setLevel(helper.getLevel());
            f.host.loadWithComponents(savedHost, access);
            helper.getLevel().setBlockEntity(f.host);
        }
        f.controller.loadWithComponents(saved, access);
        helper.getLevel().setBlockEntity(f.controller);
        f.controller.setStructureCheckIntervalForTesting(1);
        f.controller.requestImmediateStructureCheck();
    }

    // No game object is stored in the test route, including between reruns.
    private static final class Receipt implements SettlementHook {
        int payments, claims, releases, attempts, commits;
        boolean allow, valid;

        void reset() {
            payments = claims = releases = attempts = commits = 0;
            allow = false;
            valid = true;
        }

        @Override public void paid(CraftingRuntime lane, ActiveMachineRecipe order) {
            payments++;
            order.getDataCompound().putInt("edition_test_price", 7);
        }

        @Override public Delivery beforeOutput(CraftingRuntime lane, ActiveMachineRecipe order) {
            claims++;
            return new Delivery(Action.PROCEED, null, () -> releases++);
        }

        @Override public boolean settle(CraftingRuntime lane, ActiveMachineRecipe order, BooleanSupplier current) {
            attempts++;
            valid &= current.getAsBoolean() && lane.ledger().state().outputPaid()
                    && order.getDataCompound().getInt("edition_test_price") == 7;
            if (!allow) return false;
            commits++;
            return true;
        }
    }
}
