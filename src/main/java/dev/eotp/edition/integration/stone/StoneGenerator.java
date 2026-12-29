package dev.eotp.edition.integration.stone;

import cn.howxu.mmcr.api.machine.FactoryThreadSpec;
import cn.howxu.mmcr.api.recipe.MachineRecipe;
import cn.howxu.mmcr.api.machine.definition.MachineIoView;
import cn.howxu.mmcr.api.recipe.requirement.FluidRequirement;
import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import dev.mmcrextra.api.factory.FactoryPolicy.Selection;
import dev.mmcrextra.api.factory.FactoryRules;
import java.util.function.Function;
import cn.howxu.mmcr.internal.recipe.FactoryRecipeThread;
import cn.howxu.mmcr.internal.runtime.CraftingRuntime;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

/** Stable MMCR lane identities and whitelisted recipes for two dedicated controllers. */
public enum StoneGenerator {
    NORMAL("stone_generator", "minecraft:cobblestone", "minecraft:granite", "minecraft:diorite",
            "minecraft:andesite", "minecraft:obsidian", "minecraft:magma_block"),
    OTHERWORLD("otherworld_stone_generator", "aether:holystone", "theaurorian:aurorian_cobblestone");

    static final String SETTINGS = "eotp_core:stone_generator_control";
    static final int STOP = 8;
    static final int RUN = 9;
    public final ResourceLocation id;
    public final List<FactoryThreadSpec> cores;
    public final List<Lane> lanes;
    private final Mode[] modes = new Mode[16];

    public record Lane(String thread, ResourceLocation recipe, ResourceLocation output) {
        public String laneId() { return thread.isEmpty() ? "base" : "core-" + thread; }
    }
    public record Mode(int index, boolean enabled) {}

    StoneGenerator(String machine, String... outputs) {
        id = ResourceLocation.fromNamespaceAndPath("kubejs", machine);
        var rows = new ArrayList<Lane>();
        for (String key : outputs) {
            var item = ResourceLocation.parse(key);
            String thread = rows.isEmpty() ? "" : "aurorian_cobblestone".equals(item.getPath()) ? "aurora" : item.getPath();
            rows.add(new Lane(thread, id.withSuffix("/" + item.getPath()), item));
        }
        lanes = List.copyOf(rows);
        for (int i = 0; i < modes.length; i++) {
            int index = i & 7;
            modes[i] = index < lanes.size() ? new Mode(index, (i & STOP) == 0) : new Mode(0, false);
        }
        cores = lanes.stream().skip(1).map(row -> new FactoryThreadSpec(row.thread(), List.of(row.recipe()))).toList();
    }

    public static StoneGenerator find(ResourceLocation id) {
        return NORMAL.id.equals(id) ? NORMAL : OTHERWORLD.id.equals(id) ? OTHERWORLD : null;
    }

    public static StoneGenerator owner(MachineControllerBlockEntity controller) {
        return find(FactoryRules.machineId(controller));
    }

    public Mode read(CompoundTag data) {
        if (data.contains(SETTINGS) && !data.contains(SETTINGS, net.minecraft.nbt.Tag.TAG_INT)) return modes[STOP];
        int raw = data.getInt(SETTINGS);
        return (raw & ~15) == 0 ? modes[raw] : modes[STOP];
    }

    public Mode read(MachineControllerBlockEntity controller) { return read(controller.getPersistentData()); }

    public boolean valid(int command) {
        return command == STOP || command == RUN || command >= 0 && command < lanes.size();
    }

    public Mode apply(Mode current, int command) {
        if (!valid(command)) throw new IllegalArgumentException("No such stone generator command");
        if (command == STOP || command == RUN) return new Mode(current.index(), command == RUN);
        return new Mode(command, current.enabled());
    }

    public void save(CompoundTag data, Mode mode) {
        if (mode.index() < 0 || mode.index() >= lanes.size()) throw new IllegalArgumentException("No such lane");
        data.putInt(SETTINGS, mode.index() | (mode.enabled() ? 0 : STOP));
    }

    public boolean accepts(Mode mode, String laneId, ResourceLocation recipe) {
        if (!mode.enabled() || mode.index() < 0 || mode.index() >= lanes.size()) return false;
        Lane row = lanes.get(mode.index());
        return row.laneId().equals(laneId) && row.recipe().equals(recipe);
    }

    /** Precompute immutable lane IDs once at registration. The selected mode is always read live. */
    public Function<MachineControllerBlockEntity, Selection> selector() {
        var choices = lanes.stream().map(row -> new Selection(row.laneId(), row.recipe())).toList();
        return controller -> {
            var mode = read(controller);
            return mode.enabled() ? choices.get(mode.index()) : null;
        };
    }

    /** Commit on the final paid processing tick, preserving MMCR's capacity, retry and delivery ledger. */
    public static boolean deliver(CraftingRuntime lane) {
        if (!lane.finishPending() || lane.failure() != null || !lane.active() || lane.tickCount() != 20
                || lane.totalTick() != 20 || !lane.ledger().state().finalTickPaid()) return false;
        var recipe = lane.recipe();
        var kind = find(recipe.recipePoolId());
        if (kind == null) return false;
        var controller = lane.controller();
        if (owner(controller) != kind || controller.isRedstonePaused()) return false;
        var mode = kind.read(controller);
        if (!mode.enabled() || !kind.lanes.get(mode.index()).recipe().equals(recipe.id())) return false;
        lane.finish();
        return !lane.active() && lane.ledger().state().outputPaid();
    }

    public static boolean recheck(MachineRecipe recipe, MachineRequirement requirement) {
        if (!(requirement instanceof FluidRequirement fluid) || !fluid.io().isInput()
                || fluid.consumeChance() != 0 || fluid.amount() != 1000) return false;
        var kind = find(recipe.recipePoolId());
        if (kind == null) return false;
        for (var row : kind.lanes) if (row.recipe().equals(recipe.id())) return true;
        return false;
    }

    /** Selection and native recipe legality have already been checked for this lane. */
    public boolean hasOutputSpace(FactoryRecipeThread lane, MachineRecipe recipe) {
        var controller = lane.runtime().controller();
        var mode = read(controller);
        if (!mode.enabled() || !lanes.get(mode.index()).recipe().equals(recipe.id())) return false;
        var stack = new ItemStack(BuiltInRegistries.ITEM.get(lanes.get(mode.index()).output()));
        return new MachineIoView(controller.componentRuntime().capabilitySnapshot()).itemOutputCapacity(stack) >= 1;
    }
}
