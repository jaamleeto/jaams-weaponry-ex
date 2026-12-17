package net.jaams.weaponry_ex.item;

import net.jaams.weaponry.dyeable.IDyeableItem;
import net.jaams.weaponry.util.ModUtils;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.TierHitEffects;
import net.jaams.weaponry_ex.tooltip.TierTooltip;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public class TieredGauntletItem extends Item implements IDyeableItem {

    private static final String HIT_SOUND = "jaams_weaponry:gauntlet_hit";

    private final int defaultColor;
    private final int enchantValue;
    private final float attackDamage;
    private final TierDefinition tier;

    public TieredGauntletItem(Item.Properties properties, float attackDamage, int defaultColor,
            int enchantValue, TierDefinition owner) {
        super(properties);
        this.attackDamage = attackDamage;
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
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return false;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
        if (slot != EquipmentSlot.MAINHAND) {
            return super.getDefaultAttributeModifiers(slot);
        }
        ImmutableMultimap.Builder<Attribute, AttributeModifier> builder = ImmutableMultimap.builder();
        builder.put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_UUID, "Item modifier",
                (double) attackDamage, AttributeModifier.Operation.ADDITION));
        builder.put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_UUID, "Item modifier",
                -2.4D, AttributeModifier.Operation.ADDITION));
        return builder.build();
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        TierTooltip.add(tier, stack, tooltip);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        boolean result = super.hurtEnemy(stack, target, attacker);
        if (target != null && attacker != null) {
            ModUtils.playSound(target, HIT_SOUND);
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
