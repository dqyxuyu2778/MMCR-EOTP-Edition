package dev.eotp.edition.botanical.mixin;

import dev.eotp.edition.botanical.BotanicalRoutes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import velrondevs.botania.api.state.BotaniaStateProperties;
import velrondevs.botania.common.block.block_entity.AlfheimPortalBlockEntity;

@Mixin(value=AlfheimPortalBlockEntity.class, remap=false)
abstract class BotanicalGateMixin {
    @Unique private boolean eotp$readyForMachine;

    @Inject(method="commonTick", at=@At("RETURN"))
    private static void eotp$tradeReadiness(Level level, BlockPos pos, BlockState state,
                                             AlfheimPortalBlockEntity core, CallbackInfo ci) {
        if (level.isClientSide() || core.isRemoved()) return;
        var local = (BotanicalGateMixin)(Object)core;
        boolean ready = BotanicalRoutes.open(core.getBlockState().getValue(BotaniaStateProperties.ALFPORTAL_STATE),core.ticksOpen);
        if (ready != local.eotp$readyForMachine) {
            local.eotp$readyForMachine = ready;
            BotanicalRoutes.portalChanged(level,pos,ready);
        }
    }
}
