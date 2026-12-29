package dev.eotp.edition.botanical;

import dev.eotp.core.botanical.AlfheimFrame;
import cn.howxu.mmcr.api.capability.MachineCapability;
import cn.howxu.mmcr.api.capability.plan.PlanningContext;
import cn.howxu.mmcr.api.capability.plan.PlanningReservations;
import cn.howxu.mmcr.api.machine.BlockRotator;
import cn.howxu.mmcr.api.machine.MachineAppearanceSpec;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.api.recipe.requirement.RequirementExecutionPolicy;
import cn.howxu.mmcr.api.recipe.requirement.RequirementHandlerRegistry;
import cn.howxu.mmcr.compat.botania.ManaPortCapability;
import cn.howxu.mmcr.compat.botania.ManaRequirement;
import cn.howxu.mmcr.compat.botania.ManaRequirementHandler;
import cn.howxu.mmcr.compat.botania.ManaStorage;
import cn.howxu.mmcr.util.IOType;
import com.mojang.serialization.JsonOps;
import dev.eotp.core.integration.mining.MinerCompletion;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import velrondevs.botania.api.state.enums.AlfheimPortalState;
import static org.junit.jupiter.api.Assertions.*;

final class MechanicalBotaniaTest {
    static final BlockPos ORIGIN = new BlockPos(447,65,-160);
    @BeforeAll static void init() {
        net.minecraft.SharedConstants.tryDetectVersion();
        if (net.neoforged.fml.loading.LoadingModList.get() == null)
            net.neoforged.fml.loading.LoadingModList.of(List.of(),List.of(),List.of(),List.of(),Map.of());
        if (net.neoforged.fml.ModList.get() == null)
            net.neoforged.fml.ModList.of(List.of(),List.of());
        net.minecraft.server.Bootstrap.bootStrap();
        if (RequirementHandlerRegistry.typeFor(ManaRequirement.TYPE.id()) == null)
            RequirementHandlerRegistry.register(ManaRequirement.TYPE);
        ManaRequirement.installHandler(new ManaRequirementHandler());
        SparkFlow.registerType();
        SparkFlow.registerType();
    }

    @Test void allFourBesideControllerBedLayoutsRotateAndRejectEverySingleMismatch() {
        assertEquals(4,BotanicalRoutes.BEDS.size());
        for (var front : Direction.Plane.HORIZONTAL) for (var bed : BotanicalRoutes.BEDS) {
            var center = BotanicalRoutes.center(ORIGIN,front,false);
            assertEquals(ORIGIN.offset(BlockRotator.rotateSouthTo(new BlockPos(0,0,-2),front)),center);
            var area = new HashMap<BlockPos,String>();
            for (int z=-1;z<=1;z++) for (int x=-1;x<=1;x++) area.put(center.offset(x,0,z),bed.at(x,z));
            assertEquals(bed.pool(), BotanicalRoutes.bedAt(area::get,center));
            for (var p : area.keySet()) {
                String old = area.put(p,"minecraft:air");
                assertNull(BotanicalRoutes.bedAt(area::get,center));
                area.put(p,null);
                assertNull(BotanicalRoutes.bedAt(area::get,center));
                area.put(p,old);
            }
        }
    }

    @Test void gateNeedsActualOpenCoreCorrectPlaneAndAllElevenMatchingParts() {
        assertEquals(11,AlfheimFrame.PARTS.size());
        for (var facing : Direction.Plane.HORIZONTAL) for (boolean haw : List.of(false,true)) {
            var center = BotanicalRoutes.center(ORIGIN,facing,true);
            assertEquals(ORIGIN.offset(BlockRotator.rotateSouthTo(new BlockPos(0,1,-1),facing)),center);
            var axis = BotanicalRoutes.axis(facing);
            var area = new HashMap<BlockPos,String>();
            for (var part : AlfheimFrame.PARTS)
                area.put(AlfheimFrame.offset(center,axis,part.x(),part.y(),0),haw ? "kubejs:crataegium_block" :
                        part.lit() ? "#botania:glimmering_livingwood_logs" : "#botania:livingwood_logs");
            assertEquals(11,area.size());
            assertNull(BotanicalRoutes.gateAt(area::get,center,facing,AlfheimPortalState.OFF,400,haw));
            assertNull(BotanicalRoutes.gateAt(area::get,center,facing,axis,60,haw));
            assertNull(BotanicalRoutes.gateAt(area::get,center,facing.getClockWise(),axis,61,haw));
            assertNull(BotanicalRoutes.gateAt(area::get,center.above(),facing,axis,61,haw));
            assertNull(BotanicalRoutes.gateAt(area::get,center,facing,axis,61,!haw));
            assertEquals(haw ? BotanicalRoutes.HAW : BotanicalRoutes.WOOD,
                    BotanicalRoutes.gateAt(area::get,center,facing,axis,61,haw));
            for (var p : area.keySet()) {
                var old = area.put(p,haw ? "#botania:livingwood_logs" : "kubejs:crataegium_block");
                assertNull(BotanicalRoutes.gateAt(area::get,center,facing,axis,62,haw));
                area.put(p,old);
            }
        }
    }

