package dev.eotp.edition.integration.mining.client;

import dev.eotp.core.EOTPCore;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Structural +3 parallel upgrades shared by the item tooltip, MMCR blueprint and JEI candidate list. */
@EventBusSubscriber(modid = "mmcr_extra", value = Dist.CLIENT)
public final class GravititeParallelHint {
    private record Upgrade(String key, int color) {
        Component text(boolean concise) {
            return Component.translatable((concise ? "gui." : "tooltip.") + "eotp_core." + key).withColor(color);
        }
    }

    private static final Upgrade GRAVITITE = new Upgrade("gravitite_parallel", 0x82D5FF);
    private static final Map<ResourceLocation, Upgrade> UPGRADES = Map.of(
            ResourceLocation.parse("kubejs:inverted_enchanted_gravitite"), GRAVITITE,
            ResourceLocation.parse("kubejs:briny_baron_block"), new Upgrade("briny_baron_parallel", 0x75DBDC),
            ResourceLocation.parse("kubejs:discidia_gem_block"), new Upgrade("discidia_parallel", 0xFF9574));

    private GravititeParallelHint() {}

    static boolean matches(ResourceLocation id) { return id != null && UPGRADES.containsKey(id); }

    public static boolean applies(ItemStack stack) {
        return !stack.isEmpty() && matches(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    public static Component hint(boolean concise) { return GRAVITITE.text(concise); }

    @Nullable
    static Component hint(ResourceLocation id, boolean concise) {
        var upgrade = id == null ? null : UPGRADES.get(id);
        return upgrade == null ? null : upgrade.text(concise);
    }

    @Nullable
    public static Component hint(ItemStack stack, boolean concise) {
        return stack.isEmpty() ? null : hint(BuiltInRegistries.ITEM.getKey(stack.getItem()), concise);
    }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        var hint = hint(event.getItemStack(), false);
        if (hint != null) event.getToolTip().add(hint);
    }
}
