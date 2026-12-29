package dev.mmcrextra.attachment;

import cn.howxu.mmcr.api.machine.BlockArray;
import cn.howxu.mmcr.api.machine.CompiledMachinePattern;
import cn.howxu.mmcr.api.machine.Machine;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Controller-local attachment cache. Never mutate the compiled base shared by MMCR stages. */
public final class ControllerAttachments {
    private final ExtraAttachments.Matcher matcher = new ExtraAttachments.Matcher();
    private final int phase;
    private Set<String> active = Set.of();
    private ExtraAttachments.Selection selection;
    private BlockArray base;
    private CompiledMachinePattern original;
    private CompiledMachinePattern compiled;
    private Direction compiledFacing;

    public ControllerAttachments(MachineControllerBlockEntity owner) {
        var level = owner.getLevel();
        phase = ExtraAttachments.phase(owner.getBlockPos(), level == null ? 0 : level.dimension().location().hashCode());
    }

    public Set<String> active(MachineControllerBlockEntity owner) {
        if (active.isEmpty() || owner.isRemoved()) return Set.of();
        var structure = owner.currentStructureSnapshot();
        return structure.formed() && structure.structureAreaLoaded() && structure.machine() != null
                && current(structure.machine().registryName()) && structure.pattern() == selection.pattern()
                ? active : Set.of();
    }

    public boolean current(ResourceLocation machine) {
        return matcher.current(machine);
    }

    public boolean changed(MachineControllerBlockEntity owner, ServerLevel level, Machine machine,
                           Direction facing, Direction roll) {
        return Math.floorMod(level.getGameTime(), 20) == phase
                && matcher.select(owner, machine, base, facing, roll) != selection;
    }

    public BlockArray select(MachineControllerBlockEntity owner, Machine candidate, BlockArray base,
                             CompiledMachinePattern source, Direction facing, Direction roll) {
        var previous = selection;
        this.base = base;
        selection = matcher.select(owner, candidate, base, facing, roll);
        var expanded = selection.pattern();
        if (original != source || previous == null || previous.pattern() != expanded || compiledFacing != facing) {
            original = source;
            compiledFacing = facing;
            compiled = base == expanded ? source : ExtraAttachments.compiled(source, expanded, facing);
        }
        if (expanded == base) {
            active = Set.of();
        } else if (!active.isEmpty() && !active.equals(selection.active()) && !matcher.additions().isEmpty()) {
            // Different modifiers may have the same geometry and compare as an unchanged pattern.
            var former = owner.currentStructureSnapshot();
            if (former.formed() && former.machine() != null
                    && former.machine().registryName().equals(candidate.registryName()) && expanded.equals(former.pattern())) {
                owner.handleStructureBlockChanged(matcher.additions().getFirst());
            }
        }
        return expanded;
    }

    public CompiledMachinePattern compiled() {
        return compiled;
    }

    public Map<Block, Long> withCounts(MachineControllerBlockEntity owner, Map<Block, Long> baseCounts) {
        var level = owner.getLevel();
        if (selection.pattern() == base || level == null || matcher.additions().isEmpty()) return baseCounts;
        var totals = new LinkedHashMap<>(baseCounts);
        // select() has already checked that all chunks of this addition are loaded.
        for (var pos : matcher.additions()) totals.merge(level.getBlockState(pos).getBlock(), 1L, Long::sum);
        return Map.copyOf(totals);
    }

    public void formed(boolean success) {
        active = success && selection.pattern() != base ? selection.active() : Set.of();
    }

    public List<ResourceLocation> modifierIds() {
        return matcher.modifierIds();
    }
}
