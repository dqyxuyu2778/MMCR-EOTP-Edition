package cn.howxu.mmcr.compat.ars_nouveau.loaded;

import dev.eotp.core.compat.aurora.PortContents;
import dev.eotp.core.compat.aurora.SpecialSource;
import com.hollingsworth.arsnouveau.common.capability.SourceStorage;

/**
 * Single native source store shared by the port's internal and external views.
 *
 * @author howxu <dev@howxu.cn>
 */
public final class SourcePortStorage implements PortContents {
    private final SourceStorage storage;
    private final Runnable changed;

    public SourcePortStorage(Runnable changed) {
        this.changed = changed;
        storage = new SourceStorage(10_000, 10_000) {
            @Override
            public void onContentsChanged() {
                changed.run();
            }
        };
    }

    public int amount() {
        return storage.getSource();
    }

    public int capacity() {
        return specialType == null ? physicalCapacity() : 0;
    }

    public Object identity() {
        return storage;
    }

    public long move(long requested, boolean insert, boolean simulate) {
        long available = insert ? capacity() - amount() : amount();
        int bounded = (int) Math.min(Math.max(0L, requested), available);
        if (bounded <= 0) return 0L;
        return insert ? storage.receiveSource(bounded, simulate) : storage.extractSource(bounded, simulate);
    }

    /** Assigns NBT/sync state; this is not a transfer rollback operation. */
    public void setAmount(long amount) {
        int next = (int) Math.min(capacity(), Math.max(0L, amount));
        if (next == storage.getSource()) return;
        storage.setSource(next);
        changed.run();
    }

    // Ordinary and typed source are two views of the same physical capacity.
    private SpecialSource specialType;
    private int specialAmount;

    @Override public SpecialSource kind() { return specialType; }
    @Override public int physicalCapacity() { return storage.getSourceCapacity(); }
    @Override public int specialAmount() { return specialAmount; }
    @Override public boolean acceptsExternalSpecial() { return true; }

    @Override
    public void restoreSpecial(SpecialSource type, int amount) {
        specialAmount = type == null || amount() != 0 ? 0 : Math.clamp(amount, 0, physicalCapacity());
        specialType = specialAmount == 0 ? null : type;
    }

    @Override
    public int receive(SpecialSource type, long offered, boolean simulate) {
        if (type == null || amount() != 0 || specialType != null && specialType != type) return 0;
        int n = Math.clamp(offered, 0, physicalCapacity() - specialAmount);
        if (!simulate && n > 0) {
            restoreSpecial(type, specialAmount + n);
            changed.run();
        }
        return n;
    }

    @Override
    public int extract(SpecialSource type, long requested, boolean simulate) {
        if (type == null || specialType != type) return 0;
        int n = Math.clamp(requested, 0, specialAmount);
        if (!simulate && n > 0) {
            restoreSpecial(type, specialAmount - n);
            changed.run();
        }
        return n;
    }
}
