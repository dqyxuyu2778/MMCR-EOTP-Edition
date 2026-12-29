package dev.eotp.edition.client;

import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class MachinePonder {
    public static void install() {
        dev.eotp.core.client.CorePonder.addScenes(MachinePonder::register);
    }

    private MachinePonder() {}

    static void register(PonderSceneRegistrationHelper<ResourceLocation> scenes) {
        var cloud = controller("aercloud_generator");
        var refiner = controller("hymn_refiner");
        var generator = controller("source_resonance_generator");
        if (BuiltInRegistries.ITEM.containsKey(cloud))
            scenes.addStoryBoard(cloud, "aercloud_factory", MachinePonder::cloud);
        if (BuiltInRegistries.ITEM.containsKey(refiner)) {
            scenes.addStoryBoard(refiner, "refiner_factory", MachinePonder::factory);
            scenes.addStoryBoard(refiner, "refiner_bridges", MachinePonder::bridges).orderAfter("refiner_factory");
        }
        if (BuiltInRegistries.ITEM.containsKey(generator))
            scenes.addStoryBoard(generator, "source_resonance", MachinePonder::resonance);
    }

    private static ResourceLocation controller(String machine) {
        return ResourceLocation.fromNamespaceAndPath("mmcr", machine + "_controller");
    }

    private static void base(SceneBuilder s, int size, float scale) {
        s.configureBasePlate(0, 0, size);
        s.scaleSceneView(scale);
        s.showBasePlate();
        s.idle(8);
    }

    private static void explain(SceneBuilder s, SceneBuildingUtil u, BlockPos at, String text, int ticks) {
        s.overlay().showOutlineWithText(u.select().position(at), ticks).text(text).pointAt(Vec3.atCenterOf(at));
        s.idle(ticks + 4);
    }

    private static void cloud(SceneBuilder s, SceneBuildingUtil u) {
        s.title("aercloud_factory", "The five lanes of the Aercloud Generator");
        base(s, 9, .86f);
        var slot = new BlockPos(4, 2, 4);
        var frame = u.select().fromTo(1, 1, 4, 7, 7, 4).substract(u.select().position(slot));
        s.world().showSection(frame, Direction.DOWN);
        explain(s, u, new BlockPos(4,4,4), "Place the integrated controller in the centre. Leave room for a fluid inlet and an item outlet.", 80);
        s.addKeyframe();
        s.world().showSection(u.select().position(slot), Direction.SOUTH);
        explain(s, u, slot, "Fill the gap between the two Blue Aerclouds with Polished Clorite. This casing can also house a port.", 90);
        s.addKeyframe();
        explain(s, u, new BlockPos(4,4,4), "Open the central controller to see all five lanes. Each lane makes one block every five seconds.", 90);
        explain(s, u, new BlockPos(3,2,4), "The cold and blue lanes each use 100 mB of water. Bounce on a Blue Aercloud within eight blocks to enable the blue lane for twenty seconds.", 110);
        s.addKeyframe();
        var bus = new BlockPos(3,4,4);
        var feed = new BlockPos(5,4,4);
        s.world().setBlock(bus, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("mmcr:item_input_bus")).defaultBlockState(), true);
        explain(s, u, bus, "Fit an item input bus in a casing position. Keep an Ambrosium Block for golden clouds or a Stormflash Block for sterling clouds. Neither is consumed.", 130);
        s.world().setBlock(feed, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("mmcr:fluid_input_hatch")).defaultBlockState(), true);
        explain(s, u, feed, "Golden and sterling lanes each use 100 mB of water. Supply a separate inlet with 100 mB of Deep Pool Poison for Aersmog.", 110);
        s.markAsFinished();
    }

    private static void factory(SceneBuilder s, SceneBuildingUtil u) {
        s.title("refiner_factory", "The three lanes of the Hymn Refiner");
        base(s, 15, .83f);
        var slot = new BlockPos(7,1,7);
        s.world().showSection(u.select().fromTo(1,1,4,13,1,10).substract(u.select().position(slot)), Direction.DOWN);
        explain(s, u, slot, "Build the bottom course of Hymn Bricks from the outside in.", 76);
        s.addKeyframe();
        s.world().showSection(u.select().position(slot), Direction.DOWN);
        explain(s, u, slot, "Complete the floor with one more Hymn Bricks block in the centre, then build upwards.", 78);
        for (int y=2; y<=6; y++) {
            s.world().showSection(u.select().fromTo(1,y,4,13,y,10),Direction.DOWN);
            s.idle(7);
        }
        s.addKeyframe();
        explain(s, u, new BlockPos(7,2,10), "Open the integrated controller at the front to see the Material, Spirit and Soul refining lanes. Both fuel modules must be running.", 90);
        s.markAsFinished();
    }

    private static void bridges(SceneBuilder s, SceneBuildingUtil u) {
        s.title("refiner_bridges", "Bridging the two fuel modules");
        base(s, 19, .77f);
        var left = new BlockPos(3,2,9);
        var right = new BlockPos(15,2,9);
        Selection altar = u.select().fromTo(1,1,8,3,3,10);
        Selection steam = u.select().fromTo(15,1,8,17,3,10);
        s.world().showSection(u.select().fromTo(3,1,6,15,6,12).substract(altar).substract(steam), Direction.DOWN);
        s.idle(15);
        s.world().showSection(u.select().position(left),Direction.EAST);
        explain(s, u, left, "Place a module bridge in the left socket. This one block belongs to both the host and the fuel module.", 83);
        s.world().showSection(altar.copy().substract(u.select().position(left)),Direction.EAST);
        explain(s, u, new BlockPos(2,2,10), "Build the Enchanter fuel module against this bridge using Valkyrie casings. Supply Enchanter fuel through its item bus.", 85);
        s.addKeyframe();
        s.world().showSection(u.select().position(right),Direction.WEST);
        explain(s, u, right, "Fit a second shared bridge into the opposite side of the refiner.", 72);
        s.world().showSection(steam.copy().substract(u.select().position(right)),Direction.WEST);
        explain(s, u, new BlockPos(16,1,10), "Complete the Phoenix casing module on the right and feed Steam Source into its Source input.", 83);
        s.addKeyframe();
        for (int x : new int[]{6,9,12}) {
            s.effects().emitParticles(new Vec3(x+.5,6.8,9.5), s.effects().simpleParticleEmitter(ParticleTypes.END_ROD,new Vec3(0,.05,0)),1,12);
        }
        explain(s, u, new BlockPos(9,2,12), "Both fuel modules must be running. With the matching raw fluids supplied, the three refining lanes can work together.", 92);
        s.markAsFinished();
    }

    private static void feed(SceneBuilder s, BlockPos link, String fuel) {
        var pos = Vec3.atCenterOf(link).add(0,.7,0);
        var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(fuel)).getDefaultInstance();
        var dropped = s.world().createItemEntity(pos.add(0,.4,0), Vec3.ZERO, item);
        s.idle(9);
        s.world().modifyEntity(dropped, Entity::discard);
        s.effects().emitParticles(pos,s.effects().simpleParticleEmitter(ParticleTypes.ENCHANT,new Vec3(0,.05,0)),2,15);
    }

    private static void resonance(SceneBuilder s, SceneBuildingUtil u) {
        s.title("source_resonance", "Generating power with distinct sourcelinks");
        base(s, 11, .86f);
        s.world().showSection(u.select().fromTo(3,1,2,7,4,6),Direction.DOWN);
        var volcanic = new BlockPos(2,1,7);
        var ambrosium = new BlockPos(5,1,8);
        var duplicate = new BlockPos(8,1,7);
        explain(s, u, new BlockPos(5,1,6), "Supply 10 Source per working tick and provide space for FE output. The base rate is 4 FE/t.", 83);
        s.addKeyframe();
        s.world().showSection(u.select().position(volcanic),Direction.DOWN);
        explain(s, u, volcanic, "Place the Volcanic Sourcelink within eight blocks of the machine controller. Placement alone leaves output at 4 FE/t.", 80);
        feed(s, volcanic, "minecraft:coal");
        explain(s, u, volcanic, "Once the link produces Source from coal, the first resonance raises output to 16 FE/t.", 67);
        s.addKeyframe();
        s.world().showSection(u.select().position(ambrosium),Direction.DOWN);
        feed(s, ambrosium, "aether:ambrosium_shard");
        explain(s, u, ambrosium, "Fuel an Ambrosium Sourcelink. A second distinct producer multiplies output again, to 64 FE/t.", 77);
        s.world().showSection(u.select().position(duplicate),Direction.DOWN);
        feed(s, duplicate, "aether:ambrosium_shard");
        explain(s, u, duplicate, "A second link of the same type refreshes that resonance and keeps the rate at 64 FE/t.", 72);
        s.addKeyframe();
        explain(s, u, new BlockPos(7,1,4), "Each type stays resonant for twenty seconds after production. Six distinct active types reach 16,384 FE/t.", 85);
        s.markAsFinished();
    }
}
