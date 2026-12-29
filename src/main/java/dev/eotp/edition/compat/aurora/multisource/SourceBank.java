package dev.eotp.edition.compat.aurora.multisource;

import cn.howxu.mmcr.compat.ars_nouveau.loaded.SourcePortStorage;
import com.hollingsworth.arsnouveau.api.source.ISourceCap;
import com.hollingsworth.arsnouveau.api.source.ISourceTile;
import dev.eotp.core.compat.aurora.PortContents;
import dev.eotp.core.compat.aurora.SpecialSource;
import dev.eotp.core.compat.aurora.SpecialSourcePort;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.function.ObjIntConsumer;

/** Stable MMCR stores, a single fill-only Ars capability, and one cell per source kind. */
final class SourceBank implements ISourceCap, SpecialSourcePort {
    private static final String ORDINARY = "ars_nouveau:source";
    private final SourcePortStorage[] cells;

    SourceBank(int size, Runnable changed) {
        cells = new SourcePortStorage[size];
        for (int i = 0; i < size; i++) cells[i] = new SourcePortStorage(changed);
    }

    int size() { return cells.length; }
    SourcePortStorage cell(int i) { return cells[i]; }
    private PortContents typed(int i) { return (PortContents)(Object) cells[i]; }
    int capacity() { return typed(0).physicalCapacity(); }
    int amount(int i) { return cells[i].amount() + typed(i).specialAmount(); }
    int marker(int i) {
        SpecialSource type = typed(i).kind();
        return type == null ? 0 : type.jarState;
    }

    // Ordinary source has no special type. An occupied cell always wins over an earlier empty one.
    private int find(SpecialSource type, boolean allowEmpty) {
        int empty = -1;
        for (int i = 0; i < size(); i++) {
            if (amount(i) != 0) {
                if (typed(i).kind() == type) return i;
            } else if (allowEmpty && empty < 0) empty = i;
        }
        return empty;
    }

    @Override public int receiveSource(int amount, boolean simulate) {
        int i = find(null, true);
        return i < 0 ? 0 : (int) cells[i].move(amount, true, simulate);
    }
    @Override public int getSource() {
        int i = find(null, false);
        return i < 0 ? 0 : cells[i].amount();
    }
    @Override public int getSourceCapacity() { return find(null, true) < 0 ? 0 : capacity(); }
    @Override public int getMaxReceive() { return getSourceCapacity(); }
    @Override public boolean canReceive() { return getSourceCapacity() > 0; }
    @Override public boolean canAcceptSource(int amount) { return receiveSource(amount, true) > 0; }
    @Override public int extractSource(int amount, boolean simulate) { return 0; }
    @Override public int getMaxExtract() { return 0; }
    @Override public boolean canExtract() { return false; }
    @Override public boolean canProvideSource(int amount) { return false; }
    @Override public void setSource(int amount) {}
    @Override public void setMaxSource(int amount) {}

    @Override public SpecialSource kind() { return null; }
    @Override public int specialAmount() {
        int total = 0;
        for (int i = 0; i < size(); i++) total += typed(i).specialAmount();
        return total;
    }
    @Override public void forEachSpecial(ObjIntConsumer<SpecialSource> visitor) {
        for (int i = 0; i < size(); i++) typed(i).forEachSpecial(visitor);
    }
    @Override public boolean acceptsExternalSpecial() { return true; }
    @Override public int receive(SpecialSource type, long amount, boolean simulate) {
        if (type == null || amount <= 0) return 0;
        int i = find(type, true);
        return i < 0 ? 0 : typed(i).receive(type, amount, simulate);
    }
    @Override public int extract(SpecialSource type, long amount, boolean simulate) { return 0; }

    // Mirror MMCR's input-only LegacySourceTile. The source manager can keep this view across refills.
    final ISourceTile legacy = new ISourceTile() {
        @Override public int getTransferRate() { return 0; }
        @Override public boolean canAcceptSource() { return getMaxSource() > 0; }
        @Override public boolean canProvideSource() { return false; }
        @Override public int getSource() { return 0; }
        @Override public int getMaxSource() { return getSourceCapacity() - SourceBank.this.getSource(); }
        @Override public int setSource(int amount) { return 0; }
        @Override public int addSource(int amount) { receiveSource(amount, false); return 0; }
        @Override public int addSource(int amount, boolean simulate) { return receiveSource(amount, simulate); }
        @Override public int removeSource(int amount) { return 0; }
        @Override public int removeSource(int amount, boolean simulate) { return 0; }
    };

    CompoundTag save() {
        var tag = new CompoundTag();
        for (int i = 0; i < size(); i++) {
            if (amount(i) <= 0) continue;
            var cell = new CompoundTag();
            SpecialSource type = typed(i).kind();
            cell.putString("type", type == null ? ORDINARY : type.id.toString());
            cell.putInt("amount", amount(i));
            tag.put(Integer.toString(i), cell);
        }
        return tag;
    }

    void load(CompoundTag tag) {
        for (int i = 0; i < size(); i++) {
            typed(i).restoreSpecial(null, 0);
            cells[i].setAmount(0);
        }
        for (int i = 0; i < size(); i++) {
            var cell = tag.getCompound(Integer.toString(i));
            int amount = cell.getInt("amount");
            if (amount <= 0) continue;
            String id = cell.getString("type");
            if (ORDINARY.equals(id)) {
                if (find(null, false) < 0) cells[i].setAmount(amount);
            } else {
                var type = SpecialSource.byId(ResourceLocation.tryParse(id));
                if (type != null && find(type, false) < 0) typed(i).restoreSpecial(type, amount);
            }
        }
    }
}
