package dev.eotp.edition.compat.aurora.jade;

import dev.eotp.core.compat.aurora.jade.SourceReading;
import dev.eotp.core.compat.aurora.SpecialSource;
import dev.eotp.core.compat.aurora.jade.SourceReading.Role;
import java.util.function.BiConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** MMCR ports retain their original data providers and visibility settings. */
public final class MmcrReadings {
    public static SourceReading single(CompoundTag data) {
        if (!data.contains("mmcr_source")) return null;
        CompoundTag tag = data.getCompound("mmcr_source");
        int capacity = tag.getInt("capacity");
        if (capacity <= 0 || !tag.contains("amount") || tag.getInt("amount") < 0) return null;
        var kind = tag.contains("eotp_source_id")
                ? SpecialSource.byId(ResourceLocation.tryParse(tag.getString("eotp_source_id"))) : null;
        if (kind == null && (tag.contains("eotp_kind") || tag.contains("eotp_source_id"))) return null;
        return new SourceReading(kind, tag.getInt("amount"), capacity, Role.STORAGE);
    }

    public static void cells(CompoundTag data, BiConsumer<SourceReading,Integer> sink) {
        int[] pairs = data.getIntArray("eotp_source_cells");
        int capacity = data.getInt("eotp_source_capacity");
        if (capacity <= 0 || pairs.length < 2 || (pairs.length & 1) != 0) return;
        boolean occupied = false;
        for (int i = 0; i < pairs.length; i += 2) {
            if (pairs[i+1] <= 0) continue;
            occupied = true;
            var kind = SpecialSource.byState(pairs[i]);
            if (kind == null && pairs[i] != 0) continue;
            sink.accept(new SourceReading(kind, pairs[i+1], capacity, Role.STORAGE), i / 2);
        }
        if (!occupied) sink.accept(new SourceReading(null, 0, capacity, Role.EMPTY_BANK), 0);
    }

    private MmcrReadings() {}
}
