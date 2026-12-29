package dev.eotp.core.integration.excavator;

import dev.eotp.core.integration.excavator.base.VeinReceipts;
import blusunrize.immersiveengineering.api.excavator.ExcavatorHandler;
import blusunrize.immersiveengineering.api.excavator.MineralVein;
import cn.howxu.mmcr.internal.block.MachineControllerBlock;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import dev.eotp.core.integration.excavator.VeinExcavator.Bucket;
import dev.eotp.core.integration.excavator.base.VeinReceipts.Debt;
import dev.eotp.core.integration.excavator.base.VeinReceipts.Key;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import static dev.eotp.core.integration.excavator.VeinExcavator.*;
import static dev.eotp.core.integration.excavator.base.VeinReceipts.TRANSACTION;

/** Only finite IE veins have a last share. A blocked native output never creates a debt. */
final class FiniteDigs {
    // A failed output debit transfers ownership to the dimension ledger. The active
    // order retains that exact id when a mover snapshots the block while it is owed.
    private static final String DEFERRED = "eotpExcavatorDeferred";

    private FiniteDigs() {}

    static boolean sameDimension(CompoundTag controller, CompoundTag order, String dimension) {
        var ticket = order.contains(TICKET, Tag.TAG_COMPOUND) ? order.getCompound(TICKET) : controller.getCompound(TICKET);
        return ticket.isEmpty() || dimension.equals(ticket.getString("dimension"));
    }

    // Old orders have only a controller ticket. Bind that exact draw once, also on first delivery
    // after an upgrade. The native order's copy survives a missing controller ticket and vice versa.
    @Nullable static CompoundTag bind(CompoundTag controller, CompoundTag order, long owner, int count,
                                     @Nullable VeinReceipts book) {
        if (count < 1 || count > MAX_PARALLEL) return null;
        var local = controller.getCompound(TICKET);
        var pinned = order.getCompound(TICKET);
        UUID id = order.hasUUID(TRANSACTION) ? order.getUUID(TRANSACTION)
                : pinned.hasUUID(TRANSACTION) ? pinned.getUUID(TRANSACTION)
                : local.hasUUID(TRANSACTION) ? local.getUUID(TRANSACTION) : null;
        var debt = book == null || id == null ? null : book.get(id);
        if (debt != null && (debt.owner() != owner || debt.count() != count)) return null;
        var ticket = debt != null ? debt.ticket() : !pinned.isEmpty() ? pinned : local;
        if (ticket.getList("rolls", Tag.TAG_COMPOUND).size() < count
                || !ticket.contains("probe", Tag.TAG_LONG) || ticket.getString("dimension").isEmpty()) return null;
        if (id == null) id = UUID.randomUUID();
        if ((!pinned.isEmpty() && !pinned.equals(ticket)) || (!local.isEmpty() && !local.equals(ticket))
                || (ticket.hasUUID(TRANSACTION) && !id.equals(ticket.getUUID(TRANSACTION)))) return null;
        if (order.contains(DEFERRED)) {
            if (!order.hasUUID(DEFERRED) || !id.equals(order.getUUID(DEFERRED))
                    || !ticket.hasUUID(TRANSACTION) || !order.hasUUID(TRANSACTION)) return null;
            // Normal removal only forgets a registered id after its entire prefix
            // has been debited. Reattaching an old carrier cannot reacquire it.
            if (debt == null) order.putInt(DEBITED, count);
        }
        if (!ticket.hasUUID(TRANSACTION)) ticket.putUUID(TRANSACTION, id);
        if (local.isEmpty()) controller.put(TICKET, ticket.copy());
        if (pinned.isEmpty()) order.put(TICKET, ticket.copy());
        if (!order.hasUUID(TRANSACTION)) order.putUUID(TRANSACTION, id);
        if (debt != null && order.getInt(DEBITED) < debt.completed()) order.putInt(DEBITED, debt.completed());
        return ticket;
    }

    /** Only for an already delivered order. A relocated copy must never collect
     * while its original controller can still settle the same debt. */
    @Nullable static CompoundTag movedReceipt(ServerLevel level, CompoundTag controller, CompoundTag order, int count) {
        if (!level.getServer().isSameThread() || !order.hasUUID(DEFERRED)
                || !order.hasUUID(TRANSACTION) || !sameDimension(controller, order, level.dimension().location().toString()))
            return null;
        var book = VeinReceipts.existing(level);
        var debt = book == null ? null : book.get(order.getUUID(DEFERRED));
        if (debt == null || !debt.id().equals(order.getUUID(TRANSACTION))
                || !debt.ticket().equals(order.getCompound(TICKET)) || !abandoned(level, debt)) return null;
        // Reuse the original position only for the identity check. The caller still
        // takes the per-id guard and debits the original probe, never a new roll.
        return bind(controller, order, debt.owner(), count, book);
    }

    static Key key(MineralVein vein) {
        return new Key(vein.getMineralName().toString(), vein.getPos().x(), vein.getPos().z(), vein.getRadius());
    }

    static boolean available(ServerLevel level, List<Bucket> picks) {
        var book = VeinReceipts.existing(level);
        if (book == null) return true;
        try {
            for (int i = 0; i < picks.size(); i++) {
                var vein = picks.get(i).vein();
                boolean seen = false;
                for (int j = 0; j < i; j++) if (picks.get(j).vein() == vein) seen = true;
                if (seen) continue;
                var key = key(vein);
                if (book.reserved(key) > 0) {
                    book.reconcile(key, debt -> abandoned(level, debt), debt -> collect(level, book, debt));
                }
            }
            return available(book, picks);
        } finally {
            book.detachIfEmpty(level);
        }
    }

