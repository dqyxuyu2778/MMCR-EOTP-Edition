package dev.eotp.edition.integration.stone;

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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** The native MMCR session authorizes the actual open menu before invoking the server callbacks. */
public final class StoneMenu {
    private StoneMenu() {}

    private static final StreamCodec<RegistryFriendlyByteBuf,Integer> COMMAND_CODEC =
            StreamCodec.of((buf, command) -> buf.writeVarInt(command), buf -> buf.readVarInt());
    public static final UiRequestType<Integer,Integer> COMMAND =
            UiRequestType.of(ResourceLocation.parse("eotp_core:stone_control"), 1, COMMAND_CODEC, COMMAND_CODEC);

    record State(int index, boolean enabled, boolean blocked, int water, int lava, int blazing, int aurora) {
        static final State EMPTY = new State(0,false,true,0,0,0,0);
        State {
            if (index < 0 || index >= 6 || !bucket(water) || !bucket(lava) || !bucket(blazing) || !bucket(aurora))
                throw new IllegalArgumentException("Invalid generator state");
        }
        private static boolean bucket(int n) { return n >= 0 && n <= 1000; }
    }
    static final StreamCodec<RegistryFriendlyByteBuf,State> STATE_CODEC = StreamCodec.of((b, state) -> {
        b.writeByte(state.index());
        b.writeBoolean(state.enabled());
        b.writeBoolean(state.blocked());
        b.writeVarInt(state.water());
        b.writeVarInt(state.lava());
        b.writeVarInt(state.blazing());
        b.writeVarInt(state.aurora());
    }, b -> new State(b.readUnsignedByte(), b.readBoolean(), b.readBoolean(), b.readVarInt(),
            b.readVarInt(), b.readVarInt(), b.readVarInt()));
    static final UiStateType<State> STATE = UiStateType.of(ResourceLocation.parse("eotp_core:stone_readout"), 1, STATE_CODEC);

    public static boolean available(ResourceLocation id) {
        return FactoryRules.registered(id)
                && cn.howxu.mmcr.registry.ModBlocks.hasControllerFor(id);
    }

    public static void protocols(RegisterControllerUiProtocolsEvent event) {
        for (var machine : StoneGenerator.values()) {
            if (!available(machine.id)) continue;
            event.registrar().request(machine.id, COMMAND, (ctx, command) -> handle(machine, ctx, command));
            event.registrar().state(machine.id, STATE, new Readout(machine));
        }
    }

    private static MachineControllerBlockEntity owner(StoneGenerator machine, UiServerContext ctx) {
        if (!machine.id.equals(ctx.machine().machineId())
                || !(ctx.player().containerMenu instanceof FactoryControllerMenu menu)
                || !machine.id.equals(menu.machineId())) return null;
        var owner = menu.resolvedOwner();
        if (owner == null || StoneGenerator.owner(owner) != machine || owner.isRemoved()
                || owner.getLevel() != ctx.machine().level() || !owner.getBlockPos().equals(ctx.machine().controllerPos())
                || !machine.id.equals(owner.currentRecipePoolId()) || !owner.hasFactoryController()) return null;
        return owner;
    }

    static UiResult<Integer> handle(StoneGenerator machine, UiServerContext ctx, int command) {
        var owner = owner(machine, ctx);
        var player = ctx.player();
        if (owner == null || !machine.valid(command) || ctx.laneId().isPresent()
                || player.isSpectator() || !player.mayBuild() || !player.level().mayInteract(player, owner.getBlockPos())
                || !player.containerMenu.stillValid(player) || !owner.currentStructureSnapshot().formed()
                || !owner.currentStructureSnapshot().structureAreaLoaded() || !(owner instanceof FactoryControl control))
            return UiResult.reject(Component.translatable("gui.eotp_core.stone.control_denied"));
        var old = machine.read(owner);
        var next = machine.apply(old, command);
        if (!old.equals(next)) {
            machine.save(owner.getPersistentData(), next);
            control.mmcrExtra$settingsChanged(old.index() != next.index(), true);
        }
        return UiResult.success(command);
    }

    // MMCR polls on the server thread. An immutable state contains no strong reference to the controller.
    private record Sample(long version, State value) {}
    private static final class Readout implements UiStateProvider<State> {
        private final StoneGenerator machine;
        private final Map<MachineControllerBlockEntity,Sample> samples = new WeakHashMap<>();
        Readout(StoneGenerator machine) { this.machine = machine; }
        @Override public long revision(UiServerContext ctx) {
            var controller = owner(machine, ctx);
            if (controller == null) return 0;
            var mode = machine.read(controller);
            int water = 0, lava = 0, blazing = 0, aurora = 0;
            var io = ctx.machine().ioView();
            for (var amount : io.fluidInputs()) {
                int n = (int)Math.min(1000L, Math.max(0L, amount.amount()));
                switch (BuiltInRegistries.FLUID.getKey(amount.resource().getFluid()).toString()) {
                    case "minecraft:water" -> water = Math.min(1000, water + n);
                    case "minecraft:lava" -> lava = Math.min(1000, lava + n);
                    case "kubejs:blazing_ambrosium_fluid" -> blazing = Math.min(1000, blazing + n);
                    case "kubejs:forward_aurora" -> aurora = Math.min(1000, aurora + n);
                }
            }
            var output = BuiltInRegistries.ITEM.get(machine.lanes.get(mode.index()).output());
            boolean full = io.itemOutputCapacity(new ItemStack(output)) < 1;
            var state = new State(mode.index(), mode.enabled(), full, water, lava, blazing, aurora);
            var last = samples.get(controller);
            if (last != null && last.value().equals(state)) return last.version();
            long revision = last == null ? 1 : last.version() + 1;
            samples.put(controller, new Sample(revision, state));
            return revision;
        }
        @Override public State snapshot(UiServerContext ctx) {
            var controller = owner(machine, ctx);
            var sample = samples.get(controller);
            return sample == null ? State.EMPTY : sample.value();
        }
    }

    public static boolean supports(FactoryControllerMenu menu) { return menu != null && StoneGenerator.find(menu.machineId()) != null; }
    public static boolean otherworld(FactoryControllerMenu menu) { return menu != null && StoneGenerator.OTHERWORLD.id.equals(menu.machineId()); }
    public static int selectButton(int index) {
        if (index < 0 || index >= 6) throw new IllegalArgumentException("Invalid lane index");
        return index;
    }
    public static int enableButton(boolean enabled) { return enabled ? StoneGenerator.RUN : StoneGenerator.STOP; }
    public static boolean ready(ControllerUiSession session) {
        return session.isOpen() && session.supports(COMMAND) && session.state(STATE).isPresent();
    }
    private static State state(ControllerUiSession session) { return session.state(STATE).orElse(State.EMPTY); }
    public static int selected(ControllerUiSession session) { return state(session).index(); }
    public static boolean enabled(ControllerUiSession session) { return state(session).enabled(); }
    public static boolean blocked(ControllerUiSession session) { return state(session).blocked(); }
    public static int water(ControllerUiSession session) { return state(session).water(); }
    public static int lava(ControllerUiSession session) { return state(session).lava(); }
    public static int blazing(ControllerUiSession session) { return state(session).blazing(); }
    public static int aurora(ControllerUiSession session) { return state(session).aurora(); }
}
