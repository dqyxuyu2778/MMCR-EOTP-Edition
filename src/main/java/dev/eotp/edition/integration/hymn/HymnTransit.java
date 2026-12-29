package dev.eotp.edition.integration.hymn;

import dev.eotp.core.EOTPCore;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@EventBusSubscriber(modid="mmcr_extra",bus=EventBusSubscriber.Bus.MOD)
public record HymnTransit(long start) implements CustomPacketPayload {
    static final String CLOCK = "eotp_core:hymn_transit_start";
    static final Type<HymnTransit> TYPE = new Type<>(EOTPCore.id("hymn_transit"));
    public Type<HymnTransit> type() { return TYPE; }
    @SubscribeEvent public static void register(RegisterPayloadHandlersEvent e) {
        StreamCodec<RegistryFriendlyByteBuf,HymnTransit> codec=StreamCodec.of((b,p)->b.writeLong(p.start),b->new HymnTransit(b.readLong()));
        e.registrar("1").playToClient(TYPE,codec,(p,ctx)->{
            var tag=ctx.player().getPersistentData();
            if(p.start<0) tag.remove(CLOCK); else tag.putLong(CLOCK,p.start);
        });
    }
}