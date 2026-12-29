package cn.howxu.mmcr.compat.ars_nouveau.loaded;

import cn.howxu.mmcr.test.TestBootstrap;
import cn.howxu.mmcr.util.IOType;
import dev.eotp.core.compat.aurora.SourceKindSlot;
import dev.eotp.core.compat.aurora.SpecialSource;
import dev.eotp.edition.compat.aurora.jade.MmcrReadings;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;

class EditionSourceTest {
    @BeforeAll static void setup() throws Exception {
        TestBootstrap.bootstrap();
    }

    @Test void nativeViewsHaveOnePhysicalCapacityAndStrictDirections() {
        var changed = new AtomicInteger();
        var store = new SourcePortStorage(changed::incrementAndGet);
        var input = new DirectionalSourceHandler(store, IOType.INPUT);
        var output = new DirectionalSourceHandler(store, IOType.OUTPUT);
        var type = new SourceKindSlot(store);
        assertThat(store.physicalCapacity()).isEqualTo(10_000);
        for (var kind : SpecialSource.all()) {
            var before = changed.get();
            assertThat(input.receive(kind, Long.MAX_VALUE, true)).isEqualTo(10_000);
            assertThat(output.receive(kind, 2, false)).isZero();
            assertThat(type.get()).isZero();
            assertThat(changed.get()).isEqualTo(before);
            assertThat(input.receive(kind, Long.MAX_VALUE, false)).isEqualTo(10_000);
            assertThat(input.extract(kind, 10_000, false)).isZero();
            assertThat(input.receiveSource(100, false)).isZero();
            assertThat(output.extractSource(100, false)).isZero();
            assertThat(store.capacity()).isZero();
            assertThat(store.physicalCapacity()).isEqualTo(10_000);
            assertThat(SpecialSource.byState(type.get())).isSameAs(kind);
            assertThat(output.extract(kind, 9_999, true)).isEqualTo(9_999);
            assertThat(output.extract(kind, 9_999, false)).isEqualTo(9_999);
            for (var other : SpecialSource.all()) if (other != kind) {
                assertThat(input.receive(other, 1, false)).isZero();
                assertThat(output.extract(other, 1, false)).isZero();
            }
            assertThat(output.extract(kind, Long.MAX_VALUE, false)).isOne();
            assertThat(type.get()).isZero();
            assertThat(changed.get()).isEqualTo(before + 3);
            assertThat(input.receiveSource(1, false)).isOne();
            assertThat(input.receive(kind, 500, false)).isZero();
            assertThat(output.extractSource(1, false)).isOne();
        }
    }

    @Test void legacyTwoIntFrameRoundTripsEveryKindAndOrdinary() {
        var source = new SourcePortStorage(() -> {});
        var sink = new SourcePortStorage(() -> {});
        var sender = new SourcePortCapability(null, source, IOType.INPUT);
        var receiver = new SourcePortCapability(null, sink, IOType.INPUT);
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            for (var kind : SpecialSource.all()) {
                source.restoreSpecial(kind, 8_197);
                sender.encode(buf);
                assertThat(buf.readableBytes()).isEqualTo(8);
                assertThat(buf.getInt(buf.readerIndex() + 4)).isEqualTo(-kind.jarState);
                receiver.decode(buf);
                assertThat(buf.readableBytes()).isZero();
                assertThat(sink.kind()).isSameAs(kind);
                assertThat(sink.specialAmount()).isEqualTo(8_197);
                assertThat(sink.amount()).isZero();
            }
            source.restoreSpecial(null, 0);
            source.setAmount(321);
            sender.encode(buf);
            receiver.decode(buf);
            assertThat(sink.kind()).isNull();
            assertThat(sink.amount()).isEqualTo(321);
            buf.writeInt(10).writeInt(-131071);
            assertThatThrownBy(() -> receiver.decode(buf)).isInstanceOf(IllegalArgumentException.class);
            assertThat(sink.amount()).isEqualTo(321);
        } finally {
            buf.release();
        }
    }

    @Test void jadeUsesTheStableRegistryIdAndRejectsAnUnknownSource() {
        CompoundTag data = new CompoundTag();
        CompoundTag cell = new CompoundTag();
        data.put("mmcr_source", cell);
        cell.putInt("amount", 750);
        cell.putInt("capacity", 10_000);
        for (var kind : SpecialSource.all()) {
            cell.putString("eotp_kind", kind.translationKey());
            cell.putString("eotp_source_id", kind.id.toString());
            assertThat(MmcrReadings.single(data)).isNotNull();
        }
        cell.putString("eotp_source_id", "eotp_core:unknown_for_test");
        assertThat(MmcrReadings.single(data)).isNull();
    }
}
