package dev.eotp.core.integration.meteor;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Downstream only. No world seed, random draws, interior, costs or inventory contents on the wire. */
@EventBusSubscriber(modid = "mmcr_extra")
public record MeteorFrame(ResourceLocation dimension, BlockPos controller, int facing,
                          long serial, long sequence, int tick, byte[] outer) implements CustomPacketPayload {
    static final Type<MeteorFrame> TYPE = new Type<>(ResourceLocation.parse("eotp_core:meteor_surface_v1"));
    static final StreamCodec<RegistryFriendlyByteBuf, MeteorFrame> CODEC = StreamCodec.of(
            (buf, frame) -> {
                buf.writeResourceLocation(frame.dimension);
                buf.writeBlockPos(frame.controller);
                buf.writeByte(frame.facing);
                buf.writeVarLong(frame.serial);
                buf.writeVarLong(frame.sequence);
                buf.writeByte(frame.tick + 1);
                buf.writeByteArray(frame.outer);
            },
            buf -> new MeteorFrame(buf.readResourceLocation(), buf.readBlockPos(), buf.readUnsignedByte(),
                    buf.readVarLong(), buf.readVarLong(), buf.readUnsignedByte() - 1,
                    buf.readByteArray(MeteorFlight.BYTES)));

    public MeteorFrame {
        if (dimension == null || controller == null || facing < 0 || facing > 3 || serial < 1 || sequence < 1
                || outer == null || !MeteorFlight.valid(tick, outer)) throw new IllegalArgumentException("Invalid flight frame");
        controller = controller.immutable();
        outer = outer.clone();
    }

    @Override public byte[] outer() { return outer.clone(); }
    @Override public Type<MeteorFrame> type() { return TYPE; }

    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TYPE, CODEC, (frame, ctx) -> {
            if (ctx.player().level().isClientSide()) MeteorProjection.accept(frame);
        });
    }
}