    @Test void onlyItemBusesReceiveTheCurrentGatewaySkin() {
        var nativeSource = MachineAppearanceSpec.defaults().formedPortTextureSource();
        for (var f : Direction.Plane.HORIZONTAL) for (int sign : new int[]{-1,1}) {
            var bus = ORIGIN.relative(f.getClockWise(),2*sign).above();
            var pool = ORIGIN.relative(f.getClockWise(),sign);
            for (var id : List.of(BotanicalRoutes.HAW,BotanicalRoutes.SUN,BotanicalRoutes.WOOD)) {
                var expected = id.equals(BotanicalRoutes.SUN) ? AlfheimFrame.SOLAR_BLOCK.toString() : id.equals(BotanicalRoutes.HAW) ? "kubejs:crataegium_block" : "botania:livingwood_log";
                assertEquals(expected, BotanicalRoutes.port(id,ORIGIN,bus,nativeSource).blockId().toString());
                assertSame(nativeSource,BotanicalRoutes.port(id,ORIGIN,pool,nativeSource));
                assertSame(nativeSource,BotanicalRoutes.port(id,ORIGIN,ORIGIN,nativeSource));
            }
            assertSame(nativeSource,BotanicalRoutes.port(null,ORIGIN,bus,nativeSource));
            assertSame(nativeSource,BotanicalRoutes.port(BotanicalRoutes.BEDS.get(0).pool(),ORIGIN,bus,nativeSource));
        }
    }

