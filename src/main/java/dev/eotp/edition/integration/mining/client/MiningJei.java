package dev.eotp.edition.integration.mining.client;

import blusunrize.immersiveengineering.api.crafting.StackWithChance;
import blusunrize.immersiveengineering.api.excavator.MineralMix;
import cn.howxu.mmcr.api.recipe.MachineOutput;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.compat.jei.JeiDisplayEntry;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import dev.eotp.core.EOTPCore;
import dev.eotp.core.integration.excavator.VeinExcavator;
import dev.eotp.core.integration.mining.ReservoirDrill;
import flaxbeard.immersivepetroleum.api.crafting.IPRecipeTypes;
import flaxbeard.immersivepetroleum.api.reservoir.Reservoir;
import flaxbeard.immersivepetroleum.api.reservoir.ReservoirType;
import java.util.*;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * Expand JEI's copy of the two proxies only. Simulating a vein must neither
 * create a selectable machine recipe nor advertise a sample as a real input.
 */
public final class MiningJei {
    private static final String ORES = "vein_excavator/veins/";
    private static final String WELLS = "reservoir_drill/veins/";
    private static final ResourceLocation SAMPLE = EOTPCore.id("virtual_vein");
    private MiningJei() {}

    public static boolean ore(ResourceLocation id) {
        return id.getNamespace().equals(EOTPCore.MOD_ID) && id.getPath().startsWith(ORES);
    }
    public static boolean well(ResourceLocation id) {
        return id.getNamespace().equals(EOTPCore.MOD_ID) && id.getPath().startsWith(WELLS);
    }

    static ResourceLocation page(boolean solid, ResourceLocation source) {
        return EOTPCore.id((solid ? ORES : WELLS) + source.getNamespace()+"/"+source.getPath());
    }

    static ResourceLocation original(ResourceLocation page) {
        var s = page.getPath().substring((ore(page) ? ORES : WELLS).length());
        int slash = s.indexOf('/');
        return ResourceLocation.fromNamespaceAndPath(s.substring(0, slash), s.substring(slash + 1));
    }

