package dev.eotp.edition.compat.aurora.jade;

import dev.eotp.core.compat.aurora.jade.SourceReading;
import dev.eotp.core.compat.aurora.SpecialSource;
import dev.eotp.core.compat.aurora.jade.SourceReading.Role;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MmcrReadingsTest {
    @Test void mmcrSingleAcceptsEitherDirectionWithoutInventingAnEmptyPort() {
        var data = new CompoundTag();
        assertNull(MmcrReadings.single(data));
        for (var io : List.of("input","output")) {
            var port = new CompoundTag();
            data.put("mmcr_source",port);
            port.putString("io",io);
            port.putInt("capacity",10000);
            assertNull(MmcrReadings.single(data));
            port.putInt("amount",2250);
            assertEquals(new SourceReading(null,2250,10000,Role.STORAGE),MmcrReadings.single(data));
            for (var kind : SpecialSource.values()) {
                port.putString("eotp_kind",kind.translationKey());
                port.putString("eotp_source_id",kind.id.toString());
                port.putInt("amount",7600);
                assertEquals(new SourceReading(kind,7600,10000,Role.STORAGE),MmcrReadings.single(data));
            }
            port.putString("eotp_source_id","missing:source");
            assertNull(MmcrReadings.single(data));
        }
    }

    @Test void fourAndNineShowExactlyTheOccupiedSlotsAndOneLineWhenEmpty() {
        for (int size : new int[] {4,9}) {
            var data = new CompoundTag();
            data.putInt("eotp_source_capacity",10000);
            for (int mask=0; mask<(1<<size); mask++) {
                int[] pairs = new int[size*2];
                for (int i=0; i<size; i++) if ((mask & (1<<i))!=0) {
                    pairs[2*i] = i;
                    pairs[2*i+1] = 400+i;
                }
                data.putIntArray("eotp_source_cells",pairs);
                var actual = new LinkedHashMap<Integer,SourceReading>();
                MmcrReadings.cells(data,(row,index) -> assertNull(actual.put(index,row)));
                if (mask==0) {
                    assertEquals(Map.of(0,new SourceReading(null,0,10000,Role.EMPTY_BANK)),actual);
                } else {
                    assertEquals(Integer.bitCount(mask),actual.size());
                    for (var slot : actual.entrySet()) {
                        int i = slot.getKey();
                        assertTrue((mask & (1<<i))!=0);
                        assertEquals(new SourceReading(SpecialSource.byState(i),400+i,10000,Role.STORAGE),slot.getValue());
                    }
                }
            }
        }
    }

    @Test void malformedOrUnrecognisedTypesDoNotGenerateFalseNormalRows() {
        var data = new CompoundTag();
        data.putInt("eotp_source_capacity",10000);
        for (var pairs : List.of(new int[]{123}, new int[]{Integer.MAX_VALUE,7},new int[]{})) {
            data.putIntArray("eotp_source_cells",pairs);
            MmcrReadings.cells(data,(row,n) -> fail("unexpected row"));
        }
    }
}