    private static List<MachineCapability> pools(ManaStorage... storages) {
        return java.util.Arrays.stream(storages).<MachineCapability>map(s -> new ManaPortCapability(null,s,IOType.INPUT)).toList();
    }
    private static boolean step(MachineRequirement req, int count, List<MachineCapability> ports) {
        var ctx = new PlanningContext(count,0);
        var draft = req instanceof SparkFlow flow ? flow.type().handler().plan(flow,ports,ctx)
                : ManaRequirement.TYPE.handler().plan((ManaRequirement)req,ports,ctx);
        if (draft.failure()!=null || draft.maxParallelism()<count) return false;
        var plan = draft.materialize(count,new PlanningReservations(),null);
        assertNull(plan.failure());
        for (var op : plan.operations()) assertTrue(op.commit().success());
        return true;
    }
    @Test void twoMillionAcrossFourSparksAndAnInterruption() {
        var a = new ManaStorage(() -> {});
        var b = new ManaStorage(() -> {});
        var ports = pools(a,b);
        var flow = new SparkFlow(1000,500);
        a.setAmount(3999);
        assertFalse(step(flow,4,ports));
        assertEquals(3999,a.amount());
        b.setAmount(1);
        assertTrue(step(flow,4,ports));
        assertEquals(0,a.amount()+b.amount());
        assertFalse(step(flow,4,ports));
        a.setAmount(1_000_000);
        b.setAmount(996_000);
        for (int i=1; i<500;i++) assertTrue(step(flow,4,ports));
        assertEquals(0,a.amount()+b.amount());
    }
    @Test void elfTradesPayForEachLaneAndNeverPayTheOpeningFeeAgain() {
        var a = new ManaStorage(() -> {});
        var b = new ManaStorage(() -> {});
        a.setAmount(60_000); b.setAmount(40_000);
        assertTrue(step(ManaRequirement.input(25_000),4,pools(a,b)));
        assertEquals(0,a.amount()+b.amount());
        b.setAmount(1999);
        assertFalse(step(ManaRequirement.input(500),4,pools(a,b)));
        assertEquals(1999,b.amount());
        b.setAmount(2000);
        assertTrue(step(ManaRequirement.input(500),4,pools(a,b)));
        assertEquals(0,b.amount());
        b.setAmount(79_999);
        assertFalse(step(ManaRequirement.input(20_000),4,pools(a,b)));
        assertEquals(79_999,b.amount());
        a.setAmount(1);
        assertTrue(step(ManaRequirement.input(20_000),4,pools(a,b)));
        assertEquals(0,a.amount()+b.amount());
    }
    @Test void generatedRecipesPreserveDuplicatesDirectionTimeAndCost() {
        var origin = ResourceLocation.parse("test:actual/inputs");
        var repeated = List.of(Ingredient.of(Items.IRON_INGOT),Ingredient.of(Items.IRON_INGOT));
        var outputs = List.of(new ItemStack(Items.DIAMOND,2),new ItemStack(Items.GOLD_INGOT));
        for (var bed : BotanicalRoutes.BEDS) for (int mana : new int[]{250000,500000,4000000,1,123457}) {
            var r = BotanicalPools.mirror(origin,bed.pool(),repeated,outputs,mana,true);
            assertEquals(bed.pool(),r.recipePoolId());
            assertTrue(r.isParallelized()); assertFalse(r.doesCancelRecipeOnPerTickFailure());
            assertEquals(Math.ceilDiv(mana,1000),r.tickTime());
            assertEquals(2,r.machineOutputs().size());
            assertEquals(2,r.requirements().stream().filter(a -> a.io().isInput() && a instanceof cn.howxu.mmcr.api.recipe.requirement.ItemRequirement).count());
            long paid=0;
            for (var requirement : r.requirements()) {
                if (requirement instanceof SparkFlow flow) {
                    assertEquals(RequirementExecutionPolicy.TICK_IO,flow.execution());
                    assertTrue(flow.rate()<=1000);
                    var encoded = MachineRequirement.CODEC.encodeStart(JsonOps.INSTANCE,flow).getOrThrow();
                    assertEquals(flow,MachineRequirement.CODEC.parse(JsonOps.INSTANCE,encoded).getOrThrow());
                    paid+=flow.batchAmount(r.tickTime());
                } else if (requirement instanceof ManaRequirement charge) paid+=charge.amount();
            }
            assertEquals(mana,paid);
        }
        for (var pool : List.of(BotanicalRoutes.WOOD,BotanicalRoutes.HAW,BotanicalRoutes.SUN)) {
            int cost = pool.equals(BotanicalRoutes.WOOD) ? 500 : 25000;
            var r = BotanicalPools.mirror(origin,pool,repeated,outputs,cost,false);
            assertEquals(4,r.tickTime());
            assertEquals(pool,r.recipePoolId());
            assertEquals(cost,r.requirements().stream().filter(ManaRequirement.class::isInstance)
                    .map(ManaRequirement.class::cast).mapToLong(ManaRequirement::amount).sum());
        }
        assertNull(BotanicalPools.mirror(origin,null,repeated,outputs,250000,true));
        assertNull(BotanicalPools.mirror(origin,BotanicalRoutes.HAW,List.of(),outputs,0,false));
    }

    @Test void sharedDrillOnlyChargesCompletedParallelism() {
        var durability = new AtomicInteger(3);
        MinerCompletion.onDrill((controller,n,pay) -> {
            if (durability.get()<n) return false;
            if (pay) durability.addAndGet(-n);
            return true;
        });
        assertEquals(3,MinerCompletion.capacity(null,4));
        assertEquals(1,MinerCompletion.capacity(null,1));
        assertEquals(3,durability.get());
        assertFalse(MinerCompletion.settle(null,4));
        assertTrue(MinerCompletion.settle(null,2));
        assertEquals(1,MinerCompletion.capacity(null,4));
        assertTrue(MinerCompletion.settle(null,1));
        assertEquals(0,MinerCompletion.capacity(null,4));
        assertFalse(MinerCompletion.settle(null,0));
    }