    public static Map<ResourceLocation, List<MachineRecipeDisplay>> expand(Map<ResourceLocation, List<MachineRecipeDisplay>> nativeDisplays) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || nativeDisplays.isEmpty()) {
            ExcavatorPageSize.refresh(null);
            return nativeDisplays;
        }
        var result = new LinkedHashMap<>(nativeDisplays);
        if (ModList.get().isLoaded("immersiveengineering")) {
            replace(result, VeinExcavator.MACHINE, VeinExcavator.RECIPE, proxy -> mineralPages(level, proxy));
            ExcavatorPageSize.refresh(result.get(VeinExcavator.MACHINE));
        }
        if (ModList.get().isLoaded("immersivepetroleum")) {
            replace(result, ReservoirDrill.MACHINE, ReservoirDrill.RECIPE, proxy -> Petroleum.pages(level, proxy));
        }
        return result;
    }

    static void replace(Map<ResourceLocation, List<MachineRecipeDisplay>> map, ResourceLocation pool, ResourceLocation recipe,
                        java.util.function.Function<MachineRecipeDisplay, List<MachineRecipeDisplay>> expand) {
        var originals = map.get(pool);
        if (originals == null) return;
        var pages = new ArrayList<MachineRecipeDisplay>();
        for (var display : originals) {
            if (recipe.equals(display.recipeId())) pages.addAll(expand.apply(display));
            else pages.add(display);
        }
        map.put(pool, List.copyOf(pages));
    }

    private static List<MachineRecipeDisplay> mineralPages(ClientLevel level, MachineRecipeDisplay proxy) {
        return MineralMix.RECIPES.getRecipes(level).stream().sorted(Comparator.comparing(RecipeHolder::id))
                .map(h -> view(level, proxy, page(true, h.id()), products(h.value()))).toList();
    }

    static MachineRecipeDisplay view(ClientLevel level, MachineRecipeDisplay proxy, ResourceLocation id, List<MachineOutput> outputs) {
        var copy = MachineRecipe.withAdditionalOutputs(proxy.recipe(), outputs).withId(id);
        return MachineRecipeDisplay.from(copy, level == null ? null : level.registryAccess());
    }

    // IE normalises each list separately. Its picker traverses a unit interval,
    // then replaces successful ore rolls with spoil rolls on a failed dig.
    static List<MachineOutput> products(MineralMix mix) {
        var items = new ArrayList<MachineOutput>();
        double fail = Math.clamp(mix.failChance, 0F, 1F);
        double hit = accumulate(items, mix.outputs, 1 - fail);
        if (hit > 0) accumulate(items, mix.spoils, fail * hit);
        return List.copyOf(items);
    }

    private static double accumulate(List<MachineOutput> items, List<StackWithChance> group, double factor) {
        double remaining = 1, hit = 0;
        for (var entry : group) {
            if (!(entry.chance() > 0) || remaining <= 0) continue;
            double roll = Math.min(remaining, entry.chance());
            remaining -= roll;
            var stack = entry.stack().get();
            if (stack.isEmpty()) continue;
            hit += roll;
            // A 0% spoil in the centre may still occur off-centre.
            float chance = (float)(roll * factor);
            int i = 0;
            for (; i < items.size(); i++) {
                var old = (MachineOutput.ItemOutput)items.get(i);
                if (ItemStack.matches(old.stack(), stack)) {
                    items.set(i, new MachineOutput.ItemOutput(stack, Math.min(1, old.chance() + chance)));
                    break;
                }
            }
            if (i == items.size()) items.add(new MachineOutput.ItemOutput(stack, chance));
        }
        return hit;
    }

    private static final class Petroleum {
        static List<MachineRecipeDisplay> pages(ClientLevel level, MachineRecipeDisplay proxy) {
            return level.getRecipeManager().getAllRecipesFor(IPRecipeTypes.RESERVOIR.get()).stream()
                    .filter(h -> h.value().getFluid() != null && h.value().getFluid() != Fluids.EMPTY)
                    .sorted(Comparator.comparing(RecipeHolder::id))
                    .map(h -> view(level, proxy, page(false, h.id()), List.of(new MachineOutput.FluidOutput(
                            new FluidStack(h.value().getFluid(), Reservoir.MIN_MBPT * ReservoirDrill.duration()), 1F)))).toList();
        }
        static Component title(ResourceLocation id) {
            var level = Minecraft.getInstance().level;
            var name = level == null ? id.getPath() : level.getRecipeManager().byKey(id)
                    .map(RecipeHolder::value).filter(ReservoirType.class::isInstance)
                    .map(ReservoirType.class::cast).map(r -> r.name).orElse(id.getPath());
            return Component.translatableWithFallback("desc.immersivepetroleum.info.reservoir." + name, name);
        }
    }

    // MMCR lays out this entry as a left-hand slot. A custom, unregistered typeId
    // selects its RENDER_ONLY path. No Item registration, JEI subtype, or transfer.
    public static List<JeiDisplayEntry> sample(MachineRecipeDisplay display, List<JeiDisplayEntry> entries) {
        var page = display.recipeId();
        boolean solid = ore(page);
        if (!solid && !well(page)) return entries;
        var id = original(page);
        Component name = solid ? Component.translatableWithFallback(MineralMix.getTranslationKey(id), id.getPath())
                : Petroleum.title(id);
        var sample = new ItemStack(solid ? Items.STONE : Items.DEEPSLATE);
        sample.set(DataComponents.CUSTOM_NAME, name);
        ItemStack product = ItemStack.EMPTY;
        if (solid && !display.itemOutputs().isEmpty()) {
            product = display.itemOutputs().getFirst().stack();
        } else if (!solid && !display.fluidOutputs().isEmpty()) {
            product = new ItemStack(display.fluidOutputs().getFirst().stack().getFluid().getBucket());
        }
        var result = new ArrayList<>(entries);
        result.add(new JeiDisplayEntry(RecipeIngredientRole.INPUT, SAMPLE, VanillaTypes.ITEM_STACK, sample, 1, 1F,
                new SampleIcon(solid, product, id), false));
        return List.copyOf(result);
    }

    record SampleIcon(boolean mineral, ItemStack product, ResourceLocation id) implements IIngredientRenderer<ItemStack> {
        @Override public void render(GuiGraphics g, ItemStack stack) {
            g.renderFakeItem(stack, 0, 0);
            var pose = g.pose();
            pose.pushPose();
            try {
                pose.translate(6, 6, 180);
                if (!product.isEmpty()) {
                    pose.scale(.66F, .66F, 1F);
                    g.renderFakeItem(product, 0, 0);
                } else {
                    g.fill(2, 4, 9, 9, 0xff58acc6);
                    g.fill(4, 1, 7, 7, 0xff87e2f4);
                }
            } finally { pose.popPose(); }
        }
        @Override public List<Component> getTooltip(ItemStack stack, TooltipFlag flag) {
            List<Component> lines = new ArrayList<>();
            lines.add(stack.getHoverName());
            lines.add(Component.translatable(mineral ? "jei.eotp_core.vein_excavator.products" : "jei.eotp_core.reservoir_drill.rates"));
            if (flag.isAdvanced()) lines.add(Component.literal(id.toString()).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            return lines;
        }
    }
}
