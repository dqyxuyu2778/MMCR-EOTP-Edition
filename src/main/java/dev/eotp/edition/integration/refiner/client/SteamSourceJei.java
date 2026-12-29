package dev.eotp.edition.integration.refiner.client;

import com.mojang.serialization.Codec;
import dev.eotp.core.compat.aurora.SpecialSource;
import dev.eotp.edition.compat.aurora.client.SourceSprite;
import java.util.List;
import mezz.jei.api.ingredients.*;
import mezz.jei.api.ingredients.subtypes.UidContext;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.TooltipFlag;

public record SteamSourceJei(int amount) {
    public static final IIngredientType<SteamSourceJei> TYPE=()->SteamSourceJei.class;
    public static final Codec<SteamSourceJei> CODEC=Codec.intRange(1,Integer.MAX_VALUE).xmap(SteamSourceJei::new,SteamSourceJei::amount);
    public static final class Helper implements IIngredientHelper<SteamSourceJei> {
        public IIngredientType<SteamSourceJei> getIngredientType(){return TYPE;}
        public String getDisplayName(SteamSourceJei s){return Component.translatable(SpecialSource.STEAM.translationKey()).getString();}
        public String getUniqueId(SteamSourceJei s,UidContext ctx){return SpecialSource.STEAM.id.toString();}
        public Object getUid(SteamSourceJei s,UidContext ctx){return SpecialSource.STEAM.id;}
        public ResourceLocation getResourceLocation(SteamSourceJei s){return SpecialSource.STEAM.id;}
        public long getAmount(SteamSourceJei s){return s.amount();}
        public SteamSourceJei copyWithAmount(SteamSourceJei s,long n){return new SteamSourceJei(Math.clamp(n,1,Integer.MAX_VALUE));}
        public SteamSourceJei copyIngredient(SteamSourceJei s){return s;}
        public SteamSourceJei normalizeIngredient(SteamSourceJei s){return new SteamSourceJei(1);}
        public String getErrorInfo(SteamSourceJei s){return String.valueOf(s);}
    }
    public static final class Renderer implements IIngredientRenderer<SteamSourceJei> {
        public void render(GuiGraphics g,SteamSourceJei s){SourceSprite.draw(SpecialSource.STEAM,g,0,0,16,16);}
        public List<Component> getTooltip(SteamSourceJei s,TooltipFlag flag){
            return List.of(Component.translatable("jei.eotp_core.hymn.steam",s.amount()));
        }
    }
}
