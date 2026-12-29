package dev.eotp.edition.integration.spiritus.client;

import dev.eotp.edition.integration.stone.client.StoneScreen;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;

@JeiPlugin
public final class SpiritusGuiArea implements IModPlugin {
    @Override public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("eotp_core","spiritus_controls");
    }
    @Override public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        var mods = net.neoforged.fml.ModList.get();
        if (!mods.isLoaded("ldlib2")) return;
        registration.addGuiContainerHandler(StoneScreen.class, new IGuiContainerHandler<StoneScreen>() {
            @Override public List<Rect2i> getGuiExtraAreas(StoneScreen screen) {
                return screen.sideButtons();
            }
        });
        if (!mods.isLoaded("neovitae")) return;
        registration.addGuiContainerHandler(SpiritusScreen.class,new IGuiContainerHandler<SpiritusScreen>() {
            @Override public List<Rect2i> getGuiExtraAreas(SpiritusScreen screen) {
                return List.of(screen.sidebar());
            }
        });
    }
}
