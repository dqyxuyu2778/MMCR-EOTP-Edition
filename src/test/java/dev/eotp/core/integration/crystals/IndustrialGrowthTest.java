package dev.eotp.core.integration.crystals;

import dev.eotp.edition.integration.crystals.IndustrialGrowth;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.mmcrextra.api.enchant.IndustrialEnchanting;
import dev.mmcrextra.api.enchant.StatSnapshot;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises the actual vanilla recipe manager and canonical block states in an isolated test JVM. */
class IndustrialGrowthTest {
    private static final BlockPos CENTER = new BlockPos(15, 30, -1);
    private static final BlockPos ORIGIN = CENTER.west();
    private static Block first, second, third, normal, result, other;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("crystal_qa", path);
    }

    private static Block parent(String id) {
        var spec = new CrystalCatalog.Mother(id, "normal", null, id, id, null, null, "#445566",
                null, 5, null, 0, false);
        return Registry.register(BuiltInRegistries.BLOCK, id(id), new CrystalTypes.MotherBlock(spec));
    }

    @BeforeAll @SuppressWarnings("deprecation")
    static void fixtures() {
        if (first != null) return;
        SharedConstants.tryDetectVersion();
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        if (ModList.get() == null) ModList.of(List.of(), List.of());
        Bootstrap.bootStrap();
        var blocks = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        blocks.unfreeze();
        try {
            first = parent("prismarite");
            second = parent("aurora");
            third = parent("third");
            normal = Registry.register(blocks, id("normal"), new CrystalTypes.Mature("normal"));
            result = Registry.register(blocks, id("certus"), new CrystalTypes.Mature("certus"));
            other = Registry.register(blocks, id("other"), new CrystalTypes.Mature("other"));
        } finally {
            blocks.freeze();
        }
        var types = (MappedRegistry<RecipeType<?>>) BuiltInRegistries.RECIPE_TYPE;
        types.unfreeze();
        try {
            Registry.register(types, ResourceLocation.fromNamespaceAndPath("eotp_core", "crystal_infusion"),
                    new RecipeType<InfusionRecipe>() {});
            Registry.register(types, ResourceLocation.fromNamespaceAndPath("eotp_core", "crystal_depth_growth"),
                    new RecipeType<DepthGrowthRecipe>() {});
        } finally {
            types.freeze();
        }
    }

    private static DepthGrowthRecipe statRule(Block output, DepthGrowthRecipe.Stat stat) {
        return new DepthGrowthRecipe(first, Optional.empty(), Integer.MIN_VALUE, Integer.MAX_VALUE,
                output, 0.1, Optional.of(new DepthGrowthRecipe.Enchanting(stat, 100)));
    }

    @Test void extendedGrowthUsesTheSharedCodecAndFailsClosedWithoutExtra() {
        var access = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var ops = access.createSerializationContext(JsonOps.INSTANCE);
        var enabled = DepthGrowthRecipe.codec(DepthGrowthRecipe.requirementsCodec(IndustrialGrowth.Provider.INSTANCE)).codec();
        var missing = DepthGrowthRecipe.codec(DepthGrowthRecipe.requirementsCodec(null)).codec();
        var old = statRule(result, DepthGrowthRecipe.Stat.QUANTA);
        var data = enabled.encodeStart(ops, old).getOrThrow().getAsJsonObject();
        assertFalse(data.has("requirements"));
        assertEquals(old, missing.parse(ops, data).getOrThrow());
        data.add("requirements", JsonParser.parseString("""
                {"crystal_qa:entropy":{"min":-10.5,"max":-4},"crystal_qa:balance":{"exact":0}}
                """));
        assertTrue(missing.parse(ops, data).error().isPresent(), "never silently drop an unsupported condition");
        var rule = enabled.parse(ops, data).getOrThrow();
        var net = ByteBufCodecs.fromCodecWithRegistries(enabled);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
        try {
            net.encode(buffer, rule);
            assertEquals(rule, net.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally { buffer.release(); }

        data.add("requirements", JsonParser.parseString("""
                {"crystal_qa:entropy":{"min":3,"max":-3}}
                """));
        assertTrue(enabled.parse(ops, data).error().isPresent());
        assertFalse(rule.matches(new DepthGrowthRecipe.Site(first, 20, new DepthGrowthRecipe.Shelves(100, 0)), null));
        for (double v : new double[]{-11, -10.5, -7.25, -4, -3.99}) {
            var snapshot = new StatSnapshot(true, Map.of(IndustrialEnchanting.QUANTA, 100.0,
                    id("entropy"), v, id("balance"), 0.0));
            assertEquals(v >= -10.5 && v <= -4, rule.matches(new DepthGrowthRecipe.Site(first, 20,
                    IndustrialGrowth.sample(snapshot)), null));
        }
        var unsupported = new StatSnapshot(true, Map.of(IndustrialEnchanting.QUANTA, 100.0, id("entropy"), -4.0));
        assertFalse(rule.matches(new DepthGrowthRecipe.Site(first, 20, IndustrialGrowth.sample(unsupported)), null));
        var lowQuanta = new StatSnapshot(true, Map.of(IndustrialEnchanting.QUANTA, 99.9999999,
                id("entropy"), -4.0, id("balance"), 0.0));
        assertFalse(rule.matches(new DepthGrowthRecipe.Site(first, 20, IndustrialGrowth.sample(lowQuanta)), null));
    }

    @Test void unsupportedNativeStatIsNotZeroAndRejectedOutcomesDoNotTakeTheRoll() {
        var forbidden = new DepthGrowthRecipe(first, Optional.empty(), -100, 99, result, 1,
                Optional.of(new DepthGrowthRecipe.Enchanting(DepthGrowthRecipe.Stat.QUANTA, 0)));
        var fallback = new DepthGrowthRecipe(first, Optional.empty(), -100, 99, other, 1, Optional.empty());
        var restricted = new StatSnapshot(true, Map.of(IndustrialEnchanting.ARCANA, 8.0));
        var site = new DepthGrowthRecipe.Site(first, 20, IndustrialGrowth.sample(restricted));
        assertFalse(forbidden.matches(site, null));
        var zero = new StatSnapshot(true, Map.of(IndustrialEnchanting.QUANTA, 0.0));
        assertTrue(forbidden.matches(new DepthGrowthRecipe.Site(first, 20, IndustrialGrowth.sample(zero)), null));
        assertNull(IndustrialGrowth.sample(StatSnapshot.EMPTY));
        var actual = RandomSource.create(483);
        var expected = RandomSource.create(483);
        assertSame(normal, DepthGrowthRecipe.choose(List.of(forbidden), site, null, normal, actual));
        assertSame(other, DepthGrowthRecipe.choose(List.of(forbidden, fallback), site, null, normal, actual));
        expected.nextDouble();
        assertEquals(expected.nextLong(), actual.nextLong());
    }

}
