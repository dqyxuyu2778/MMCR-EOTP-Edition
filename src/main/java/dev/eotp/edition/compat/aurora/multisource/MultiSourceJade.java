package dev.eotp.edition.compat.aurora.multisource;

import dev.eotp.core.compat.aurora.jade.SourceBars;
import dev.eotp.edition.compat.aurora.jade.MmcrReadings;
import dev.eotp.core.EOTPCore;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;

@WailaPlugin
public final class MultiSourceJade implements IWailaPlugin {
    private static boolean available() {
        return ModList.get().isLoaded("ars_nouveau");
    }
    @Override public void register(IWailaCommonRegistration reg) {
        if (available()) reg.registerBlockDataProvider(Cells.INSTANCE, MultiSourceEntity.class);
    }
    @Override public void registerClient(IWailaClientRegistration reg) {
        if (available()) reg.registerBlockComponent(Cells.INSTANCE, MultiSource.Hatch.class);
    }
    private enum Cells implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
        INSTANCE;
        @Override public ResourceLocation getUid() { return EOTPCore.id("source_input_cells"); }
        @Override public void appendServerData(CompoundTag out, BlockAccessor accessor) {
            if (!(accessor.getBlockEntity() instanceof MultiSourceEntity hatch)) return;
            var bank = hatch.bank;
            int[] pairs = new int[bank.size() * 2];
            for (int i = 0; i < bank.size(); i++) {
                pairs[2*i] = bank.marker(i);
                pairs[2*i + 1] = bank.amount(i);
            }
            out.putIntArray("eotp_source_cells", pairs);
            out.putInt("eotp_source_capacity", bank.capacity());
        }
        @Override public void appendTooltip(ITooltip tip, BlockAccessor accessor, IPluginConfig config) {
            MmcrReadings.cells(accessor.getServerData(), (row, index) -> SourceBars.add(tip, row, index));
        }
    }
}
