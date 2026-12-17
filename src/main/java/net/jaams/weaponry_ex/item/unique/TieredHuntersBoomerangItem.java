package net.jaams.weaponry_ex.item.unique;

import java.util.List;

import javax.annotation.Nullable;

import com.google.common.collect.Multimap;

import net.jaams.weaponry.item.HuntersBoomerangItem;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.TierHitEffects;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.item.TierItemHooks;
import net.jaams.weaponry_ex.tooltip.TierTooltip;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;

/** Jaam's Weaponry's HuntersBoomerangItem with a tier's look, numbers and effects (generated from one template, see UniqueHooks). */
public class TieredHuntersBoomerangItem extends HuntersBoomerangItem {

    private final TierDefinition tier;
    private final WeaponSpec spec;
    private final Ingredient repair;

    public TieredHuntersBoomerangItem(TierDefinition tier, WeaponSpec spec, Ingredient repair) {
        super();
        this.tier = tier;
        this.spec = spec;
        this.repair = repair;
    }

    @Override
    public int getMaxDamage(ItemStack stack) {
        return UniqueHooks.durability(tier, spec);
    }

    @Override
    public boolean isDamageable(ItemStack stack) {
        return true;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        return UniqueHooks.attributes(tier, spec, this, slot, super.getAttributeModifiers(slot, stack));
    }

    @Override
    public int getEnchantmentValue() {
        return TierItemHooks.enchantability(tier, this, tier.properties.enchantability + spec.enchantOffset());
    }

    @Override
    public boolean isValidRepairItem(ItemStack stack, ItemStack material) {
        return !repair.isEmpty() && repair.test(material);
    }

    @Override
    public boolean isFireResistant() {
        return tier.properties.fire_resistant;
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return TierItemHooks.foil(tier, super.isFoil(stack));
    }

    @Override
    public Component getName(ItemStack stack) {
        return TierItemHooks.name(tier, Component.translatable(getDescriptionId(stack)));
    }

    @Override
    public Rarity getRarity(ItemStack stack) {
        return TierItemHooks.rarity(tier, stack, super.getRarity(stack));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        TierTooltip.add(tier, stack, tooltip);
    }

    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        boolean result = super.hurtEnemy(stack, target, attacker);
        TierHitEffects.apply(tier, target, attacker, stack);
        return result;
    }
}
