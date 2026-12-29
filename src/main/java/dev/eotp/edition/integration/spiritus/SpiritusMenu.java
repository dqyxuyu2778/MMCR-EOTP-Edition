package dev.eotp.edition.integration.spiritus;

import cn.howxu.mmcr.internal.menu.FactoryControllerMenu;
import dev.mmcrextra.api.factory.FactoryControl;
import dev.mmcrextra.api.factory.FactoryRules;
import cn.howxu.mmcr.internal.tile.MachineControllerBlockEntity;
import cn.howxu.mmcr.publicapi.client.ui.ControllerUiSession;
import cn.howxu.mmcr.publicapi.event.RegisterControllerUiProtocolsEvent;
import cn.howxu.mmcr.publicapi.ui.UiRequestType;
import cn.howxu.mmcr.publicapi.ui.UiResult;
import cn.howxu.mmcr.publicapi.ui.UiServerContext;
import cn.howxu.mmcr.publicapi.ui.UiStateProvider;
import cn.howxu.mmcr.publicapi.ui.UiStateType;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import static dev.eotp.edition.integration.spiritus.SpiritusExtractor.*;

/** MMCR verifies the active UI session. Commands are explicit state requests, never item or progress data. */
public final class SpiritusMenu {
    public static final int PLAYER_X = 8, PLAYER_Y = 119;
    private SpiritusMenu() {}
    private static final StreamCodec<RegistryFriendlyByteBuf,Integer> COMMAND_CODEC =
            StreamCodec.of((buf, cmd) -> buf.writeVarInt(cmd), buf -> buf.readVarInt());
    public static final UiRequestType<Integer,Integer> COMMAND =
            UiRequestType.of(ResourceLocation.parse("eotp_core:spiritus_control"), 1, COMMAND_CODEC, COMMAND_CODEC);

