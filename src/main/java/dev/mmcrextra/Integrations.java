package dev.mmcrextra;
import net.neoforged.fml.ModList;
import dev.mmcrextra.integration.*;
public final class Integrations {
 public static boolean has(String... ids) {
  var mods = ModList.get();
  if (mods == null) return false;
  for (String id : ids) if (!mods.isLoaded(id)) return false;
  return true;
 }
 public static boolean revived() {
  return ModList.get() != null && Revived.PRESENT;
 }
 private static final class Revived {
  private static final boolean PRESENT = detect();
  private static boolean detect() {
   var file = ModList.get().getModFileById("botania");
   if (file == null) return false;
   var jar = file.getFile();
   return java.nio.file.Files.isRegularFile(jar.findResource("velrondevs/botania/api/BotaniaCapabilities.class"))
       && java.nio.file.Files.isRegularFile(jar.findResource("velrondevs/botania/common/block/block_entity/AlfheimPortalBlockEntity.class"))
       && !java.nio.file.Files.isRegularFile(jar.findResource("vazkii/botania/neoforge/NeoForgeCommonInitializer.class"));
  }
 }
 public static boolean enabled(CorePortKind k){return switch(k){
  case ANVIL_GRID_INPUT->has("anvilcraft");
  case OPTICAL_BEAM_INPUT->has("create_optical","create");
  case DRAGON_BREATH_INPUT->has("iceandfire") && java.nio.file.Files.isRegularFile(
          ModList.get().getModFileById("iceandfire").getFile().findResource("com/iafenvoy/iceandfire/api/DragonBreathReceiver.class"));
  case BATCH_PROCESSING,BIOME_SENSOR,WEATHER_SENSOR,DIMENSION_SENSOR,MOON_PHASE_SENSOR,TIME_SENSOR->true;
  case ESSENTIA_INPUT,ESSENTIA_OUTPUT,VIS_INPUT,FLUX_INPUT->has("thaumaturge");
  case ME_ESSENTIA_INPUT,ME_ESSENTIA_OUTPUT->has("ae2","thaumaturge","thaumicenergistics_ce");
  case SOUL_ENERGY_INPUT->has("goety");
  case METEOR_OUTPUT->has("neovitae");
  case LUMEN_INPUT->has("astralsorcery");
  case ELEMENT_INPUT->has("elementalcraft");
  case EMBER_INPUT->has("embers");
  case ME_LUMEN_INPUT->has("ae2","astralsorcery","appliedas");
  case RADIATION_SENSOR->has("nuclearcraftneohaul");
  case SPELL_OUTPUT,CONTINUOUS_SPELL_OUTPUT->has("irons_spellbooks");
  case SPIRITUS_INPUT->has("neovitae");
  case APOTHEOSIS_SENSOR,ENTROPY_SENSOR->has("apothic_enchanting");
 };}
 public static boolean family(String name){return java.util.Arrays.stream(CorePortKind.values()).anyMatch(k->k.family().equals(name)&&enabled(k));}
 public static CorePortEntity create(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,CorePortKind k){
  if(!enabled(k))throw new IllegalStateException("Disabled integration "+k);
  return switch(k){
   case VIS_INPUT,FLUX_INPUT->dev.mmcrextra.integration.aura.AuraPortFactory.create(p,s,k);
   case ANVIL_GRID_INPUT->dev.mmcrextra.integration.anvil.AnvilPortFactory.create(p,s,k);
   case OPTICAL_BEAM_INPUT->new dev.mmcrextra.integration.optical.OpticalPort(p,s,k);
   case DRAGON_BREATH_INPUT->dev.mmcrextra.integration.dragon.DragonPortFactory.create(p,s,k);
   case BATCH_PROCESSING->new dev.mmcrextra.batch.BatchHatch(p,s,k);
   case WEATHER_SENSOR,DIMENSION_SENSOR,MOON_PHASE_SENSOR,TIME_SENSOR->new dev.mmcrextra.integration.world.WorldSensorPort(p,s,k);
   case ME_ESSENTIA_INPUT,ME_ESSENTIA_OUTPUT->dev.mmcrextra.integration.optional.MEEssentiaPortFactory.create(p,s,k);
   case SOUL_ENERGY_INPUT->new dev.mmcrextra.integration.goety.SoulEnergyPort(p,s,k);
   case METEOR_OUTPUT->new dev.mmcrextra.integration.meteor.MeteorPort(p,s,k);
   case LUMEN_INPUT->new dev.mmcrextra.integration.lumen.LumenPort(p,s,k);
  case ELEMENT_INPUT->new dev.mmcrextra.integration.element.ElementPort(p,s,k);
  case EMBER_INPUT->new dev.mmcrextra.integration.ember.EmberPort(p,s,k);
  case ME_LUMEN_INPUT->dev.mmcrextra.integration.optional.MECorePortEntityFactory.create(p,s,k);
   case ESSENTIA_INPUT,ESSENTIA_OUTPUT->dev.mmcrextra.integration.optional.EssentiaPortFactory.create(p,s,k);
   case RADIATION_SENSOR->dev.mmcrextra.integration.optional.RadiationPortFactory.create(p,s,k);
   case SPELL_OUTPUT,CONTINUOUS_SPELL_OUTPUT->dev.mmcrextra.integration.optional.SpellPortFactory.create(p,s,k);
   case SPIRITUS_INPUT->dev.mmcrextra.integration.optional.SpiritusPortFactory.create(p,s,k);
   case APOTHEOSIS_SENSOR,ENTROPY_SENSOR->dev.mmcrextra.integration.optional.ApotheosisPortFactory.create(p,s,k);
   default->new CorePortEntity(p,s,k);
  };
 }
}