    static boolean available(VeinReceipts book, List<Bucket> picks) {
        int limit = ExcavatorHandler.mineralVeinYield;
        for (int i = 0; i < picks.size(); i++) {
            var vein = picks.get(i).vein();
            int used = 1;
            for (int j = 0; j < i; j++) if (picks.get(j).vein() == vein) used++;
            if (used > limit - vein.getDepletion() - book.reserved(key(vein))) return false;
        }
        return true;
    }

    private static boolean abandoned(ServerLevel level, Debt debt) {
        var pos = BlockPos.of(debt.owner());
        var resident = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (resident == null) return false;
        if (!(resident.getBlockState(pos).getBlock() instanceof MachineControllerBlock block)
                || !MACHINE.equals(block.machineId())) return true;
        if (!(resident.getBlockEntities().get(pos) instanceof MachineControllerBlockEntity owner)
                || owner.isRemoved() || !owner.runtimeRestorationComplete()) return false;
        var ticket = owner.getPersistentData().getCompound(TICKET);
        return !owner.recipeRuntime().occupied(RECIPE)
                || (ticket.hasUUID(TRANSACTION) && !ticket.getUUID(TRANSACTION).equals(debt.id()));
    }

    // If the controller was actually removed, finish its paid prefix at the next conflicting
    // request. No chunk tickets, ticking sweep, fresh random draw or second output transaction.
    private static void collect(ServerLevel level, VeinReceipts book, Debt debt) {
        var veins = paidVeins(level, debt.ticket(), debt.completed(), debt.count());
        if (veins.size() == debt.count() - debt.completed()) collect(book, debt, veins);
    }

    /** Delivery already happened. Only the identity and remaining amount of each vein matter.
     * IE filters veins with missing mineral mixes from its world-info view after datapack reload. */
    static List<MineralVein> paidVeins(ServerLevel level, CompoundTag ticket, int completed, int count) {
        if (completed < 0 || count > MAX_PARALLEL || completed >= count || !level.getServer().isSameThread()
                || !level.dimension().location().toString().equals(ticket.getString("dimension"))) return List.of();
        var info = ExcavatorHandler.getMineralWorldInfo(level, BlockPos.of(ticket.getLong("probe")));
        var rolls = ticket.getList("rolls", Tag.TAG_COMPOUND);
        if (rolls.size() < count) return List.of();
        if (info != null) {
            var found = new ArrayList<MineralVein>(count - completed);
            for (int i = completed; i < count; i++) {
                for (var pair : info.getAllVeins()) {
                    if (Bucket.matches(rolls.getCompound(i), pair.getFirst())) {
                        found.add(pair.getFirst());
                        break;
                    }
                }
                if (found.size() <= i - completed) break;
            }
            if (found.size() == count - completed) return found;
        }
        // Recovery only, never search the dimension while quoting or rolling output.
        // IE protects its dimension table with the same monitor. Debit after releasing it.
        var table = ExcavatorHandler.getMineralVeinList();
        synchronized (table) {
            return matchReceipt(ticket, completed, count, table.get(level.dimension()));
        }
    }

    static List<MineralVein> matchReceipt(CompoundTag ticket, int completed, int count, Iterable<MineralVein> veins) {
        if (completed < 0 || count > MAX_PARALLEL || completed >= count || !ticket.contains("probe", Tag.TAG_LONG))
            return List.of();
        var probe = BlockPos.of(ticket.getLong("probe"));
        var rolls = ticket.getList("rolls", Tag.TAG_COMPOUND);
        if (rolls.size() < count) return List.of();
        var resolved = new MineralVein[count - completed];
        for (var vein : veins) {
            long dx = (long) vein.getPos().x() - probe.getX();
            long dz = (long) vein.getPos().z() - probe.getZ();
            if (dx * dx + dz * dz >= (long) vein.getRadius() * vein.getRadius()) continue;
            for (int i = completed; i < count; i++) {
                if (!Bucket.matches(rolls.getCompound(i), vein)) continue;
                if (resolved[i - completed] != null && resolved[i - completed] != vein) return List.of();
                resolved[i - completed] = vein;
            }
        }
        for (var vein : resolved) if (vein == null) return List.of();
        return List.of(resolved);
    }

    static void collect(VeinReceipts book, Debt debt, List<MineralVein> veins) {
        var receipt = new CompoundTag();
        receipt.putInt(DEBITED, debt.completed());
        try {
            debit(receipt, debt.count(), veins, vein -> vein);
        } finally {
            record(book, debt.owner(), debt.ticket(), debt.count(), receipt);
        }
    }

    // Formerly a rejected debit lost its transient claim at Delivery.close(). Record only
    // unsuccessful native debits, including a partial prefix observed before an IE listener threw.
    static void record(VeinReceipts book, long owner, CompoundTag ticket, int count, CompoundTag receipt) {
        int completed = receipt.getInt(DEBITED);
        var id = ticket.getUUID(TRANSACTION);
        if (receipt.getBoolean(SETTLED) || completed == count) {
            book.forget(id);
            receipt.remove(DEFERRED);
        } else if (completed >= 0 && completed < count) {
            book.remember(owner, ticket, count, completed);
            if (!receipt.hasUUID(DEFERRED)) receipt.putUUID(DEFERRED, id);
        }
    }
}
