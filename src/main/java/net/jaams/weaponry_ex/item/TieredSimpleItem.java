package net.jaams.weaponry_ex.item;

import net.jaams.weaponry.item.shinerite.ShineriteSimpleItem;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.TierHitEffects;
import net.jaams.weaponry_ex.tooltip.TierTooltip;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public class TieredSimpleItem extends ShineriteSimpleItem {

    private final int defaultColor;
    private final int enchantValue;
    private final TierDefinition tier;

    public TieredSimpleItem(Item.Properties properties, int defaultColor, int enchantValue,
            TierDefinition owner) {
        super(properties);
        this.defaultColor = defaultColor;
        this.enchantValue = enchantValue;
        this.tier = owner;
    }

    @Override
    public int getDefaultColor() {
        return defaultColor;
    }

    @Override
    public int getEnchantmentValue() {
        return TierItemHooks.enchantability(tier, this, enchantValue);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        TierTooltip.add(tier, stack, tooltip);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        boolean result = super.hurtEnemy(stack, target, attacker);
        // A gun with an attack damage of its own is a melee weapon too: hitting wears it, as the base mod's guns that
        // hit (the Netherite or Enderium shotgun) do.
        var owner = net.jaams.weaponry_ex.registry.TieredItems.owner(stack);
        if (owner != null && owner.spec() != null && tier.stats(owner.spec()).attack_damage != null) {
            stack.hurtAndBreak(1, attacker, entity -> entity.broadcastBreakEvent(net.minecraft.world.entity.EquipmentSlot.MAINHAND));
            result = true;
        }
        TierHitEffects.apply(tier, target, attacker, stack);
        return result;
    }
    /** Its own attack damage and speed, and the extra attributes, read from the definition while the game runs. */
    @Override
    public com.google.common.collect.Multimap<net.minecraft.world.entity.ai.attributes.Attribute,
            net.minecraft.world.entity.ai.attributes.AttributeModifier> getAttributeModifiers(
            net.minecraft.world.entity.EquipmentSlot slot, ItemStack stack) {
        return TierItemHooks.attributes(tier, this, slot, super.getAttributeModifiers(slot, stack));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return TierItemHooks.foil(tier, super.isFoil(stack));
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
