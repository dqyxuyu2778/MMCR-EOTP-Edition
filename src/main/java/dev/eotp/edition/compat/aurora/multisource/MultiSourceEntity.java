package dev.eotp.edition.compat.aurora.multisource;

import cn.howxu.mmcr.api.capability.CapabilitySnapshot;
import cn.howxu.mmcr.internal.tile.IOPortBlockEntity;
import cn.howxu.mmcr.util.IOType;
import com.hollingsworth.arsnouveau.api.source.ISourceTile;
import com.hollingsworth.arsnouveau.api.source.ISpecialSourceProvider;
import com.hollingsworth.arsnouveau.api.source.SourceManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

public final class MultiSourceEntity extends IOPortBlockEntity implements ISpecialSourceProvider {
    private final MultiSource tier;
    final SourceBank bank;
    private CapabilitySnapshot capabilities;
    private boolean restoring;

    MultiSourceEntity(MultiSource tier, BlockPos pos, BlockState state) {
        super(tier.entityType.get(), pos, state);
        this.tier = tier;
        bank = new SourceBank(tier.size, this::changed);
    }

    @Override public IOType ioType() { return IOType.INPUT; }
    @Override public MultiSource kind() { return tier; }
    @Override public CapabilitySnapshot capabilitySnapshot() {
        if (capabilities == null) {
            capabilities = new CapabilitySnapshot(tier.bindings().stream().map(this::createCapability).toList());
        }
        return capabilities;
    }
    private void changed() {
        if (restoring) return;
        markAutoIOCacheDirty();
        notifyStorageChanged();
        notifyControllerOfInputChange();
    }
    @Override public boolean isValid() {
        return level != null && !level.isClientSide() && !isRemoved()
                && level.hasChunkAt(worldPosition) && level.getBlockEntity(worldPosition) == this;
    }
    @Override public ISourceTile getSource() { return bank.legacy; }
    @Override public BlockPos getCurrentPos() { return worldPosition; }
    @Override public void onLoad() {
        super.onLoad();
        initializeAvailabilityBaseline();
        if (level != null && !level.isClientSide()) SourceManager.INSTANCE.addInterface(level, this);
    }
    private void detach() {
        if (level != null && !level.isClientSide()) SourceManager.INSTANCE.getSetForLevel(level).remove(this);
    }
    @Override public void onChunkUnloaded() { detach(); super.onChunkUnloaded(); }
    @Override public void setRemoved() { detach(); super.setRemoved(); }
    @Override public void onBlockRemoved() { detach(); super.onBlockRemoved(); }

    @Override protected void saveAdditional(CompoundTag out, HolderLookup.Provider registries) {
        super.saveAdditional(out, registries);
        out.put("source_cells", bank.save());
    }
    @Override protected void loadAdditional(CompoundTag in, HolderLookup.Provider registries) {
        beginLoadingAdditional();
        restoring = true;
        try {
            super.loadAdditional(in, registries);
            bank.load(in.getCompound("source_cells"));
        } finally {
            restoring = false;
            endLoadingAdditional();
            initializeAvailabilityBaseline();
        }
    }
}
