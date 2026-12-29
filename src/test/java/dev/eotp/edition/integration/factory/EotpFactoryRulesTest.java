package dev.eotp.edition.integration.factory;

import cn.howxu.mmcr.api.machine.FactoryThreadSpec;
import dev.mmcrextra.api.factory.FactoryRules;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EotpFactoryRulesTest {
    @Test void allSixDedicatedMachinesRestoreTheirNamedLanesWithoutASecondScheduler() {
        EotpFactoryRules.Refiners.register();
        EotpFactoryRules.Stone.register();
        EotpFactoryRules.Spiritus.register();
        names("hymn_refiner", "spirit", "soul");
        names("aercloud_generator", "blue_aercloud", "golden_aercloud", "aersmog", "sterling_aercloud");
        names("aether_coke_oven", "altar_fuel");
        names("stone_generator", "granite", "diorite", "andesite", "obsidian", "magma_block");
        names("otherworld_stone_generator", "aurora");
        assertEquals(30, FactoryRules.threads(id("spiritus_extractor"), List.of()).size());
        assertEquals(3, FactoryRules.limit(id("hymn_refiner"), 16));
        assertEquals(2, FactoryRules.limit(id("hymn_refiner"), 2));
        assertFalse(FactoryRules.registered(id("hymn_steam_module")));
        assertFalse(FactoryRules.registered(id("vein_excavator")));
        assertFalse(FactoryRules.registered(ResourceLocation.parse("other:stone_generator")));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("kubejs", path);
    }

    private static void names(String machine, String... names) {
        var list = FactoryRules.threads(id(machine), List.of());
        assertEquals(List.of(names), list.stream().map(FactoryThreadSpec::name).toList());
        assertTrue(list.stream().allMatch(s -> s.recipeIds().size() == 1));
        assertSame(list, FactoryRules.threads(id(machine), List.of()));
    }
}
