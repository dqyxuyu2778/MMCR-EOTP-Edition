package dev.eotp.edition.client;

import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.requirement.RequirementHandlerRegistry;
import cn.howxu.mmcr.compat.ars_nouveau.SourceRequirement;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import dev.mmcrextra.api.client.jei.RecipePages;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class MmcrRecipePagesTest {
    private static final ResourceLocation TREE = id("world_tree");
    private static final ResourceLocation WHEEL = id("vein_excavator");
    private static final ResourceLocation METEOR = id("aether_meteor");
    private static final ResourceLocation SPIRITUS = id("spiritus_extractor");
    private static final ResourceLocation ALTAR = id("hymn_refiner/altar_fuel");
    private static final ResourceLocation COKE = id("aether_coke_oven/altar_fuel");

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("kubejs", path);
    }

    @BeforeAll static void bootstrap() {
        if (net.neoforged.fml.loading.LoadingModList.get() == null)
            net.neoforged.fml.loading.LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        if (net.neoforged.fml.ModList.get() == null) net.neoforged.fml.ModList.of(List.of(), List.of());
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @AfterEach void clear() {
        MmcrRecipePages.uninstall();
    }

    @Test void noImplicitSkinOrMachineWideFuelPageAcrossAllOptionalModCombinations() {
        var mods = List.of("kubejs", "ldlib2", "neovitae", "ponder", "revelationary",
                "immersiveengineering", "aether", "ars_nouveau");
        for (int mask = 0; mask < (1 << mods.size()); mask++) {
            var loaded = new java.util.HashSet<String>();
            for (int i = 0; i < mods.size(); i++) if ((mask & (1 << i)) != 0) loaded.add(mods.get(i));
            MmcrRecipePages.install(loaded::contains);
            boolean panels = loaded.containsAll(Set.of("kubejs", "ldlib2"));
            boolean sky = panels && loaded.contains("revelationary");
            boolean spirit = panels && loaded.contains("neovitae");
            boolean fuels = loaded.containsAll(Set.of("kubejs", "aether", "ars_nouveau"));
            var layouts = new java.util.HashSet<ResourceLocation>();
            layouts.add(TREE);
            if (loaded.contains("immersiveengineering")) layouts.add(WHEEL);
            if (sky && loaded.contains("ponder")) layouts.add(METEOR);
            if (spirit) layouts.add(SPIRITUS);
            for (var pool : List.of(id("stone_generator"), id("otherworld_stone_generator"))) {
                if (panels) layouts.add(pool);
                assertEquals(panels, RecipePages.page(pool, pool.withSuffix("/recipe")) != null);
            }
            assertEquals(layouts, RecipePages.layouts().keySet());
            assertEquals(spirit, RecipePages.page(SPIRITUS, SPIRITUS.withSuffix("/raw")) != null);
            assertEquals(sky, RecipePages.page(METEOR, METEOR.withSuffix("/call")) != null);
            assertEquals(sky, RecipePages.page(METEOR, METEOR.withSuffix("/meteor_core")) != null);
            assertEquals(fuels, RecipePages.page(id("hymn_altar_module"), ALTAR) != null);
            assertEquals(fuels, RecipePages.page(id("aether_coke_oven"), COKE) != null);
            for (var path : List.of("twilight", "aurorian", "machine_void")) {
                assertEquals(fuels, RecipePages.illustration(id("hymn_drive/" + path)) != null);
            }
            assertNull(RecipePages.illustration(COKE));
            for (var pool : List.of(TREE, WHEEL, id("hymn_altar_module"), id("aether_coke_oven"),
                    id("mechanical_elven_gateway"), id("mechanical_terra_plate"), id("enrichment_chamber"),
                    id("particle_separator"), id("stormflash_electric_furnace"), id("reservoir_drill"),
                    ResourceLocation.parse("example:stone_generator"))) {
                assertNull(RecipePages.page(pool, pool.withSuffix("/ordinary")));
            }
        }
    }

    @Test void missingLdLibLeavesItsPagesNativeWithoutHidingWorldTree() {
        MmcrRecipePages.install(Set.of("kubejs", "neovitae", "revelationary", "ponder")::contains);
        assertNull(RecipePages.page(SPIRITUS, SPIRITUS.withSuffix("/raw")));
        assertNull(RecipePages.page(METEOR, METEOR.withSuffix("/call")));
        assertNotNull(RecipePages.layout(TREE));
    }

    @Test void layoutBoundsAndMissingAddonsDoNotOverrideOrdinaryPages() {
        MmcrRecipePages.install(mod -> false);
        var tree = RecipePages.layout(TREE);
        assertEquals(206, tree.height(150));
        assertEquals(220, tree.height(220));
        assertEquals(168, tree.width(168));
        assertNull(RecipePages.layout(WHEEL));
        assertNull(RecipePages.page(SPIRITUS, SPIRITUS.withSuffix("/raw")));
        assertNull(RecipePages.page(METEOR, METEOR.withSuffix("/call")));
        assertNull(RecipePages.page(id("hymn_altar_module"), ALTAR));
        assertNull(RecipePages.layout(ResourceLocation.parse("other:world_tree")));
        assertNull(RecipePages.page(TREE, id("ordinary")));
    }

    @Test void exactFuelsFollowTheirModuleAndModGates() {
        MmcrRecipePages.install(Set.of("ldlib2", "kubejs", "aether")::contains);
        assertNull(RecipePages.page(id("hymn_altar_module"), ALTAR));
        MmcrRecipePages.install(Set.of("ldlib2", "kubejs", "aether", "ars_nouveau")::contains);
        var view = RecipePages.page(id("hymn_altar_module"), ALTAR);
        assertNotNull(view);
        assertSame(view, RecipePages.page(id("aether_coke_oven"), COKE));
        assertNull(RecipePages.page(id("aether_coke_oven"), id("aether_coke_oven/steel")));
        assertNull(RecipePages.page(id("hymn_steam_module"), id("hymn_refiner/steam_fuel")));
        MmcrRecipePages.uninstall();
        assertNull(RecipePages.page(id("hymn_altar_module"), ALTAR));
    }

    @Test void invalidOrExternalDisplaysFallBackAtEveryScale() {
        MmcrRecipePages.install(Set.of("ldlib2", "kubejs", "neovitae", "revelationary", "immersiveengineering")::contains);
        var meteor = RecipePages.page(METEOR, METEOR.withSuffix("/call"));
        var spiritus = RecipePages.page(SPIRITUS, SPIRITUS.withSuffix("/raw"));
        assertNotNull(meteor);
        assertNotNull(spiritus);
        assertNotNull(RecipePages.layout(WHEEL));
        for (int h : new int[] {71, 110, 150, 220, 280, 300}) {
            assertFalse(meteor.matches(METEOR, unknown(METEOR), 168, h));
            assertFalse(spiritus.matches(SPIRITUS, unknown(SPIRITUS), 168, h));
        }
        assertNull(RecipePages.page(id("other"), METEOR.withSuffix("/call")));
        MmcrRecipePages.install(mod -> false);
        assertNull(RecipePages.page(METEOR, METEOR.withSuffix("/call")));
        assertNull(RecipePages.layout(WHEEL));
    }

    @Test void sourceProjectionLeavesTheServerRecipeAndUnrelatedDisplaysAlone() {
        try (var ignored = RequirementHandlerRegistry.openTestScope()) {
            RequirementHandlerRegistry.register(SourceRequirement.TYPE);
            MmcrRecipePages.install(Set.of("ldlib2", "kubejs", "aether", "ars_nouveau")::contains);
            var pool = id("source_resonance_generator");
            var raw = new MachineRecipe(pool.withSuffix("/generate"), pool, 25,
                    List.of(SourceRequirement.input(35)), List.of(), List.of(), 7, 3, false, true, false, Set.of());
            var view = RecipePages.project(raw);
            assertEquals(raw.id(), view.id());
            assertEquals(pool, view.recipePoolId());
            assertEquals(25, view.tickTime());
            assertEquals(7, view.priority());
            assertEquals(3, view.maxThreads());
            assertEquals(List.of(SourceRequirement.input(10)), view.runtimeRequirements());
            assertEquals(List.of(SourceRequirement.input(35)), raw.runtimeRequirements());
            var other = raw.withId(pool.withSuffix("/other"));
            assertSame(other, RecipePages.project(other));
        }
    }

    private static MachineRecipeDisplay unknown(ResourceLocation pool) {
        var recipe = new MachineRecipe(pool.withSuffix("/unknown"), pool, 40, List.of(), List.of(), List.of(),
                0, 1, false, false, false, Set.of());
        return MachineRecipeDisplay.from(recipe);
    }
}
