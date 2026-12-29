package dev.eotp.core.integration.refiner;

import cn.howxu.mmcr.api.machine.definition.*;
import cn.howxu.mmcr.api.recipe.modifier.RecipeModifier;
import cn.howxu.mmcr.api.recipe.requirement.*;
import cn.howxu.mmcr.api.recipe.helper.CraftingStatus;
import cn.howxu.mmcr.internal.tile.*;
import cn.howxu.mmcr.util.IOType;
import com.aetherteam.aether.data.resources.registries.AetherDataMaps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import java.util.ArrayList;
import java.util.List;

public final class HymnRefiner {
    public static final ResourceLocation ID = ResourceLocation.parse("kubejs:hymn_refiner");
    public static final ResourceLocation ALTAR_MODULE = ResourceLocation.parse("kubejs:hymn_altar_module");
    public static final ResourceLocation STEAM_MODULE = ResourceLocation.parse("kubejs:hymn_steam_module");
    public static final List<String> LANES = List.of("material", "spirit", "soul");
    public static ResourceLocation recipe(String lane) { return ID.withSuffix("/"+lane); }
    private static final ResourceLocation ALTAR_FUEL = recipe("altar_fuel");
    private static final ResourceLocation STEAM_FUEL = recipe("steam_fuel");

    public static void registerTypes() {
        for (var kind : RefinerRequirement.Kind.values())
            if (RequirementHandlerRegistry.typeFor(kind.id()) == null) RequirementHandlerRegistry.register(kind);
    }
    public static void beforeStart(RecipeStartContext ctx) {
        var controller=ctx.machineContext().controller();
        if (ALTAR_FUEL.equals(ctx.recipeId()) || AetherCokeOven.FUEL.equals(ctx.recipeId())) {
            for (var pos : controller.componentRuntime().linkedPortPositions()) {
                var target=controller.getLevel().getBlockEntity(pos);
                var items=target instanceof ItemBusBlockEntity bus && bus.ioType()==IOType.INPUT
                        ? bus.itemHandler()
                        : AetherCokeOven.combinedFuelInput(controller.machineId(),ctx.recipeId(),target);
                if (items==null) continue;
                for (int slot=0; slot<items.size(); slot++) {
                    var stack=items.resource(slot);
                    if (items.amount(slot)<=0 || stack.isEmpty()) continue;
                    var fuel=stack.getItemHolder().getData(AetherDataMaps.ALTAR_FUEL);
                    if (fuel==null || fuel.burnTime()<=0) continue;
                    ctx.setDuration(fuel.burnTime());
                    ctx.setRequirements(List.of(new ItemRequirement(RecipeModifier.IOType.INPUT,
                        Ingredient.of(stack.getItem()),1,ItemStack.EMPTY)));
                    return;
                }
            }
            ctx.cancel();
        } else {
            var reqs = ctx.requirements();
            for (int i=0;i<reqs.size();i++) if (reqs.get(i) instanceof RefinerRequirement req && req.kind()!=RefinerRequirement.Kind.STEAM) {
                var bound = new ArrayList<>(reqs);
                bound.set(i,new RefinerRequirement(req.kind(),java.util.Optional.of(controller.getBlockPos())));
                ctx.setRequirements(bound);
                return;
            }
        }
    }
    public static boolean fueled(MachineControllerBlockEntity host) {
        var structure = host.currentStructureSnapshot();
        if (!ID.equals(host.machineId()) || !structure.formed() || !structure.structureAreaLoaded()
                || !(host.getLevel() instanceof ServerLevel level)) return false;
        boolean altar = false;
        boolean steam = false;
        for (var pos : host.couplerWorldPositions()) {
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof ModuleCouplerBlockEntity bridge)) continue;
            var bound = bridge.connectedHost().orElse(null);
            if (bound == null || !bound.dimension().equals(level.dimension()) || !bound.pos().equals(host.getBlockPos())) continue;
            var remote = bridge.connectedModule().orElse(null);
            if (remote == null || !remote.dimension().equals(level.dimension()) || !level.isLoaded(remote.pos())
                    || !(level.getBlockEntity(remote.pos()) instanceof MachineControllerBlockEntity module)
                    || !module.isRuntimeActive() || !module.couplerWorldPositions().contains(pos)) continue;
            var state = module.runtimeSnapshot();
            var work = state.crafting();
            if (!state.structure().formed() || !state.structure().structureAreaLoaded() || work.failure() != null
                    || work.status().getStatus() != CraftingStatus.Status.CRAFTING) continue;
            // machineId() would fetch the same runtime snapshot again for each comparison.
            var machine = state.structure().configuredMachine();
            if (machine == null) continue;
            var id = machine.registryName();
            altar |= ALTAR_MODULE.equals(id) && ALTAR_FUEL.equals(work.recipeId());
            steam |= STEAM_MODULE.equals(id) && STEAM_FUEL.equals(work.recipeId());
            if (altar && steam) return true;
        }
        return false;
    }
    private HymnRefiner() {}
}
