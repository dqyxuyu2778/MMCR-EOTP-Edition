package dev.eotp.edition.client;

import dev.eotp.core.EOTPCore;
import dev.eotp.edition.botanical.SparkFlowJei;
import dev.eotp.edition.integration.refiner.client.SteamJeiAdapter;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IModIngredientRegistration;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

@JeiPlugin
public final class EditionJeiPlugin implements IModPlugin {
    @Override public ResourceLocation getPluginUid() { return EOTPCore.id("machine_pages"); }

    @Override public void registerIngredients(IModIngredientRegistration registration) {
        var mods = ModList.get();
        MmcrRecipePages.install();
        if (mods.isLoaded("ars_nouveau")) SteamJeiAdapter.register(registration);
        if (dev.mmcrextra.Integrations.revived()) SparkFlowJei.register();
    }

    @Override public void onRuntimeUnavailable() {
        MmcrRecipePages.uninstall();
    }
}
