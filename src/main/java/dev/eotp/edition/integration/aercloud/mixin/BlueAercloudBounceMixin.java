package dev.eotp.edition.integration.aercloud.mixin;

import com.aetherteam.aether.block.natural.BlueAercloudBlock;
import dev.eotp.core.integration.refiner.AercloudThreads;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlueAercloudBlock.class, remap = false)
abstract class BlueAercloudBounceMixin {
    @Inject(method = "entityInside", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;setDeltaMovement(DDD)V", shift = At.Shift.AFTER), require = 1)
    private void eotp$recordBounce(BlockState state, Level level, BlockPos pos, Entity entity, CallbackInfo callback) {
        if (level instanceof ServerLevel server) AercloudThreads.onBounce(server, pos);
    }
}
