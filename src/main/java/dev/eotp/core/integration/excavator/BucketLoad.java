package dev.eotp.core.integration.excavator;

import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import dev.eotp.core.EOTPCore;
import dev.eotp.edition.integration.excavator.client.WheelScene;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** An appearance cue once per delivered bucket. No inventory or client-side mining. */
@EventBusSubscriber(modid = "mmcr_extra")
public record BucketLoad(BlockPos controller, ResourceLocation block) implements CustomPacketPayload {
    private static final Type<BucketLoad> TYPE = new Type<>(EOTPCore.id("excavator_bucket"));
    @Override public Type<BucketLoad> type() { return TYPE; }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        StreamCodec<RegistryFriendlyByteBuf, BucketLoad> codec = StreamCodec.of(
                (buf, cue) -> { buf.writeBlockPos(cue.controller); buf.writeResourceLocation(cue.block); },
                buf -> new BucketLoad(buf.readBlockPos(), buf.readResourceLocation()));
        event.registrar("1").playToClient(TYPE, codec, (cue, ctx) -> {
            var level = ctx.player().level();
            if (level.isClientSide() && level.hasChunkAt(cue.controller)
                    && level.getBlockEntity(cue.controller) instanceof MachineControllerBlockEntity be
                    && VeinExcavator.MACHINE.equals(be.machineId())) {
                WheelScene.carry(be, cue.block);
            }
        });
    }

    static void send(MachineControllerBlockEntity controller, ItemStack stack) {
        if (!(controller.getLevel() instanceof ServerLevel level)) return;
        Block block = Block.byItem(stack.getItem());
        if (block == Blocks.AIR && !stack.isEmpty()) block = Blocks.COBBLESTONE;
        var pos = controller.getBlockPos();
        PacketDistributor.sendToPlayersTrackingChunk(level, new ChunkPos(pos), new BucketLoad(pos, BuiltInRegistries.BLOCK.getKey(block)));
    }
}
