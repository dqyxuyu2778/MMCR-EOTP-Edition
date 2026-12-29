package dev.eotp.edition.integration.refiner.client;

import cn.howxu.mmcr.compat.ars_nouveau.client.SourceJeiAdapter;
import cn.howxu.mmcr.compat.jei.JeiDisplayEntry;
import cn.howxu.mmcr.compat.jei.JeiIngredientAdapter;
import cn.howxu.mmcr.compat.jei.JeiIngredientAdapterRegistry;
import cn.howxu.mmcr.compat.jei.RecipeIoEntry;
import dev.eotp.core.integration.refiner.RefinerRequirement;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.registration.IModIngredientRegistration;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/** Same slot and amount formatting as the upstream Source ingredient, with its own key and sprite. */
public final class SteamJeiAdapter implements JeiIngredientAdapter {
    private static final SteamJeiAdapter INSTANCE = new SteamJeiAdapter();
    private final SourceJeiAdapter source = new SourceJeiAdapter();

    public static void register(IModIngredientRegistration registration) {
        registration.register(SteamSourceJei.TYPE, List.of(), new SteamSourceJei.Helper(),
                new SteamSourceJei.Renderer(), SteamSourceJei.CODEC);
        JeiIngredientAdapterRegistry.register(INSTANCE);
    }

    @Override public ResourceLocation typeId() { return RefinerRequirement.Kind.STEAM.id(); }
    @Override public IIngredientType<?> ingredientType() { return SteamSourceJei.TYPE; }
    @Override public SlotStyle slotStyle() { return source.slotStyle(); }
    @Override public String quantityOverlay(JeiDisplayEntry entry) { return source.quantityOverlay(entry); }
    @Override public Optional<JeiDisplayEntry> display(RecipeIoEntry entry) {
        if (!(entry.value() instanceof RefinerRequirement r) || r.kind() != RefinerRequirement.Kind.STEAM)
            return Optional.empty();
        int cost = RefinerRequirement.STEAM_COST;
        return Optional.of(new JeiDisplayEntry(entry.role(), typeId(), SteamSourceJei.TYPE,
                new SteamSourceJei(cost), cost, 1F, null, false, cost));
    }
    @Override public Optional<IRecipeTransferHandler<?, ?>> transferHandler() { return Optional.empty(); }
}