    public record State(int mask, boolean enabled, boolean active, boolean blocked, int ticks,
                        int raw, int ruina, int nihilum, int invictus, int vindicta) {
        public static final State EMPTY = new State(0,false,false,false,0,0,0,0,0,0);
        public State {
            if (mask < 0 || mask > 31 || ((enabled || active) && mask == 0) || ticks < 0 || ticks > DURATION
                    || (!active && ticks != 0) || raw < 0 || ruina < 0 || nihilum < 0 || invictus < 0 || vindicta < 0)
                throw new IllegalArgumentException("Invalid spiritus readout");
        }
        public int amount(int index) {
            return switch (index) {
                case 0 -> raw;
                case 1 -> ruina;
                case 2 -> nihilum;
                case 3 -> invictus;
                case 4 -> vindicta;
                default -> throw new IllegalArgumentException("Invalid spiritus index");
            };
        }
        public boolean locked() { return enabled || active; }
        public boolean stopping() { return active && !enabled; }
        public boolean missing() {
            for (int i = 0; i < 5; i++) if ((mask & (1 << i)) != 0 && amount(i) < COST) return true;
            return false;
        }
    }
    static final StreamCodec<RegistryFriendlyByteBuf,State> STATE_CODEC = StreamCodec.of((b, s) -> {
        b.writeByte(s.mask());
        b.writeBoolean(s.enabled());
        b.writeBoolean(s.active());
        b.writeBoolean(s.blocked());
        b.writeByte(s.ticks());
        for (int i = 0; i < 5; i++) b.writeVarInt(s.amount(i));
    }, b -> new State(b.readUnsignedByte(), b.readBoolean(), b.readBoolean(), b.readBoolean(),
            b.readUnsignedByte(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt()));
    static final UiStateType<State> STATE =
            UiStateType.of(ResourceLocation.parse("eotp_core:spiritus_readout"), 1, STATE_CODEC);

    public static boolean available() {
        return FactoryRules.registered(MACHINE)
                && cn.howxu.mmcr.registry.ModBlocks.hasControllerFor(MACHINE);
    }

    public static void protocols(RegisterControllerUiProtocolsEvent event) {
        if (!available()) return;
        event.registrar().request(MACHINE, COMMAND, SpiritusMenu::handle);
        event.registrar().state(MACHINE, STATE, new Readout());
    }

    private static MachineControllerBlockEntity resolve(UiServerContext ctx) {
        if (!MACHINE.equals(ctx.machine().machineId()) || ctx.laneId().isPresent()
                || !(ctx.player().containerMenu instanceof FactoryControllerMenu menu) || !supports(menu)) return null;
        var block = menu.resolvedOwner();
        if (!owner(block) || block.isRemoved() || block.getLevel() != ctx.machine().level()
                || block.getLevel() != ctx.player().level() || !block.getBlockPos().equals(ctx.machine().controllerPos())
                || !MACHINE.equals(block.currentRecipePoolId()) || !block.hasFactoryController()
                || !(block instanceof FactoryControl control) || control.mmcrExtra$restoring()) return null;
        return block;
    }

    private static UiResult<Integer> denied() {
        return UiResult.reject(Component.translatable("gui.eotp_core.spiritus.control_denied"));
    }

    static UiResult<Integer> handle(UiServerContext ctx, int command) {
        var owner = resolve(ctx);
        var player = ctx.player();
        if (owner == null || player.isSpectator() || !player.mayBuild() || !player.containerMenu.stillValid(player)
                || !player.level().mayInteract(player, owner.getBlockPos()) || !owner.currentStructureSnapshot().formed()
                || !owner.currentStructureSnapshot().structureAreaLoaded() || command < 0 || command > RUN) return denied();
        var control = (FactoryControl)owner;
        var before = read(owner);
        var after = before.change(command, control.mmcrExtra$hasActiveLane());
        if (after == null) return denied();
        if (after.enabled() && (!before.enabled() || command == RUN)) {
            var found = selection(after).find(owner.recipesForMachine(), MACHINE);
            if (!matches(found, after.mask()) || port(owner) == null) return denied();
        }
        if (!before.equals(after)) {
            after.save(owner.getPersistentData());
            control.mmcrExtra$settingsChanged(false, false);
        }
        return UiResult.success(command);
    }

    private record Sample(long version, State value) {}
    private static final class Readout implements UiStateProvider<State> {
        private final Map<MachineControllerBlockEntity, Sample> samples = new WeakHashMap<>();
        @Override public long revision(UiServerContext ctx) {
            var block = resolve(ctx);
            if (block == null) return 0;
            var mode = read(block);
            var active = ((FactoryControl)block).mmcrExtra$firstActiveLane();
            int mask = active == null ? mode.mask() : SpiritusExtractor.mask(active.recipe().id());
            if (mask == 0 && active != null) return 0;
            var port = block.currentStructureSnapshot().structureAreaLoaded() ? port(block) : null;
            boolean full = mask != 0 && ctx.machine().ioView().itemOutputCapacity(result(mask)) < 1;
            var now = new State(mask, mode.enabled(), active != null, full,
                    active == null ? 0 : Math.clamp(active.tickCount(), 0, DURATION),
                    amount(port,0), amount(port,1), amount(port,2), amount(port,3), amount(port,4));
            var previous = samples.get(block);
            if (previous != null && previous.value().equals(now)) return previous.version();
            var next = new Sample(previous == null ? 1 : previous.version() + 1, now);
            samples.put(block, next);
            return next.version();
        }
        @Override public State snapshot(UiServerContext ctx) {
            var block = resolve(ctx);
            var sample = block == null ? null : samples.get(block);
            return sample == null ? State.EMPTY : sample.value();
        }
    }
    public static boolean supports(FactoryControllerMenu menu) { return menu != null && MACHINE.equals(menu.machineId()); }
    public static int selectButton(int mask) {
        if (mask < 0 || mask > 31) throw new IllegalArgumentException("Invalid spiritus selection");
        return mask;
    }
    public static int enableButton(boolean enabled) { return enabled ? RUN : STOP; }
    public static boolean ready(ControllerUiSession session) {
        return session.isOpen() && session.supports(COMMAND) && session.state(STATE).isPresent();
    }
    public static State state(ControllerUiSession session) { return session.state(STATE).orElse(State.EMPTY); }
}
