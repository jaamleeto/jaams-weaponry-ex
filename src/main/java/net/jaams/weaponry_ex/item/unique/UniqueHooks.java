package net.jaams.weaponry_ex.item.unique;

import java.util.UUID;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;

import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.data.WeaponStats;
import net.jaams.weaponry_ex.item.TierItemHooks;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;

/**
 * What the unique weapons read from their definition: the base mod's items have their numbers built in, so their
 * durability and their attack damage and speed are given here in place of those (the same formulas as every other
 * weapon: the tier's damage bonus on top of the weapon's own, or the weapon's numbers of its own).
 */
public final class UniqueHooks {

    private static final UUID BASE_DAMAGE = UUID.fromString("CB3F55D3-645C-4F38-A497-9C13A33DB5CF");
    private static final UUID BASE_SPEED = UUID.fromString("FA233E1C-4180-4865-B01B-BCCE9785ACA3");

    private UniqueHooks() {
    }

    public static int durability(TierDefinition tier, WeaponSpec spec) {
        Integer own = tier.stats(spec).durability;
        return Math.max(1, own != null ? own : tier.properties.durability + spec.usesOffset());
    }

    /** The base item's attributes with the damage and speed of the definition (melee weapons only). */
    public static Multimap<Attribute, AttributeModifier> attributes(TierDefinition tier, WeaponSpec spec, Item item,
            EquipmentSlot slot, Multimap<Attribute, AttributeModifier> made) {
        if (slot != EquipmentSlot.MAINHAND || spec.bow() || spec.crossbow()) {
            return TierItemHooks.attributes(tier, item, slot, made);
        }
        WeaponStats stats = tier.stats(spec);
        double damage = stats.attack_damage != null ? stats.attack_damage
                : 1.0D + (spec.kind() == WeaponSpec.Kind.AXE ? spec.attackModifier() : (int) spec.attackModifier())
                        + spec.damageBonus() + tier.properties.attack_damage_bonus;
        double speed = stats.attack_speed != null ? stats.attack_speed : 4.0D + spec.attackSpeed();
        ImmutableMultimap.Builder<Attribute, AttributeModifier> out = ImmutableMultimap.builder();
        made.forEach((attribute, modifier) -> {
            boolean base = attribute == Attributes.ATTACK_DAMAGE && BASE_DAMAGE.equals(modifier.getId())
                    || attribute == Attributes.ATTACK_SPEED && BASE_SPEED.equals(modifier.getId());
            if (!base) {
                out.put(attribute, modifier);
            }
        });
        out.put(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_DAMAGE, "Weapon modifier", damage - 1.0D,
                AttributeModifier.Operation.ADDITION));
        out.put(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_SPEED, "Weapon modifier", speed - 4.0D,
                AttributeModifier.Operation.ADDITION));
        return TierItemHooks.attributes(tier, item, slot, out.build());
    }
}
