package dev.eotp.edition.integration.spiritus;

import cn.howxu.mmcr.api.machine.FactoryThreadSpec;
import cn.howxu.mmcr.api.machine.definition.MachineIoView;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.recipe.requirement.ItemRequirement;
import cn.howxu.mmcr.api.capability.CapabilitySnapshot;
import dev.mmcrextra.api.factory.FactoryControl;
import dev.mmcrextra.api.factory.FactoryPolicy.Selection;
import dev.mmcrextra.api.factory.FactoryRules;
import cn.howxu.mmcr.internal.recipe.FactoryRecipeThread;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import com.breakinblocks.neovitae.common.datacomponent.NVDataComponents;
import com.breakinblocks.neovitae.common.datacomponent.SpiritusType;
import dev.mmcrextra.integration.CorePortCapability;
import dev.mmcrextra.integration.CorePortEntity;
import dev.mmcrextra.integration.CorePortKind;
import dev.mmcrextra.integration.spiritus.SpiritusAccess;
import dev.mmcrextra.integration.spiritus.SpiritusRequirement;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** One fitted factory. MMCR owns payment, ticking, persistence, output reservations and retries. */
public final class SpiritusExtractor {
    private SpiritusExtractor() {}
    public static final ResourceLocation MACHINE = ResourceLocation.parse("kubejs:spiritus_extractor");
    public static final int COST = 5, DURATION = 40;
    static final int STOP = 32, RUN = 33;
    static final String SETTINGS = "eotp_core:spiritus_extractor";
    private static final ResourceLocation RAW = ResourceLocation.parse("neovitae:raw_spiritus");
    // Bit order matches the panel, independent of registry order and translated names.
    private static final String[] KEYS = {
        "", "raw", "ruina", "bloom", "nihilum", "chaos", "annihilation", "rebirth",
        "invictus", "evergreen", "tempered", "nirvana", "fetters", "undying", "legacy", "samsara",
        "vindicta", "reverse_scale", "calamity", "sacrifice", "wraith", "reaping", "retribution", "dispersion",
        "verdict", "covenant", "thorns", "strife", "underworld", "continuance", "depletion", "equilibrium"
    };
    private static final List<ResourceLocation> IDS = IntStream.range(1, 32)
            .mapToObj(i -> MACHINE.withSuffix("/" + KEYS[i])).toList();
    public static final List<FactoryThreadSpec> CORES = IntStream.range(2, 32)
            .mapToObj(i -> new FactoryThreadSpec(KEYS[i], List.of(recipe(i)))).toList();
    private static final List<Selection> CHOICES = IntStream.range(1, 32)
            .mapToObj(i -> new Selection(i == 1 ? "base" : "core-" + KEYS[i], recipe(i))).toList();
    private static final Mode[] MODES = IntStream.range(0, 64)
            .mapToObj(i -> (i & 31) == 0 ? Mode.OFF : new Mode(i & 31, (i & 32) != 0)).toArray(Mode[]::new);

    public static String key(int mask) { return mask >= 0 && mask < 32 ? KEYS[mask] : ""; }
    public static String kind(int index) { return index >= 0 && index < 5 ? KEYS[1 << index] : ""; }
    public static ResourceLocation recipe(int mask) { return IDS.get(mask - 1); }
    public static int mask(ResourceLocation id) { return id == null ? 0 : IDS.indexOf(id) + 1; }
    static String lane(int mask) { return CHOICES.get(mask - 1).laneId(); }
    static SpiritusType type(int i) {
        return switch (i) {
            case 0 -> SpiritusType.RAW;
            case 1 -> SpiritusType.RUINA;
            case 2 -> SpiritusType.NIHILUM;
            case 3 -> SpiritusType.INVICTUS;
            case 4 -> SpiritusType.VINDICTA;
            default -> throw new IllegalArgumentException("Invalid spiritus type");
        };
    }

    /** A fresh, non-slot display value. The runtime only delivers MMCR's own committed stack. */
    public static ItemStack result(int mask) {
        if (mask <= 0 || mask >= 32) return ItemStack.EMPTY;
        boolean single = Integer.bitCount(mask) == 1;
        var item = BuiltInRegistries.ITEM.get(single ? RAW :
                ResourceLocation.fromNamespaceAndPath("eotp_core", "spiritus/" + KEYS[mask]));
        if (item == null) return ItemStack.EMPTY;
        var stack = new ItemStack(item);
        if (single && !stack.isEmpty()) {
            stack.set(NVDataComponents.SPIRITUS_TYPE, type(Integer.numberOfTrailingZeros(mask)));
            stack.set(NVDataComponents.SPIRITUS_AMOUNT, (double) COST);
        }
        return stack;
    }

    public static boolean owner(MachineControllerBlockEntity block) {
        return MACHINE.equals(FactoryRules.machineId(block));
    }

