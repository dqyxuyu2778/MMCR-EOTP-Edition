package dev.eotp.edition.integration.trinity.client;

import cn.howxu.mmcr.api.recipe.requirement.MachineRequirement;
import cn.howxu.mmcr.compat.jei.MachineRecipeDisplay;
import cn.howxu.mmcr.compat.jei.RecipeDetails;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.mmcrextra.integration.CorePortKind;
import dev.mmcrextra.integration.CoreRequirement;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

/** One extra line below MMCR's native duration. MMCR Extra owns the cast icon in the output slot. */
public final class TrinityTurretDetails implements RecipeDetails {
    private static final ResourceLocation POOL = ResourceLocation.fromNamespaceAndPath("kubejs", "trinity_spell_turret");
    private static final ResourceLocation STARLIGHT_POOL = ResourceLocation.fromNamespaceAndPath("kubejs", "starlight_spell_turret");
    @Override public boolean handles(MachineRequirement requirement) { return false; }
    @Override public int order() { return 65; }

    @Override public void append(MachineRecipeDisplay display, List<Row> rows) {
        if (!POOL.equals(display.recipePoolId()) && !STARLIGHT_POOL.equals(display.recipePoolId())) return;
        if (!ModList.get().isLoaded("irons_spellbooks")) return;
        Ports.append(display, rows);
    }

    // The provider is service-loaded even on clients without either optional mod.
    private static final class Ports {
        static void append(MachineRecipeDisplay display, List<Row> rows) {
            for (var req : display.recipe().runtimeRequirements()) {
                if (!(req instanceof CoreRequirement cast) || !cast.kind().equals(CorePortKind.SPELL_OUTPUT.familyId())) continue;
                var spell = SpellRegistry.getSpell(cast.key().toString());
                if (spell == null || spell == SpellRegistry.none()) continue;
                ResourceLocation port = (cast.continuous() ? CorePortKind.CONTINUOUS_SPELL_OUTPUT
                        : CorePortKind.SPELL_OUTPUT).resourceId();
                Component level = cast.spellLevel() <= 10 ? Component.translatable("enchantment.level." + cast.spellLevel())
                        : Component.literal(Integer.toString(cast.spellLevel()));
                Component title = Component.translatable(spell.getComponentId()).append(" ").append(level);
                Component label = Component.translatable(port.toLanguageKey("block"));
                var face = port.withPath(path -> "textures/block/overlay/port/" + path + ".png");
                var line = new CastLine(title, label, face);
                rows.add(new Row(title.copy().append(" · ").append(label), null, List.of(title, label), line));
                return;
            }
        }
    }

    /** Use the width supplied by MMCR so long translations never cover the recipe transfer button. */
    private record CastLine(Component name, Component port, ResourceLocation face) implements RecipeDetails.Renderer {
        @Override public void draw(GuiGraphics g, int x, int y, int width) {
            if (width <= 0) return;
            var font = Minecraft.getInstance().font;
            int text = font.width(name);
            int wanted = text + 17 + font.width(port);
            float scale = Math.min(1f, (float)width / wanted);
            var pose = g.pose();
            pose.pushPose();
            try {
                pose.translate(x, y + (1f - scale) * 4.5f, 0);
                pose.scale(scale, scale, 1);
                g.drawString(font, name, 0, 0, 0xFF30363D, false);
                g.drawString(font, port, text + 17, 0, 0xFF41464B, false);
                pose.translate(text + 5, 0, 0);
                // Both 16px port overlays have a 6x6 glyph surrounded by transparent texels.
                pose.scale(1.5f, 1.5f, 1);
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                try {
                    g.blit(face, 0, 0, 5, 5, 6, 6, 16, 16);
                } finally {
                    RenderSystem.disableBlend();
                }
            } finally {
                pose.popPose();
            }
        }
    }
}
