package dev.eotp.edition.botanical;

import cn.howxu.mmcr.compat.botania.client.ManaJeiAdapter;
import cn.howxu.mmcr.compat.jei.JeiDisplayEntry;
import cn.howxu.mmcr.compat.jei.JeiIngredientAdapter;
import cn.howxu.mmcr.compat.jei.JeiIngredientAdapterRegistry;
import cn.howxu.mmcr.compat.jei.RecipeDetails;
import cn.howxu.mmcr.compat.jei.RecipeIoEntry;
import java.util.Optional;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import net.minecraft.resources.ResourceLocation;

/** Delegate costs to the MMCR mana row. Shown per craft, not multiplied by installed parallel lanes. */
public final class SparkFlowJei implements JeiIngredientAdapter {
    private static final SparkFlowJei INSTANCE = new SparkFlowJei();
    private final ManaJeiAdapter mana = new ManaJeiAdapter();

    public static void register() { JeiIngredientAdapterRegistry.register(INSTANCE); }
    @Override public ResourceLocation typeId() { return SparkFlow.ID; }
    @Override public IIngredientType<?> ingredientType() { return null; }
    @Override public Optional<JeiDisplayEntry> display(RecipeIoEntry entry) {
        if (!(entry.value() instanceof SparkFlow flow)) return Optional.empty();
        return mana.display(new RecipeIoEntry(entry.role(), mana.typeId(), flow, flow.batchAmount(flow.ticks()), 1F));
    }
    @Override public RecipeDetails.Row detailRow(JeiDisplayEntry entry) { return mana.detailRow(entry); }
    @Override public Optional<IRecipeTransferHandler<?, ?>> transferHandler() { return Optional.empty(); }
}
