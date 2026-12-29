package dev.eotp.edition.compat.aurora.multisource;

import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.DeferredRegister;
import cn.howxu.mmcr.api.capability.CapabilityDirections;
import cn.howxu.mmcr.api.capability.type.CapabilityBinding;
import cn.howxu.mmcr.api.port.PortDefinition;
import cn.howxu.mmcr.compat.ars_nouveau.ArsNouveauBridge;
import cn.howxu.mmcr.compat.ars_nouveau.ArsSourceIds;
import cn.howxu.mmcr.compat.ars_nouveau.loaded.SourcePortCapability;
import cn.howxu.mmcr.internal.block.IOPortBlock;
import cn.howxu.mmcr.internal.port.IOPortKind;
import cn.howxu.mmcr.internal.port.PortFamilyDescriptor;
import cn.howxu.mmcr.util.IOType;
import com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry;
import dev.eotp.core.EOTPCore;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;

/** Each machine sees one input hatch, with one MMCR source binding per physical cell. */
public enum MultiSource implements IOPortKind {
    QUAD("quad_source_input", 4, "huge"),
    NONUPLE("nonuple_source_input", 9, "ludicrous");

    private final String id;
    final int size;
    private final String tier;
    private final PortDefinition definition;
    private final DeferredBlock<Hatch> block;
    final Supplier<BlockEntityType<MultiSourceEntity>> entityType;
    final Supplier<MenuType<MultiSourceMenu>> menu;

    MultiSource(String id, int size, String tier) {
        this.id = id;
        this.size = size;
        this.tier = tier;
        definition = PortDefinition.of(EOTPCore.id(id), IntStream.range(0, size).mapToObj(index ->
                new CapabilityBinding(ArsSourceIds.TYPE, CapabilityDirections.of(IOType.INPUT), context -> {
                    var host = (MultiSourceEntity) context.host();
                    return new SourcePortCapability(host, host.bank.cell(index), IOType.INPUT);
                }, (binding, level) -> level >= 0)).toList());
        block = Entries.BLOCKS.register(id, () -> new Hatch(this));
        Entries.ITEMS.registerSimpleBlockItem(block);
        entityType = Entries.ENTITIES.register(id,
                () -> BlockEntityType.Builder.of(entityFactory(), block.get()).build(null));
        menu = Entries.MENUS.register(id, () -> IMenuTypeExtension.create((window, inv, data) ->
                new MultiSourceMenu(this, window, inv, data.readBlockPos(), null)));
    }

    // Separate registration queues avoid mutating another mod's registers during parallel construction.
    private static final class Entries {
        static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(EOTPCore.MOD_ID);
        static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(EOTPCore.MOD_ID);
        static final DeferredRegister<BlockEntityType<?>> ENTITIES =
                DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, EOTPCore.MOD_ID);
        static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, EOTPCore.MOD_ID);
    }

    public static void register(IEventBus bus) {
        Entries.BLOCKS.register(bus);
        Entries.ITEMS.register(bus);
        Entries.ENTITIES.register(bus);
        Entries.MENUS.register(bus);
        bus.addListener((RegisterCapabilitiesEvent event) -> {
            for (var kind : values()) event.registerBlockEntity(CapabilityRegistry.SOURCE_CAPABILITY,
                    kind.entityType.get(), (entity, side) -> entity.bank);
        });
        if (FMLEnvironment.dist == Dist.CLIENT) MultiSourceScreen.register(bus);
    }
    @Override public String id() { return id; }
    @Override public IOType ioType() { return IOType.INPUT; }
    @Override public PortDefinition definition() { return definition; }
    @Override public BlockEntityType.BlockEntitySupplier<MultiSourceEntity> entityFactory() {
        return (pos, state) -> new MultiSourceEntity(this, pos, state);
    }
    @Override public List<PortFamilyDescriptor> families() {
        return List.of(new PortFamilyDescriptor(ArsSourceIds.SOURCE, IOType.INPUT, 0,
                List.of("source_input_interface", ArsSourceIds.INPUT)));
    }
    @Override public boolean bypassDefaultInteraction(ItemStack stack) {
        return ArsNouveauBridge.get().isDominionWand(stack);
    }
    @Override public List<ResourceLocation> overlayTextures() { return tieredOverlay("ars_nouveau/source", tier); }
    @Override public MultiSourceMenu createPortMenu(int id, Inventory inv, Level level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof MultiSourceEntity host) || host.kind() != this) return null;
        return new MultiSourceMenu(this, id, inv, pos, host);
    }

    static final class Hatch extends IOPortBlock {
        private Hatch(MultiSource kind) {
            super(kind, kind.entityType, Properties.ofFullCopy(Blocks.IRON_BLOCK).requiresCorrectToolForDrops());
        }
    }
}
