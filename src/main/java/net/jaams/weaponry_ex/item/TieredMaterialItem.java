package net.jaams.weaponry_ex.item;

import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.tooltip.TierTooltip;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public class TieredMaterialItem extends Item {

    private final TierDefinition tier;

    public TieredMaterialItem(Properties properties, TierDefinition owner) {
        super(properties);
        this.tier = owner;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        TierTooltip.add(tier, stack, tooltip);
    }

    /** Its name in the colour and style of the definition, read while the game runs. */
    @Override
    public net.minecraft.network.chat.Component getName(ItemStack stack) {
        return TierItemHooks.name(tier, super.getName(stack));
    }

    /** The rarity of the definition, read while the game runs (enchanted, one step up, as the game does). */
    @Override
    public net.minecraft.world.item.Rarity getRarity(ItemStack stack) {
        return TierItemHooks.rarity(tier, stack, super.getRarity(stack));
    }
}
