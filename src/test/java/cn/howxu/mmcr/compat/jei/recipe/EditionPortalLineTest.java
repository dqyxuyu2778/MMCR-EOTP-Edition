package cn.howxu.mmcr.compat.jei.recipe;

import cn.howxu.mmcr.test.TestBootstrap;
import dev.mmcrextra.botania.PortalCondition;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EditionPortalLineTest {
    @BeforeAll static void bootstrap() throws Exception {
        TestBootstrap.bootstrap();
    }

    @Test void standalonePortalConditionIsNotMistakenForWeatherOrBiome() {
        for (boolean continuous : new boolean[]{true, false}) {
            var line = new EnvironmentRecipeLine(new PortalCondition(16, continuous));
            var details = line.tooltip(false, null);
            assertSame(details, line.tooltip(true, null));
            assertEquals(3, details.size());
            assertEquals("jei.mmcr_extra.alfheim.open", ((TranslatableContents) line.label().getContents()).getKey());
            var radius = (TranslatableContents) details.get(1).getContents();
            assertEquals("jei.mmcr_extra.alfheim.radius", radius.getKey());
            assertEquals(16, radius.getArgs()[0]);
            assertEquals("jei.mmcr_extra.alfheim." + (continuous ? "keep" : "start"),
                    ((TranslatableContents) details.get(2).getContents()).getKey());
        }
    }
}
