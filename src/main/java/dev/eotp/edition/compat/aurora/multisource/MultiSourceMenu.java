package dev.eotp.edition.compat.aurora.multisource;

import cn.howxu.mmcr.internal.menu.AbstractMachineMenu;
import cn.howxu.mmcr.internal.menu.InputIsolationMenuState;
import cn.howxu.mmcr.internal.menu.MenuSupport;
import cn.howxu.mmcr.internal.menu.PortMenuBinding;
import dev.eotp.core.compat.aurora.SpecialSource;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.ItemStack;
import java.util.function.IntSupplier;

public final class MultiSourceMenu extends AbstractMachineMenu implements PortMenuBinding {
    private final MultiSourceEntity owner;
    private final BlockPos pos;
    private final DataSlot capacity;
    private final DataSlot[] amounts;
    private final DataSlot[] types;

    MultiSourceMenu(MultiSource kind, int id, Inventory inventory, BlockPos pos, MultiSourceEntity owner) {
        super(kind.menu.get(), id);
        this.owner = owner;
        this.pos = pos;
        bindInputIsolation(InputIsolationMenuState.forPort(owner));
        capacity = bind(() -> owner.bank.capacity());
        amounts = new DataSlot[kind.size];
        types = new DataSlot[kind.size];
        for (int i = 0; i < kind.size; i++) {
            final int index = i;
            amounts[i] = bind(() -> owner.bank.amount(index));
            types[i] = bind(() -> owner.bank.marker(index));
        }
        addPlayerSlots(inventory);
    }

    // One native store holds 10,000 source, within the signed menu data range.
    private DataSlot bind(IntSupplier server) {
        return addDataSlot(owner == null ? DataSlot.standalone() : new DataSlot() {
            @Override public int get() { return server.getAsInt(); }
            @Override public void set(int value) {}
        });
    }

    int size() { return amounts.length; }
    int capacity() { return capacity.get(); }
    int amount(int i) { return amounts[i].get(); }
    SpecialSource type(int i) { return SpecialSource.byState(types[i].get()); }
    static Component label(int amount, SpecialSource type) {
        return Component.translatable(amount == 0 ? "gui.eotp_core.source.empty" :
                type == null ? "gui.eotp_core.source.ordinary" : type.translationKey());
    }
    @Override public MultiSourceEntity owner() { return owner; }
    @Override public BlockPos pos() { return pos; }
    @Override public ItemStack quickMoveStack(Player player, int index) { return MenuSupport.noopQuickMove(); }
    @Override public boolean stillValid(Player player) {
        return owner == null || !owner.isRemoved() && owner.getLevel() == player.level()
                && player.level().getBlockEntity(pos) == owner && MenuSupport.stillValidWithin(player, pos);
    }
}
