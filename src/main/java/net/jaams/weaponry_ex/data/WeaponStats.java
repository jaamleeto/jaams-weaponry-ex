package net.jaams.weaponry_ex.data;

import java.util.ArrayList;
import java.util.List;

/**
 * The numbers of one weapon of a tier, in place of what the tier and the weapon's kind give it, in
 * {@code weapon_stats} ({@code "*"} for every weapon, a weapon's own entry on top):
 *
 * <pre>
 * "weapon_stats": {
 *     "katana": {
 *         "attack_damage": 11,        the damage the tooltip shows (with the player's 1)
 *         "attack_speed": 1.8,        the attack speed the tooltip shows
 *         "durability": 2000,
 *         "enchantability": 20,
 *         "dyeable": false,
 *         "attributes": [ { "attribute": "forge:entity_reach", "amount": 0.5 } ]
 *     }
 * }
 * </pre>
 *
 * Damage, speed and durability are given to the item when the game starts; the rest is read while it runs.
 */
public class WeaponStats {

    public Double attack_damage;

    public Double attack_speed;

    public Integer durability;

    public Integer enchantability;

    public Boolean dyeable;

    public List<AttributeEntry> attributes = new ArrayList<>();

    /** The fields of {@code over} that are set, on top of this one's; the attributes of both. */
    public WeaponStats merge(WeaponStats over) {
        WeaponStats out = new WeaponStats();
        out.attack_damage = over != null && over.attack_damage != null ? over.attack_damage : attack_damage;
        out.attack_speed = over != null && over.attack_speed != null ? over.attack_speed : attack_speed;
        out.durability = over != null && over.durability != null ? over.durability : durability;
        out.enchantability = over != null && over.enchantability != null ? over.enchantability : enchantability;
        out.dyeable = over != null && over.dyeable != null ? over.dyeable : dyeable;
        out.attributes = new ArrayList<>();
        if (attributes != null) {
            out.attributes.addAll(attributes);
        }
        if (over != null && over.attributes != null) {
            out.attributes.addAll(over.attributes);
        }
        return out;
    }
}
