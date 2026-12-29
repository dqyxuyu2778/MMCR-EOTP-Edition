package cn.howxu.mmcr.internal.tile;

import cn.howxu.mmcr.compat.ars_nouveau.ArsSourceIds;
import cn.howxu.mmcr.compat.ars_nouveau.loaded.DirectionalSourceHandler;
import cn.howxu.mmcr.compat.ars_nouveau.loaded.SourcePortCapability;
import cn.howxu.mmcr.compat.ars_nouveau.loaded.SourcePortStorage;
import cn.howxu.mmcr.publicapi.recipe.IoDirection;
import cn.howxu.mmcr.publicapi.runtime.MachineIoSnapshot.Total;
import cn.howxu.mmcr.publicapi.runtime.MachinePortSnapshot;
import cn.howxu.mmcr.publicapi.runtime.MachineStorageSnapshot;
import cn.howxu.mmcr.test.TestBootstrap;
import cn.howxu.mmcr.util.IOType;
import dev.eotp.core.compat.aurora.SpecialSource;
import dev.eotp.edition.compat.aurora.multisource.SourceBankFixture;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SourcePortInspectionTest {
    @BeforeAll
    static void bootstrap() throws Exception {
        TestBootstrap.bootstrap();
    }

    @Test
    void ordinaryAndEmptyKeepScalarLayout() {
        var store = new SourcePortStorage(() -> {});
        assertEquals(List.of(new MachineStorageSnapshot(0, null, 0, 10_000L)), read(store, IOType.INPUT).storages());
        store.setAmount(775);
        assertEquals(List.of(new MachineStorageSnapshot(0, null, 775, 10_000L)), read(store, IOType.OUTPUT).storages());
        assertEquals(0, store.receive(SpecialSource.STEAM, 300, false));
        assertEquals(775, store.amount());
    }

    @Test
    void typedReadIsPhysicalWithoutChangingOrdinaryAvailabilityOrNotifying() {
        var changes = new AtomicInteger();
        var store = new SourcePortStorage(changes::incrementAndGet);
        var input = new DirectionalSourceHandler(store, IOType.INPUT);
        var output = new DirectionalSourceHandler(store, IOType.OUTPUT);
        var kind = SpecialSource.BUBBLE;
        assertEquals(978, input.receive(kind, 978, true));
        assertEquals(0, changes.get());
        assertEquals(978, input.receive(kind, 978, false));
        assertEquals(0, input.receiveSource(100, false));
        assertEquals(0, input.receive(SpecialSource.STEAM, 100, false));
        assertEquals(0, input.extract(kind, 100, false));
        assertEquals(0, output.receive(kind, 100, false));
        assertEquals(0, store.capacity());
        assertEquals(0, store.amount());
        var in = read(store, IOType.INPUT);
        var out = read(store, IOType.OUTPUT);
        assertEquals(List.of(new MachineStorageSnapshot(0, kind.id, 978, 10_000L)), in.storages());
        assertEquals(List.of(total(IoDirection.INPUT, kind, 978, 10_000),
                total(IoDirection.OUTPUT, kind, 978, 10_000)), PortInspection.summarize(List.of(in, out)).totals());
        assertEquals(1, changes.get());
        assertEquals(978, output.extract(kind, 978, false));
        assertEquals(2, changes.get());
        assertEquals(10_000, store.capacity());
        assertNull(read(store, IOType.INPUT).storages().getFirst().resourceId());
        assertEquals(978, in.storages().getFirst().amount());
    }

    @Test
    void inputBanksAfterNbtRoundTripKeepEmptyCapacityAndDistinctResourceIds() {
        var kinds = SpecialSource.all().subList(0, 8);
        checkBank(4, 0, List.of());
        checkBank(4, 500, List.of());
        checkBank(4, 0, kinds.subList(0, 2));
        checkBank(4, 0, kinds.subList(0, 4));
        checkBank(4, 500, kinds.subList(0, 2));
        checkBank(9, 800, kinds);
    }

    @Test
    void typedAndOrdinaryWireMarkersRemainCompatibleWhenReusingSlot() {
        var store = new SourcePortStorage(() -> {});
        var peer = new SourcePortStorage(() -> {});
        var sender = new SourcePortCapability(null, store, IOType.INPUT);
        var receiver = new SourcePortCapability(null, peer, IOType.INPUT);
        peer.setAmount(155);
        store.receive(SpecialSource.RADIATION, 8632, false);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            sender.encode(buf);
            assertEquals(8, buf.readableBytes());
            assertEquals(8632, buf.getInt(0));
            assertEquals(-SpecialSource.RADIATION.jarState, buf.getInt(4));
            receiver.decode(buf);
            assertEquals(read(store, IOType.INPUT), read(peer, IOType.INPUT));
            store.extract(SpecialSource.RADIATION, 8632, false);
            store.setAmount(321);
            buf.clear();
            sender.encode(buf);
            assertEquals(8, buf.readableBytes());
            assertEquals(10_000, buf.getInt(4));
            receiver.decode(buf);
            assertEquals(read(store, IOType.INPUT), read(peer, IOType.INPUT));
        } finally {
            buf.release();
        }
    }

    private static void checkBank(int count, int ordinary, List<SpecialSource> kinds) {
        var cells = SourceBankFixture.reload(count, ordinary, kinds);
        var identities = new IdentityHashMap<Object, Boolean>();
        var ports = new ArrayList<MachinePortSnapshot>();
        for (var cell : cells) {
            assertNull(identities.put(cell.identity(), Boolean.TRUE));
            ports.add(read(cell, IOType.INPUT));
        }
        var expected = new ArrayList<Total>();
        if (ordinary > 0) {
            expected.add(total(IoDirection.INPUT, null, ordinary, (count - kinds.size()) * 10_000L));
        }
        for (int i = 0; i < kinds.size(); i++) {
            expected.add(total(IoDirection.INPUT, kinds.get(i), 101 + i, 10_000L));
        }
        if (ordinary == 0 && count > kinds.size()) {
            expected.add(total(IoDirection.INPUT, null, 0, (count - kinds.size()) * 10_000L));
        }
        var totals = PortInspection.summarize(ports);
        assertTrue(totals.complete());
        assertEquals(expected, totals.totals());
    }

    private static MachinePortSnapshot read(SourcePortStorage store, IOType io) {
        var capability = new SourcePortCapability(null, store, io);
        var reading = PortInspection.collect(capability);
        assertNotNull(reading);
        assertSame(store.identity(), reading.identity());
        assertEquals("source", reading.unit());
        var direction = io == IOType.INPUT ? IoDirection.INPUT : IoDirection.OUTPUT;
        assertTrue(capability.view().directions().values().contains(io));
        return new MachinePortSnapshot(BlockPos.ZERO, direction, capability.type().id(), capability.view().tags(),
                reading.unit(), true, reading.slots(), reading.heat());
    }

    private static Total total(IoDirection direction, SpecialSource kind, long amount, long capacity) {
        return new Total(direction, ArsSourceIds.SOURCE, kind == null ? null : kind.id, "source", amount, capacity);
    }
}
