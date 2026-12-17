package net.jaams.weaponry_ex.recipe;

import java.util.ArrayList;
import java.util.List;

import net.jaams.weaponry.dyeable.IDyeableItem;
import net.jaams.weaponry_ex.registry.ModRecipeSerializers;
import net.jaams.weaponry_ex.registry.TieredItems;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * Dyeing at a crafting table, as Jaam's Weaponry dyes its gauntlets (an item and one or more dyes), for every dyeable
 * item of the base mod and of this one, except the weapons whose definition says {@code "dyeable": false}.
 *
 * <p>The generated data pack puts it in place of the base mod's own dye recipe ({@code jaams_weaponry:dyeable_recipe}),
 * which would dye every weapon of this mod whatever its definition says. The base mod's items are dyed exactly as
 * before.
 */
public class WeaponryDyeRecipe extends CustomRecipe {

    public WeaponryDyeRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    /** Whether the item can be dyed: any dyeable item, and of this mod only those its definition allows. */
    public static boolean dyeable(ItemStack stack) {
        if (!(stack.getItem() instanceof IDyeableItem)) {
            return false;
        }
        TieredItems.ItemOwner owner = TieredItems.owner(stack);
        if (owner == null) {
            return true;
        }
        return owner.spec() != null ? owner.tier().dyeable(owner.spec()) : owner.tier().properties.dyeable;
    }

    @Override
    public boolean matches(CraftingContainer container, Level level) {
        ItemStack item = ItemStack.EMPTY;
        int dyes = 0;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() instanceof IDyeableItem) {
                if (!item.isEmpty() || !dyeable(stack)) {
                    return false;
                }
                item = stack;
            } else if (stack.getItem() instanceof DyeItem) {
                dyes++;
            } else {
                return false;
            }
        }
        return !item.isEmpty() && dyes > 0;
    }

    @Override
    public ItemStack assemble(CraftingContainer container, RegistryAccess access) {
        ItemStack item = ItemStack.EMPTY;
        List<DyeItem> dyes = new ArrayList<>();
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (stack.getItem() instanceof IDyeableItem) {
                item = stack.copy();
            } else if (stack.getItem() instanceof DyeItem dye) {
                dyes.add(dye);
            }
        }
        return item.isEmpty() || dyes.isEmpty() || !dyeable(item) ? ItemStack.EMPTY : IDyeableItem.dye(item, dyes);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipeSerializers.DYEABLE.get();
    }
}
