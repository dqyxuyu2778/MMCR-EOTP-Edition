package dev.eotp.edition.integration.factory;

import cn.howxu.mmcr.api.machine.FactoryThreadSpec;
import dev.eotp.core.integration.refiner.AercloudThreads;
import dev.eotp.core.integration.refiner.AetherCokeOven;
import dev.eotp.core.integration.refiner.HymnRefiner;
import dev.eotp.edition.integration.spiritus.SpiritusExtractor;
import dev.eotp.edition.integration.stone.StoneGenerator;
import dev.mmcrextra.api.factory.FactoryPolicy;
import dev.mmcrextra.api.factory.FactoryRules;
import java.util.List;
import java.util.Set;
import net.neoforged.fml.ModList;

/** The entry point requires MMCR, MMCR Extra and KubeJS. Load each optional integration on demand. */
public final class EotpFactoryRules {
    private EotpFactoryRules() {}

    public static void register() {
        var mods = ModList.get();
        if (mods.isLoaded("aether") && mods.isLoaded("ars_nouveau")) Refiners.register();
        if (mods.isLoaded("aether") && mods.isLoaded("deep_aether") && mods.isLoaded("theaurorian")) Stone.register();
        if (mods.isLoaded("neovitae")) Spiritus.register();
    }

    static final class Refiners {
        static void register() {
            var named = HymnRefiner.LANES.stream().skip(1)
                    .map(name -> new FactoryThreadSpec(name, List.of(HymnRefiner.recipe(name)))).toList();
            FactoryRules.machine(HymnRefiner.ID).limit(HymnRefiner.LANES.size()).fallbackThreads(named)
                    .pool(HymnRefiner.ID, FactoryPolicy.builder()
                            .baseRecipes(Set.of(HymnRefiner.recipe("material")), false).build()).register();

            // Player-created cloud lanes retain MMCR's own filters.
            FactoryRules.machine(AercloudThreads.ID).fallbackThreads(AercloudThreads.EXTRA)
                    .pool(AercloudThreads.ID, FactoryPolicy.builder()
                            .baseRecipes(Set.of(AercloudThreads.COLD), true).build()).register();

            FactoryRules.machine(AetherCokeOven.ID).fallbackThreads(AetherCokeOven.EXTRA)
                    .pool(AetherCokeOven.ID, FactoryPolicy.builder()
                            .candidates((lane, recipe) -> AetherCokeOven.accepts(lane, recipe.id())).build()).register();
        }
    }

    static final class Stone {
        static void register() {
            for (var kind : StoneGenerator.values()) {
                FactoryRules.machine(kind.id).fallbackThreads(kind.cores)
                        .pool(kind.id, FactoryPolicy.builder().baseRecipes(Set.of(kind.lanes.getFirst().recipe()), false)
                                .select(kind.selector()).require(kind::hasOutputSpace).build())
                        .pauseWhen(owner -> !kind.read(owner).enabled()).register();
            }
        }
    }

    static final class Spiritus {
        static void register() {
            var id = SpiritusExtractor.MACHINE;
            FactoryRules.machine(id).fallbackThreads(SpiritusExtractor.CORES)
                    .pool(id, FactoryPolicy.builder().baseRecipes(Set.of(SpiritusExtractor.recipe(1)), false)
                            .select(SpiritusExtractor::selection)
                            .require(SpiritusExtractor::admits).pattern((owner, recipe) -> false).build())
                    .wakeOnOutputWhen(owner -> SpiritusExtractor.selection(owner) != null).register();
        }
    }
}
