package dev.eotp.edition;

import cn.howxu.mmcr.api.recipe.helper.CraftingStatus;
import cn.howxu.mmcr.api.recipe.requirement.RequirementHandlerRegistry;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import dev.eotp.core.compat.aurora.DistillationTowers;
import dev.eotp.core.integration.crystals.DepthGrowthRecipe;
import dev.eotp.core.integration.mining.EotpSettlements;
import dev.eotp.core.integration.mining.MiningLimits;
import dev.eotp.edition.integration.crystals.IndustrialGrowth;
import dev.eotp.edition.integration.factory.EotpFactoryRules;
import dev.eotp.edition.integration.hymn.HymnFlow;
import dev.eotp.edition.integration.resonance.ResonantOutput;
import dev.eotp.edition.integration.spiritus.SpiritusMenu;
import dev.eotp.edition.integration.stone.StoneMenu;
import dev.eotp.edition.integration.stormflash.StormflashPools;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

/** One registration site for the EOTP machinery. Registry and packet IDs retain their original owners. */
public final class EditionIntegration {
    private EditionIntegration() {}

    /** KubeJS can run startup callbacks before mod constructors. Only bind methods here. */
    public static void bindKubeScripts() {
        dev.eotp.core.botanical.SparkFlow.bind(dev.eotp.edition.botanical.SparkFlow::registerType);
        dev.eotp.core.integration.hymn.HymnGate.bind(block -> {
            if (block instanceof MachineControllerBlockEntity machine)
                dev.eotp.edition.integration.hymn.HymnGate.afterTick(machine);
        });
        dev.eotp.core.compat.kubejs.ProcessingPlugin.bindAssembly(
                dev.eotp.core.integration.assembly.KnightmetalAssembly::recipe);
    }

    public static void register(IEventBus bus, ModContainer container) {
        var mods = ModList.get();
        DepthGrowthRecipe.registerIndustrial(IndustrialGrowth.Provider.INSTANCE);
        if (mods.isLoaded("jade") && mods.isLoaded("apothic_enchanting")) {
            dev.eotp.core.integration.crystals.ExperienceMotherJade.registerDisplay(
                    dev.eotp.edition.integration.crystals.IndustrialDisplay.INSTANCE);
        }

        if (mods.isLoaded("ars_nouveau")) Ars.register(bus, mods.isLoaded("jade"));

        // Do not ask the bus to reflect on methods with optional NuclearCraft types.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, StormflashPools::onReload);
        if (dev.mmcrextra.Integrations.revived()) NeoForge.EVENT_BUS.addListener(
                EventPriority.LOWEST, dev.eotp.edition.botanical.BotanicalPools::onReload);
        if (mods.isLoaded("kubejs")) EotpFactoryRules.register();
        bus.addListener(StoneMenu::protocols);
        if (mods.isLoaded("neovitae")) bus.addListener(SpiritusMenu::protocols);
        MiningLimits.registerMiner();
        EotpSettlements.registerMiner();
        EotpSettlements.registerMeteor();
        if (mods.isLoaded("immersiveengineering")) {
            MiningLimits.registerExcavator();
            EotpSettlements.registerExcavator();
            if (mods.isLoaded("immersivepetroleum")) MiningLimits.registerDrill();
        }
        HymnFlow.register();
        RequirementHandlerRegistry.register(ResonantOutput.TYPE);
        if (FMLEnvironment.dist == Dist.CLIENT) Client.register(bus, mods);
    }

    private static final class Ars {
        static void register(IEventBus bus, boolean jade) {
            dev.eotp.edition.compat.aurora.multisource.MultiSource.register(bus);
            if (jade) dev.eotp.core.compat.aurora.jade.SourceJade.dedicatedProviders(target ->
                    target instanceof cn.howxu.mmcr.compat.ars_nouveau.loaded.SourcePortBlockEntity
                            || target instanceof dev.eotp.edition.compat.aurora.multisource.MultiSourceEntity);
            DistillationTowers.bindTower(entity -> {
                if (!(entity instanceof MachineControllerBlockEntity tower) || !tower.isRuntimeActive()) return false;
                var state = tower.runtimeSnapshot();
                return state.structure().formed() && state.structure().structureAreaLoaded()
                        && state.crafting().recipeId() != null
                        && state.crafting().status().getStatus() == CraftingStatus.Status.CRAFTING;
            });
        }
    }

    private static final class Client {
        static void register(IEventBus bus, ModList mods) {
            if (mods.isLoaded("ponder")) dev.eotp.edition.client.MachinePonder.install();
            if (mods.isLoaded("immersiveengineering"))
                bus.addListener(dev.eotp.edition.integration.excavator.client.ExcavatorRenderer::register);
            if (mods.isLoaded("ldlib2")) {
                bus.addListener(dev.eotp.edition.integration.stone.client.StoneScreen.Registration::register);
                bus.addListener(dev.eotp.core.integration.meteor.MeteorControllerUi::register);
                if (mods.isLoaded("neovitae")) {
                    bus.addListener(dev.eotp.edition.integration.spiritus.client.SpiritusScreen.Registration::register);
                    if (mods.isLoaded("jei")) NeoForge.EVENT_BUS.addListener(
                            dev.eotp.edition.integration.spiritus.client.SpiritusRecipePage::layouts);
                }
            }
            dev.eotp.edition.integration.voidschool.VoidArrayMachineRenderer.register(bus);
            dev.eotp.edition.integration.hymn.HymnDriveRenderer.register(bus);
            dev.eotp.edition.integration.crystals.client.GemFabricatorRenderer.register(bus);
            dev.eotp.edition.integration.dissolver.client.OtherworldDissolverRenderer.register(bus);
            dev.eotp.edition.integration.fruit.client.ConfluenceRenderer.register(bus);
            dev.eotp.core.integration.assembly.AssemblyLineRender.register(bus);
        }
    }
}