    @Test void sourcePaymentIsPerActualLaneIncludingPartialStarts() {
        var storage = new cn.howxu.mmcr.compat.ars_nouveau.loaded.SourcePortStorage(() -> {});
        MachineCapability port = new cn.howxu.mmcr.compat.ars_nouveau.loaded.SourcePortCapability(null,storage,IOType.INPUT);
        var req = cn.howxu.mmcr.compat.ars_nouveau.SourceRequirement.input(200);
        var handler = new cn.howxu.mmcr.compat.ars_nouveau.SourceRequirementHandler();
        for (int available : new int[]{0,1,199,200,399,400,600,799,800,1500}) for (int wear=1;wear<=4;wear++) {
            storage.setAmount(available);
            var plan = handler.plan(req,List.of(port),new PlanningContext(wear,0));
            int lanes = Math.min(available/200,wear);
            if (lanes==0) {
                assertTrue(plan.failure()!=null || plan.maxParallelism()==0);
                assertEquals(available,storage.amount());
                continue;
            }
            assertEquals(lanes,plan.maxParallelism());
            var ready = plan.materialize(lanes,new PlanningReservations(),null);
            assertNull(ready.failure());
            for (var op : ready.operations()) assertTrue(op.commit().success());
            assertEquals(available-lanes*200,storage.amount());
        }
    }
    @Test void blazingGatewayRejectsMixedFeetAndOnlyOwnsItsTrade() {
        var star = AlfheimFrame.SOLAR_BLOCK;
        for (var facing : Direction.Plane.HORIZONTAL) {
            var center = BotanicalRoutes.center(ORIGIN,facing,true);
            var axis = BotanicalRoutes.axis(facing);
            var area = new HashMap<BlockPos,String>();
            for (var part : AlfheimFrame.PARTS)
                area.put(AlfheimFrame.offset(center,axis,part.x(),part.y(),0),star.toString());
            assertNull(BotanicalRoutes.gateAt(area::get,center,facing,axis,60,true));
            assertNull(BotanicalRoutes.gateAt(area::get,center,facing,axis,61,false));
            assertEquals(BotanicalRoutes.SUN,BotanicalRoutes.gateAt(area::get,center,facing,axis,61,true));
            assertEquals(star,BotanicalRoutes.controllerSkin(true,ORIGIN,facing,p -> ResourceLocation.parse(area.get(p))).blockId());
            for (var p : area.keySet()) {
                area.put(p,"kubejs:crataegium_block");
                assertNull(BotanicalRoutes.gateAt(area::get,center,facing,axis,61,true));
                area.put(p,star.toString());
            }
        }
    }

    @Test void nativeModifierUsesOneAsDefaultAndAddsThree() {
        var delta=cn.howxu.mmcr.api.machine.modifier.MachineModifier.numeric("parallelism","machine",3,"add",false);
        var target=cn.howxu.mmcr.api.machine.modifier.ModifierTarget.PARALLELISM;
        for (int cells=0;cells<3;cells++) {
            var modifiers=java.util.Collections.<cn.howxu.mmcr.api.machine.modifier.MachineModifier>nCopies(cells,delta);
            double n=cn.howxu.mmcr.api.machine.modifier.MachineModifier.apply(modifiers,target,1,false);
            assertEquals(cells==0?1D:4D,Math.min(4D,n));
        }
    }

    @Test void formedControllerAndBothBusesAgreeWithoutScanningChunks() {
        var haw = ResourceLocation.parse("kubejs:crataegium_block");
        var wood = ResourceLocation.parse("botania:livingwood_log");
        for (Direction f : Direction.Plane.HORIZONTAL) {
            var core = BotanicalRoutes.center(ORIGIN,f,true);
            var frame = new HashMap<BlockPos,ResourceLocation>();
            for (int n : new int[]{-1,1}) frame.put(core.relative(f.getClockWise(),n),haw);
            // No reads at all while unformed. The casing is wood even behind a closed hawthorn portal.
            assertEquals(wood,BotanicalRoutes.controllerSkin(false,ORIGIN,f,p -> { throw new AssertionError(p); }).blockId());
            assertEquals(haw,BotanicalRoutes.controllerSkin(true,ORIGIN,f,frame::get).blockId());
            frame.put(core.relative(f.getClockWise()),wood);
            assertEquals(wood,BotanicalRoutes.controllerSkin(true,ORIGIN,f,frame::get).blockId());
            frame.put(core.relative(f.getCounterClockWise()),wood);
            assertEquals(wood,BotanicalRoutes.controllerSkin(true,ORIGIN,f,frame::get).blockId());
            assertEquals(wood,BotanicalRoutes.controllerSkin(true,ORIGIN,f,p -> null).blockId());
        }
    }
}
