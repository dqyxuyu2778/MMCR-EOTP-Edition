package dev.eotp.edition.integration.mining.client;

import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GravititeParallelHintTest {
    @Test void onlyTheInvertedBlockGetsBlueParallelHints() {
        assertTrue(GravititeParallelHint.matches(ResourceLocation.parse("kubejs:inverted_enchanted_gravitite")));
        for (String other : new String[]{"aether:enchanted_gravitite", "kubejs:gravitite_tractor", "aether:inverted_enchanted_gravitite"}) {
            assertFalse(GravititeParallelHint.matches(ResourceLocation.parse(other)));
        }
        for (boolean concise : new boolean[]{false,true}) {
            var tip = GravititeParallelHint.hint(concise);
            assertEquals(0x82D5FF,tip.getStyle().getColor().getValue());
            assertEquals((concise ? "gui" : "tooltip")+".eotp_core.gravitite_parallel",
                    ((TranslatableContents)tip.getContents()).getKey());
        }
    }

    @Test void botanicalUpgradeHintsUseTheirOwnKeysAndTextureColors() {
        for (boolean concise : new boolean[]{false, true}) {
            checkHint("briny_baron_block", "briny_baron_parallel", 0x75DBDC, concise);
            checkHint("discidia_gem_block", "discidia_parallel", 0xFF9574, concise);
            checkHint("inverted_enchanted_gravitite", "gravitite_parallel", 0x82D5FF, concise);
            for (String other : new String[]{"botania:terrasteel_block", "kubejs:discidia_gem",
                    "kubejs:briny_baron_ingot", "eotp_core:briny_baron_block", "kubejs:hallowed_block"}) {
                assertFalse(GravititeParallelHint.matches(ResourceLocation.parse(other)));
                assertNull(GravititeParallelHint.hint(ResourceLocation.parse(other), concise));
            }
        }
    }

    private static void checkHint(String block, String suffix, int color, boolean concise) {
        var id = ResourceLocation.fromNamespaceAndPath("kubejs", block);
        assertTrue(GravititeParallelHint.matches(id));
        var text = GravititeParallelHint.hint(id, concise);
        assertNotNull(text);
        assertEquals(color, text.getStyle().getColor().getValue());
        assertEquals((concise ? "gui." : "tooltip.") + "eotp_core." + suffix,
                ((TranslatableContents) text.getContents()).getKey());
    }
}
