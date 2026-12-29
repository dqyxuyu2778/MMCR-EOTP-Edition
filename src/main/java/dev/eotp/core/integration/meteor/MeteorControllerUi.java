package dev.eotp.core.integration.meteor;

import cn.howxu.mmcr.publicapi.event.RegisterControllerUisEvent;
import cn.howxu.mmcr.registry.ModBlocks;
import dev.mmcrextra.api.client.ldlib2.LdController;
import net.minecraft.resources.ResourceLocation;

/** This machine uses the stock MMCR controller, not a factory menu. */
public final class MeteorControllerUi {
    private MeteorControllerUi() {}

    public static void register(RegisterControllerUisEvent event) {
        var id = ResourceLocation.parse(MeteorPlan.MACHINE);
        if (ModBlocks.hasControllerFor(id)) LdController.register(event, id);
    }
}