    // Stopping only closes admission. The native paid lane (including blocked delivery) remains live.
    record Mode(int mask, boolean enabled) {
        static final Mode OFF = new Mode(0, false);
        Mode {
            if (mask < 0 || mask > 31 || (enabled && mask == 0)) throw new IllegalArgumentException("Invalid mode");
        }
        Mode change(int command, boolean active) {
            if (command == STOP) return enabled ? new Mode(mask, false) : this;
            if (command == RUN) return mask != 0 && !active ? new Mode(mask, true) : null;
            if (command < 0 || command > 31 || enabled || active) return null;
            return new Mode(command, false);
        }
        void save(CompoundTag tag) { tag.putInt(SETTINGS, mask | (enabled ? 32 : 0)); }
    }

    static Mode read(CompoundTag tag) {
        if (!tag.contains(SETTINGS, Tag.TAG_INT)) return Mode.OFF;
        int packed = tag.getInt(SETTINGS);
        return packed < 0 || packed >= MODES.length ? Mode.OFF : MODES[packed];
    }
    static Mode read(MachineControllerBlockEntity owner) { return read(owner.getPersistentData()); }

    public static Selection selection(MachineControllerBlockEntity controller) { return selection(read(controller)); }

    static Selection selection(Mode mode) {
        return mode.enabled() ? CHOICES.get(mode.mask() - 1) : null;
    }

    /** Reject a changed or malformed data-pack entry before allowing the native payment plan. */
    public static boolean matches(MachineRecipe r, int mask) {
        return mask > 0 && mask <= 31 && r != null && matches(r, mask, result(mask));
    }

    private static boolean matches(MachineRecipe r, int mask, ItemStack expected) {
        if (!MACHINE.equals(r.recipePoolId()) || !recipe(mask).equals(r.id())
                || r.tickTime() != DURATION || r.maxThreads() != 1 || r.isParallelized() || r.allowPartialOutputs()
                || !r.requiredHostIds().isEmpty() || r.requirements().size() != Integer.bitCount(mask) + 1) return false;
        int seen = 0;
        boolean item = false;
        for (var req : r.requirements()) {
            if (req instanceof SpiritusRequirement input) {
                int index = 0;
                while (index < 5 && input.spiritus() != type(index)) index++;
                if (index == 5 || input.amount() != COST || (seen & (1 << index)) != 0) return false;
                seen |= 1 << index;
            } else if (req instanceof ItemRequirement output && !output.io().isInput() && !item && output.chance() == 1) {
                var actual = output.stack(); // MMCR returns a defensive copy.
                if (actual.getCount() != 1 || !ItemStack.isSameItemSameComponents(actual, expected)) return false;
                item = true;
            } else return false;
        }
        return item && seen == mask;
    }

    static CorePortEntity port(MachineControllerBlockEntity owner) {
        return port(owner, owner.componentRuntime().capabilitySnapshot());
    }

    private static CorePortEntity port(MachineControllerBlockEntity owner, CapabilitySnapshot snapshot) {
        CorePortEntity found = null;
        for (var capability : snapshot.capabilities()) {
            if (!(capability instanceof CorePortCapability core) || core.port.portKind != CorePortKind.SPIRITUS_INPUT) continue;
            var port = core.port;
            if ((found != null && found != port) || port.isRemoved() || port.getLevel() != owner.getLevel()
                    || !(port.getLevel() instanceof ServerLevel level)) return null;
            var pos = port.getBlockPos();
            if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return null;
            found = port;
        }
        return found;
    }

    static int amount(CorePortEntity port, int bit) {
        if (port == null) return 0;
        double stored = SpiritusAccess.amount(port, type(bit));
        return Double.isFinite(stored) ? Math.max(0, (int) stored) : 0;
    }

    /** The factory policy separately denies pattern reservations, including probes with no pattern owner. */
    public static boolean admits(FactoryRecipeThread thread, MachineRecipe recipe) {
        var owner = thread.runtime().controller();
        if (!(owner instanceof FactoryControl control) || control.mmcrExtra$restoring() || control.mmcrExtra$hasActiveLane()
                || !MACHINE.equals(owner.currentRecipePoolId()) || owner.isRedstonePaused()) return false;
        var structure = owner.currentStructureSnapshot();
        if (!structure.formed() || !structure.structureAreaLoaded()) return false;
        var mode = read(owner);
        if (!mode.enabled() || !lane(mode.mask()).equals(thread.laneId())) return false;
        var snapshot = owner.componentRuntime().capabilitySnapshot();
        if (port(owner, snapshot) == null) return false;
        var expected = result(mode.mask());
        return matches(recipe, mode.mask(), expected) && new MachineIoView(snapshot).itemOutputCapacity(expected) > 0;
    }
}
