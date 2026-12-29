package dev.eotp.edition.integration.crystals;

import dev.eotp.core.integration.crystals.DepthGrowthRecipe;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import dev.mmcrextra.api.enchant.EnchantText;
import dev.mmcrextra.api.enchant.IndustrialEnchanting;
import dev.mmcrextra.api.enchant.NativeShelfScanner;
import dev.mmcrextra.api.enchant.StatRequirements;
import dev.mmcrextra.api.enchant.StatSnapshot;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/** Bound only with Extra. All candidate outcomes for one bud see the same immutable scan. */
public record IndustrialGrowth(StatRequirements limits) implements DepthGrowthRecipe.Requirements {
    public enum Provider implements DepthGrowthRecipe.IndustrialProvider {
        INSTANCE;
        @Override public Codec<DepthGrowthRecipe.Requirements> codec() {
            return IndustrialGrowth.codec();
        }
        @Override public DepthGrowthRecipe.Shelves read(ServerLevel level, BlockPos pos) {
            return sample(NativeShelfScanner.scan(level, pos, pos).snapshot());
        }
    }

    static Codec<DepthGrowthRecipe.Requirements> codec() {
        return StatRequirements.CODEC.validate(value -> value.isEmpty()
                ? DataResult.error(() -> "Empty crystal requirements, omit the field instead")
                : DataResult.success(value)).xmap(IndustrialGrowth::new, value -> ((IndustrialGrowth) value).limits);
    }

    public static DepthGrowthRecipe.Shelves sample(StatSnapshot stats) {
        if (!stats.valid()) return null;
        return new DepthGrowthRecipe.Shelves(nativeValue(stats, IndustrialEnchanting.QUANTA),
                nativeValue(stats, IndustrialEnchanting.ARCANA), new Reading(stats));
    }

    private static float nativeValue(StatSnapshot stats, ResourceLocation id) {
        return stats.supports(id) ? (float) stats.value(id) : 0;
    }

    private record Reading(StatSnapshot snapshot) implements DepthGrowthRecipe.IndustrialReading {
        @Override public boolean met(DepthGrowthRecipe.Enchanting legacy) {
            var id = legacy.stat() == DepthGrowthRecipe.Stat.QUANTA
                    ? IndustrialEnchanting.QUANTA : IndustrialEnchanting.ARCANA;
            return snapshot.supports(id) && snapshot.value(id) >= legacy.minimum();
        }
    }

    @Override public boolean met(DepthGrowthRecipe.Shelves shelves) {
        return shelves != null && shelves.industrial() instanceof Reading reading && limits.matches(reading.snapshot);
    }

    @Override public int size() { return limits.ranges().size(); }

    @Override public List<Component> compactLines() {
        var data = IndustrialEnchanting.client();
        var ranges = limits.ranges();
        var lines = new ArrayList<Component>(ranges.size());
        for (var id : EnchantText.ordered(data, ranges.keySet())) {
            var amount = EnchantText.compactBounds(data, id, ranges.get(id));
            lines.add(EnchantText.onPanel(EnchantText.name(data, id).append(" ").append(amount)));
        }
        return lines;
    }

    @Override public List<Component> lines() {
        var ranges = limits.ranges();
        var lines = new ArrayList<Component>(ranges.size());
        for (var id : EnchantText.ordered(ranges.keySet()))
            lines.add(EnchantText.required(id, ranges.get(id)));
        return lines;
    }
}
