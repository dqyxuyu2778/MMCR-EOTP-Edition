package dev.eotp.core.integration.mining;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class MinerCompletionTest {
    @Test void removedDrillCanBeReplacedAfterFailedDeliveryAndReload() {
        var receipt = new CompoundTag();
        assertFalse(MinerCompletion.settleOnce(receipt, () -> false));
        assertFalse(receipt.getBoolean("eotpDrillPaid"));
        var restored = receipt.copy();
        var wear = new AtomicInteger();
        assertTrue(MinerCompletion.settleOnce(restored, () -> {
            assertFalse(MinerCompletion.settleOnce(restored, () -> fail("reentrant wear")));
            return wear.addAndGet(3) == 3;
        }));
        assertTrue(MinerCompletion.settleOnce(restored.copy(), () -> fail("duplicate wear")));
        assertEquals(3, wear.get());
    }

    @Test void unknownCallbackEffectsAreNeverBlindlyDebitedAgain() {
        var receipt = new CompoundTag();
        assertThrows(IllegalStateException.class, () -> MinerCompletion.settleOnce(receipt, () -> {
            throw new IllegalStateException("lost notification");
        }));
        assertFalse(MinerCompletion.settleOnce(receipt.copy(), () -> fail("uncertain debit was replayed")));
    }
}
