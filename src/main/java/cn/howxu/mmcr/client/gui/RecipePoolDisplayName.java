package cn.howxu.mmcr.client.gui;

import dev.eotp.edition.botanical.BotanicalJeiGroups;
import dev.mmcrextra.Integrations;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Resolves client-side recipe-pool display names.
 *
 * @author howxu <dev@howxu.cn>
 */
public final class RecipePoolDisplayName {
    static final boolean BOTANICAL_LAYOUTS = Integrations.has("jei") && Integrations.revived();

    private RecipePoolDisplayName() {
    }

    public static Component component(ResourceLocation poolId) {
        if (poolId == null) return Component.empty();
        if (BOTANICAL_LAYOUTS && BotanicalJeiGroups.dynamic(poolId)) {
            return BotanicalJeiGroups.typeLabel(poolId);
        }
        String key = "recipe_pool." + poolId.getNamespace() + "." + poolId.getPath().replace('/', '.');
        return I18n.exists(key) ? Component.translatable(key) : Component.literal(poolId.toString());
    }
}
