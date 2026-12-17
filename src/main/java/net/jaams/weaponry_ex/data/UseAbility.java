package net.jaams.weaponry_ex.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.world.item.ItemStack;

/**
 * What a right click with the weapon does ({@code on_use}), then waiting {@code cooldown} ticks (the item shows it as
 * the white shade of an ender pearl):
 *
 * <pre>
 * "on_use": {
 *     "enabled": true,
 *     "ability": "dash",                 dash, leap, projectile, shockwave, heal, effect
 *     "cooldown": 60,                    ticks (20 a second)
 *     "power": 1.0,                      how far a dash or leap goes, how fast a projectile flies
 *     "damage": 4.0,                     shockwave damage, or the arrow's
 *     "radius": 3.0,                     shockwave radius
 *     "projectile": "minecraft:arrow",   arrow, snowball, small_fireball, fireball, wither_skull, or any projectile
 *     "effect": "minecraft:speed",       effect: what the user gets
 *     "amplifier": 0, "duration": 100,
 *     "heal": 4.0,                       heal: half hearts
 *     "durability_cost": 1,
 *     "sneak": false,                    only while sneaking (the weapon's own right click works standing)
 *     "sound": { "sound": "minecraft:entity.breeze.wind_burst" },
 *     "particle": "minecraft:cloud",
 *     "show_tooltip": true
 * }
 * </pre>
 *
 * Weapons that have a right click of their own (guns, a blocking katana) keep it while standing when {@code sneak} is
 * true; with it false the ability takes the right click.
 */
public class UseAbility {

    public static final List<String> ABILITIES = List.of("dash", "leap", "projectile", "shockwave", "heal", "effect");

    public boolean enabled = false;

    public String ability = "dash";

    public int cooldown = 60;

    public float power = 1.0F;

    public float damage = 4.0F;

    public float radius = 3.0F;

    public String projectile = "minecraft:arrow";

    public String effect = "minecraft:speed";

    public int amplifier = 0;

    public int duration = 100;

    public float heal = 4.0F;

    public int durability_cost = 1;

    public boolean sneak = false;

    public SoundSpec sound = new SoundSpec();

    public String particle;

    public boolean show_tooltip = true;

    public List<String> only_items = new ArrayList<>();

    public List<String> exclude_items = new ArrayList<>();

    public boolean applies(String weapon, ItemStack stack) {
        return enabled && ItemFilters.included(only_items, exclude_items, weapon, stack);
    }

    /** The ability's name in lower case, "dash" for anything unknown. */
    public String kind() {
        String value = ability == null ? "dash" : ability.trim().toLowerCase(Locale.ROOT);
        return ABILITIES.contains(value) ? value : "dash";
    }
}
