package dev.eotp.core.integration.excavator;

import dev.eotp.core.integration.excavator.base.VeinReceipts;
import blusunrize.immersiveengineering.api.excavator.ExcavatorHandler;
import blusunrize.immersiveengineering.api.excavator.MineralMix;
import blusunrize.immersiveengineering.api.excavator.MineralVein;
import cn.howxu.mmcr.api.machine.definition.RecipeStartContext;
import cn.howxu.mmcr.api.recipe.ActiveMachineRecipe;
import cn.howxu.mmcr.api.recipe.MachineRecipeBuilder;
import cn.howxu.mmcr.internal.registration.MachineRecipeConverter;
import dev.mmcrextra.api.processing.SettlementHook.Action;
import cn.howxu.mmcr.api.recipe.requirement.RequirementHandlerRegistry;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.world.item.crafting.RecipeType;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class VeinExcavatorSettlementTest {
    @BeforeAll @SuppressWarnings("deprecation") static void boot() {
        net.minecraft.SharedConstants.tryDetectVersion();
        if (net.neoforged.fml.loading.LoadingModList.get() == null)
            net.neoforged.fml.loading.LoadingModList.of(List.of(),List.of(),List.of(),List.of(),Map.of());
        if (net.neoforged.fml.ModList.get() == null) net.neoforged.fml.ModList.of(List.of(),List.of());
        net.minecraft.server.Bootstrap.bootStrap();
        var types = (MappedRegistry<RecipeType<?>>) BuiltInRegistries.RECIPE_TYPE;
        var id = ResourceLocation.parse("immersiveengineering:mineral_mix");
        if (!types.containsKey(id)) {
            types.unfreeze();
            try { Registry.register(types, id, new RecipeType<MineralMix>() {}); }
            finally { types.freeze(); }
        }
        RequirementHandlerRegistry.registerBuiltIns();
    }

    private static final class LastVein extends MineralVein {
        boolean beforeWrite, afterWrite;
        LastVein(int x) { super(new ColumnPos(x, 0), ResourceLocation.parse("test:last_ore"), 20); }
        @Override public void deplete() {
            if (beforeWrite) return;
            if (!isDepleted()) setDepletion(getDepletion() + 1);
            if (afterWrite) throw new IllegalStateException("IE save listener failed after depletion");
        }
    }

    private static VeinExcavator.Bucket bucket(LastVein vein) {
        return new VeinExcavator.Bucket(vein, new MineralMix(List.of(), List.of(), 1, 0f,
                List.of(), Blocks.STONE), BlockPos.ZERO, 17);
    }

    private static ActiveMachineRecipe order(List<ItemStack> planned, int paid) {
        var spec = MachineRecipeBuilder.recipe(VeinExcavator.RECIPE).recipePool(VeinExcavator.MACHINE)
                .duration(45).inputEnergy(4096).parallelized(true).build();
        var recipe = MachineRecipeConverter.toRecipe(spec, Map.of(), Map.of()).withId(spec.id());
        var ctx = new RecipeStartContext(recipe, 8, 8);
        VeinExcavator.prepare(ctx, planned, 45, 4096);
        var active = new ActiveMachineRecipe(recipe, 8, ctx.snapshot());
        active.setParallelism(paid);
        active.setInputConsumptionPlan(new ActiveMachineRecipe.InputConsumptionPlan(
                Collections.nCopies(active.effectiveRequirements().size(), 0)));
        active.beginFinishCommit();
        return active;
    }

    private static ActiveMachineRecipe reload(ActiveMachineRecipe active) {
        var regs = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var tag = new CompoundTag();
        active.serialize(tag, regs);
        var loaded = ActiveMachineRecipe.from(tag, regs);
        assertNotNull(loaded);
        return loaded;
    }

    @Test void onlyOneExcavatorCanClaimTheFinalShareAndBlockedPlansReleaseIt() {
        int previous = ExcavatorHandler.mineralVeinYield;
        try {
            ExcavatorHandler.mineralVeinYield = 1;
            var vein = new LastVein(1);
            var picks = List.of(bucket(vein));
            var first = order(List.of(new ItemStack(Items.IRON_ORE)), 1);
            var second = order(List.of(new ItemStack(Items.GOLD_ORE)), 1);
            var amounts = VeinExcavator.frozen(first, 1);
            assertNotNull(amounts);
            try (var a = VeinExcavator.claim(picks, amounts)) {
                assertEquals(Action.PROCEED, a.action());
                assertEquals(Action.RETRY, VeinExcavator.claim(picks, amounts).action());
                assertEquals(0, vein.getDepletion());
                // A full output bus ends this attempt without committing anything.
            }
            try (var b = VeinExcavator.claim(picks, amounts)) {
                assertEquals(Action.PROCEED, b.action());
                assertTrue(VeinExcavator.debitOnce(second, picks));
            }
            assertNotEquals(Action.PROCEED, VeinExcavator.claim(picks, amounts).action());
            assertFalse(VeinExcavator.debitOnce(first, picks));
            assertFalse(VeinExcavator.debitOnce(reload(second), picks));
            assertEquals(1, vein.getDepletion());
        } finally { ExcavatorHandler.mineralVeinYield = previous; }
    }

    @Test void failureBeforeAndAfterNativeDebitResumesOnlyUnpaidBuckets() {
        int previous = ExcavatorHandler.mineralVeinYield;
        try {
            ExcavatorHandler.mineralVeinYield = 1;
            var a = new LastVein(11);
            var b = new LastVein(12);
            var order = order(List.of(ItemStack.EMPTY, ItemStack.EMPTY), 2);
            var both = List.of(bucket(a), bucket(b));
            a.beforeWrite = true;
            assertFalse(VeinExcavator.debitOnce(order, both));
            assertEquals(0, a.getDepletion());
            assertEquals(0, b.getDepletion());
            a.beforeWrite = false;
            a.afterWrite = true;
            assertThrows(IllegalStateException.class, () -> VeinExcavator.debitOnce(order, both));
            assertEquals(1, a.getDepletion());
            assertEquals(0, b.getDepletion());
            var restored = reload(order);
            assertFalse(VeinExcavator.debitOnce(restored, both));
            assertTrue(VeinExcavator.debitOnce(restored, List.of(bucket(b))));
            assertEquals(1, a.getDepletion());
            assertEquals(1, b.getDepletion());
            assertFalse(VeinExcavator.debitOnce(reload(restored), List.of()));
        } finally { ExcavatorHandler.mineralVeinYield = previous; }
    }

    @Test void nativeSnapshotAndEmptyBucketMaskPreserveOnlyThePaidPrefix() {
        var drops = List.of(ItemStack.EMPTY, new ItemStack(Items.IRON_ORE, 2), ItemStack.EMPTY,
                new ItemStack(Items.GOLD_ORE), new ItemStack(Items.COPPER_ORE, 3));
        int mask = VeinExcavator.nonEmpty(drops);
        for (int count = 1; count <= drops.size(); count++) {
            var saved = reload(order(drops, count));
            assertArrayEquals(VeinExcavator.totals(saved, drops.subList(0, count)).amounts(),
                    VeinExcavator.frozen(saved, mask).amounts());
            assertNull(VeinExcavator.frozen(saved, -1));
            assertNull(VeinExcavator.frozen(saved, mask ^ 1));
        }
    }

    private static CompoundTag controller(List<VeinExcavator.Bucket> picks) {
        var controller = new CompoundTag();
        controller.put(VeinExcavator.TICKET, VeinExcavator.saveBatch(picks,
                ResourceLocation.parse("minecraft:overworld"), BlockPos.ZERO));
        return controller;
    }

    @Test void failedPostOutputDebitSurvivesRestartAndBlocksOnlyTheOwedShare() {
        int previous = ExcavatorHandler.mineralVeinYield;
        try {
            ExcavatorHandler.mineralVeinYield = 1;
            for (boolean partial : List.of(false, true)) {
                var a = new LastVein(71);
                var b = new LastVein(72);
                var picks = partial ? List.of(bucket(a), bucket(b)) : List.of(bucket(b));
                var first = order(Collections.nCopies(picks.size(), new ItemStack(Items.IRON_ORE)), picks.size());
                var controller = controller(picks);
                var before = new VeinReceipts();
                var ticket = FiniteDigs.bind(controller, first.getDataCompound(), 12, picks.size(), before);
                assertNotNull(ticket);
                var output = VeinExcavator.frozen(first, partial ? 3 : 1);
                try (var attempt = VeinExcavator.claim(picks, output)) {
                    assertEquals(Action.PROCEED, attempt.action());
                    assertTrue(before.isEmpty());
                    if (partial) {
                        a.afterWrite = true;
                        assertThrows(IllegalStateException.class, () -> VeinExcavator.debitOnce(first, picks));
                    } else {
                        b.beforeWrite = true;
                        assertFalse(VeinExcavator.debitOnce(first, picks));
                        b.beforeWrite = false;
                    }
                    FiniteDigs.record(before, 12, ticket, picks.size(), first.getDataCompound());
                }
                var book = VeinReceipts.read(before.write());
                var last = List.of(bucket(b));
                assertFalse(FiniteDigs.available(book, last));
                assertTrue(FiniteDigs.available(new VeinReceipts(), last));
                assertTrue(FiniteDigs.available(book, List.of(bucket(new LastVein(73)))));
                assertEquals(1, book.reserved(FiniteDigs.key(b)));
                assertEquals(0, book.reserved(FiniteDigs.key(a)));
                assertEquals(0, b.getDepletion());
                // The two copies and completed-prefix marker were lost. Only the native order ID survived.
                var restored = reload(first);
                var data = restored.getDataCompound();
                data.remove(VeinExcavator.TICKET);
                data.remove(VeinExcavator.DEBITED);
                controller.remove(VeinExcavator.TICKET);
                assertNull(FiniteDigs.bind(controller, data, 13, picks.size(), book));
                assertNull(FiniteDigs.bind(controller, data, 12, picks.size(), null));
                assertEquals(ticket, FiniteDigs.bind(controller, data, 12, picks.size(), book));
                assertEquals(partial ? 1 : 0, data.getInt(VeinExcavator.DEBITED));
                assertTrue(VeinExcavator.debitOnce(restored, last));
                FiniteDigs.record(book, 12, ticket, picks.size(), data);
                assertTrue(book.isEmpty());
                assertFalse(FiniteDigs.available(book, last));
                assertFalse(VeinExcavator.debitOnce(reload(restored), last));
                assertEquals(partial ? 1 : 0, a.getDepletion());
                assertEquals(1, b.getDepletion());
            }
        } finally { ExcavatorHandler.mineralVeinYield = previous; }
    }

    @Test void reservationsArePerShareAndSurviveSeveralControllers() {
        int previous = ExcavatorHandler.mineralVeinYield;
        try {
            ExcavatorHandler.mineralVeinYield = 4;
            var vein = new LastVein(74);
            var key = FiniteDigs.key(vein);
            var two = List.of(bucket(vein), bucket(vein));
            var book = new VeinReceipts();
            var a = FiniteDigs.bind(controller(two), new CompoundTag(), 50, 2, book);
            var b = FiniteDigs.bind(controller(two), new CompoundTag(), 51, 2, book);
            assertNotNull(a);
            assertNotNull(b);
            assertNotEquals(a, b);
            book.remember(50, a, 2, 0);
            book.remember(50, a, 2, 0);
            assertEquals(2, book.reserved(key));
            assertTrue(FiniteDigs.available(book, two));
            assertFalse(FiniteDigs.available(book, Collections.nCopies(3, bucket(vein))));
            book.remember(51, b, 2, 0);
            assertEquals(4, book.reserved(key));
            assertFalse(FiniteDigs.available(book, List.of(bucket(vein))));
            var loaded = VeinReceipts.read(book.write());
            loaded.reconcile(key, ignored -> false, debt -> fail("unloaded owner must not expire"));
            assertEquals(4, loaded.reserved(key));
            vein.beforeWrite = true;
            loaded.reconcile(key, ignored -> true, debt -> FiniteDigs.collect(loaded, debt, List.of(vein, vein)));
            assertEquals(4, loaded.reserved(key));
            vein.beforeWrite = false;
            loaded.reconcile(key, ignored -> true, debt -> {
                loaded.reconcile(key, nested -> nested.id().equals(debt.id()), ignored -> fail("reentrant debit"));
                FiniteDigs.collect(loaded, debt, List.of(vein, vein));
            });
            assertEquals(4, vein.getDepletion());
            assertEquals(0, loaded.reserved(key));
            assertTrue(loaded.isEmpty());
            loaded.reconcile(key, ignored -> true, ignored -> fail("already collected"));
        } finally { ExcavatorHandler.mineralVeinYield = previous; }
    }

    @Test void legacyTicketPinsOnceAndRecoversEitherCopyWithoutChangingAnotherOrder() {
        var picks = List.of(bucket(new LastVein(75)));
        var controller = controller(picks);
        var nativeOrder = new CompoundTag();
        var ticket = FiniteDigs.bind(controller, nativeOrder, 60, 1, null);
        assertNotNull(ticket);
        controller.remove(VeinExcavator.TICKET);
        assertEquals(ticket, FiniteDigs.bind(controller, nativeOrder, 60, 1, null));
        nativeOrder.remove(VeinExcavator.TICKET);
        assertEquals(ticket, FiniteDigs.bind(controller, nativeOrder, 60, 1, null));
        var replacement = controller(picks);
        var second = FiniteDigs.bind(replacement, new CompoundTag(), 60, 1, null);
        assertNotNull(second);
        assertNull(FiniteDigs.bind(replacement, nativeOrder, 60, 1, null));
        assertEquals(second, replacement.getCompound(VeinExcavator.TICKET));
    }

    @Test void movingALiveReceiptCannotChargeAgainAfterAnOrphanSettlement() {
        int previous = ExcavatorHandler.mineralVeinYield;
        try {
            ExcavatorHandler.mineralVeinYield = 8;
            var vein = new LastVein(78);
            var key = FiniteDigs.key(vein);
            var first = controller(List.of(bucket(vein)));
            var order = new CompoundTag();
            var book = new VeinReceipts();
            var ticket = FiniteDigs.bind(first, order, 55L, 1, book);
            assertNotNull(ticket);
            assertEquals(0, order.getInt(VeinExcavator.DEBITED));
            FiniteDigs.record(book, 55L, ticket, 1, order);
            var carried = order.copy();
            var loaded = VeinReceipts.read(book.write());
            assertEquals(ticket, FiniteDigs.bind(first.copy(), order, 55L, 1, loaded));
            assertEquals(0, order.getInt(VeinExcavator.DEBITED));
            loaded.reconcile(key, ignored -> true, debt -> FiniteDigs.collect(loaded, debt, List.of(vein)));
            assertTrue(loaded.isEmpty());
            assertEquals(1, vein.getDepletion());
            assertEquals(ticket, FiniteDigs.bind(first.copy(), carried, 55L, 1, null));
            assertEquals(1, carried.getInt(VeinExcavator.DEBITED));
            assertTrue(VeinExcavator.debit(carried, 1, List.<MineralVein>of(), v -> v));
            assertEquals(1, vein.getDepletion());
            var other = order.copy();
            other.putUUID(VeinReceipts.TRANSACTION, java.util.UUID.randomUUID());
            assertNull(FiniteDigs.bind(first.copy(), other, 55L, 1, null));
        } finally {
            ExcavatorHandler.mineralVeinYield = previous;
        }
    }

    @Test void abandonedPartialChargeAndOwnerRetryCannotBeCollectedTogether() {
        int previous = ExcavatorHandler.mineralVeinYield;
        try {
            ExcavatorHandler.mineralVeinYield = 3;
            var vein = new LastVein(77);
            var key = FiniteDigs.key(vein);
            var picks = List.of(bucket(vein), bucket(vein));
            var controller = controller(picks);
            var order = new CompoundTag();
            var ticket = FiniteDigs.bind(controller, order, 78, 2, null);
            assertNotNull(ticket);
            assertTrue(FiniteDigs.sameDimension(controller, order, "minecraft:overworld"));
            assertFalse(FiniteDigs.sameDimension(new CompoundTag(), order, "minecraft:the_nether"));
            var id = ticket.getUUID(VeinReceipts.TRANSACTION);
            var first = new VeinReceipts();
            first.remember(78, ticket, 2, 0);
            assertTrue(first.enter(id));
            first.reconcile(key, ignored -> true, debt -> fail("owner callback holds this ID"));
            first.leave(id);
            vein.afterWrite = true;
            assertThrows(IllegalStateException.class, () -> first.reconcile(key, ignored -> true,
                    debt -> FiniteDigs.collect(first, debt, List.of(vein, vein))));
            assertEquals(1, first.reserved(key));
            assertEquals(1, vein.getDepletion());
            var restored = VeinReceipts.read(first.write());
            assertEquals(1, restored.get(id).completed());
            vein.afterWrite = false;
            restored.reconcile(key, ignored -> true, debt -> FiniteDigs.collect(restored, debt, List.of(vein)));
            assertEquals(2, vein.getDepletion());
            assertTrue(restored.isEmpty());
            assertEquals(1, first.reserved(key));
            assertTrue(FiniteDigs.available(restored, List.of(bucket(vein))));
        } finally { ExcavatorHandler.mineralVeinYield = previous; }
    }

    @Test void paidReceiptNeedsTheOriginalVeinButNotItsReloadedMix() {
        var first = new LastVein(1);
        var second = new LastVein(2);
        var ticket = controller(List.of(bucket(first), bucket(second), bucket(first)))
                .getCompound(VeinExcavator.TICKET);
        var missing = List.<MineralVein>of(first);
        assertTrue(FiniteDigs.matchReceipt(ticket, 0, 3, missing).isEmpty());
        assertEquals(List.of(first), FiniteDigs.matchReceipt(ticket, 2, 3, missing));
        assertEquals(List.of(first, second, first), FiniteDigs.matchReceipt(ticket, 0, 3,
                List.of(second, new LastVein(3), first)));
        assertTrue(FiniteDigs.matchReceipt(ticket, 0, 3, List.of(first, second, new LastVein(2))).isEmpty());
        ticket.putLong("probe", new BlockPos(100, 0, 100).asLong());
        assertTrue(FiniteDigs.matchReceipt(ticket, 0, 3, List.of(first, second)).isEmpty());
        assertEquals(0, first.getDepletion() + second.getDepletion());
    }
}
