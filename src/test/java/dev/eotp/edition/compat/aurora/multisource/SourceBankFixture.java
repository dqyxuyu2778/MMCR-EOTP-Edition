package dev.eotp.edition.compat.aurora.multisource;

import cn.howxu.mmcr.compat.ars_nouveau.loaded.SourcePortStorage;
import dev.eotp.core.compat.aurora.SpecialSource;
import java.util.List;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

/** Uses the actual input-only bank and its encoded cells, without making the production class public. */
public final class SourceBankFixture {
    private SourceBankFixture() {}

    public static List<SourcePortStorage> reload(int size, int ordinary, List<SpecialSource> kinds) {
        var bank = new SourceBank(size, () -> {});
        assertEquals(ordinary, bank.receiveSource(ordinary, false));
        for (int i = 0; i < kinds.size(); i++) {
            assertEquals(101 + i, bank.receive(kinds.get(i), 101 + i, false));
            assertEquals(0, bank.extract(kinds.get(i), 1, false));
        }
        assertEquals(0, bank.extractSource(1, false));
        var tag = bank.save();
        if (ordinary > 0) assertEquals("ars_nouveau:source", tag.getCompound("0").getString("type"));
        for (int i = 0; i < kinds.size(); i++) {
            var cell = tag.getCompound(Integer.toString((ordinary > 0 ? 1 : 0) + i));
            assertEquals(kinds.get(i).id.toString(), cell.getString("type"));
            assertEquals(101 + i, cell.getInt("amount"));
        }
        var restored = new SourceBank(size, () -> {});
        restored.load(tag);
        assertEquals(tag, restored.save());
        return IntStream.range(0, restored.size()).mapToObj(restored::cell).toList();
    }
}
