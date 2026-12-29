package dev.eotp.edition.integration.crystals;

import dev.eotp.core.integration.crystals.ExperienceMotherJade;
import dev.mmcrextra.api.enchant.EnchantText;
import dev.mmcrextra.api.enchant.IndustrialEnchanting;
import dev.mmcrextra.api.enchant.NativeShelfScanner;
import dev.mmcrextra.api.enchant.StatSnapshot;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/** Only resolved when both Jade and the shelf API are present. */
public enum IndustrialDisplay implements ExperienceMotherJade.Extension {
    INSTANCE;

    @Override public long version() { return IndustrialEnchanting.client().version(); }
    @Override public long serverVersion() { return IndustrialEnchanting.server().version(); }

    @Override public boolean sample(ServerLevel level, net.minecraft.core.BlockPos pos, CompoundTag row) {
        var result = NativeShelfScanner.scan(level, pos, pos);
        var stats = result.snapshot();
        if (!stats.valid() || stats.values().isEmpty()) return false;
        row.put("snapshot", stats.save());
        if (stats.supports(IndustrialEnchanting.ETERNA) && stats.supports(IndustrialEnchanting.QUANTA)
                && stats.supports(IndustrialEnchanting.ARCANA)) row.putInt("clues", result.nativeStats().clues());
        return true;
    }

    @Override public void describe(CompoundTag row, List<Component> header, List<Component> details) {
        var stats = StatSnapshot.load(row.getCompound("snapshot"));
        if (!stats.valid()) return;
        var eterna = IndustrialEnchanting.ETERNA;
        var quanta = IndustrialEnchanting.QUANTA;
        var arcana = IndustrialEnchanting.ARCANA;
        boolean complete = stats.supports(eterna) && stats.supports(quanta) && stats.supports(arcana);
        if (complete) ExperienceMotherJade.nativeLines(header, (float) stats.value(eterna), (float) stats.value(quanta),
                (float) stats.value(arcana), row.getInt("clues"));
        for (var id : EnchantText.ordered(stats.values().keySet())) {
            if (id.equals(eterna) || id.equals(quanta) || id.equals(arcana)) {
                if (!complete) header.add(EnchantText.current(id, stats.value(id)));
            } else {
                details.add(EnchantText.current(id, stats.value(id)));
            }
        }
    }
}
