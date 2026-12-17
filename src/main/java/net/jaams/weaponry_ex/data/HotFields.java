package net.jaams.weaponry_ex.data;

/**
 * Copying what is read while the game runs from a definition read again onto the one the items use: everything but
 * what makes the items (which items exist, their names, durability, tier numbers, fire resistance, repair item). Used
 * by the editors' "Apply now" and by {@code /jaams weaponry ex reload}.
 */
public final class HotFields {

    private HotFields() {
    }

    public static void copy(TierDefinition next, TierDefinition live) {
        live.display_name = next.display_name;
        live.translations = next.translations;
        live.tooltip = next.tooltip;
        live.tooltip_translations = next.tooltip_translations;
        live.name_overrides = next.name_overrides;
        live.on_hit = next.on_hit;
        live.on_kill = next.on_kill;
        live.on_crit = next.on_crit;
        live.while_held = next.while_held;
        live.on_use = next.on_use;
        live.fx = next.fx;
        live.attributes = next.attributes;
        live.spawn = next.spawn;
        live.loot = next.loot;
        live.textures = next.textures;
        live.tags = next.tags;
        live.weapon_stats = next.weapon_stats;
        // The recipe, but at the table the smithing menus were set up with (that list is made at startup).
        next.recipe.smithing_table = live.recipe.smithing_table;
        live.recipe = next.recipe;
        live.weapon_recipes = next.weapon_recipes;
        live.tier.base_tier = next.tier.base_tier;
        live.properties.color = next.properties.color;
        live.properties.handle_color = next.properties.handle_color;
        live.properties.palette = next.properties.palette;
        live.properties.original_look = next.properties.original_look;
        live.properties.handle_palette = next.properties.handle_palette;
        live.properties.name_color = next.properties.name_color;
        live.properties.name_style = next.properties.name_style;
        live.properties.rarity = next.properties.rarity;
        live.properties.enchantability = next.properties.enchantability;
        live.properties.glint = next.properties.glint;
        live.properties.dyeable = next.properties.dyeable;
        live.properties.dye_layer = next.properties.dye_layer;
        live.properties.emissive = next.properties.emissive;
        live.properties.trail_color = next.properties.trail_color;
        live.changed();
    }

    /** What differs between the two in what only a restart changes ("durability", "only_items"...). */
    public static java.util.List<String> restartChanges(TierDefinition live, TierDefinition next) {
        java.util.List<String> out = new java.util.ArrayList<>();
        check(out, "enabled", live.enabled, next.enabled);
        check(out, "properties.durability", live.properties.durability, next.properties.durability);
        check(out, "properties.speed", live.properties.speed, next.properties.speed);
        check(out, "properties.attack_damage_bonus", live.properties.attack_damage_bonus, next.properties.attack_damage_bonus);
        check(out, "properties.harvest_level", live.properties.harvest_level, next.properties.harvest_level);
        check(out, "properties.fire_resistant", live.properties.fire_resistant, next.properties.fire_resistant);
        check(out, "properties.repair_item", live.properties.repair_item, next.properties.repair_item);
        check(out, "tier.only_items", live.tier.only_items, next.tier.only_items);
        check(out, "tier.exclude_items", live.tier.exclude_items, next.tier.exclude_items);
        check(out, "tier.material_type", live.tier.material_type, next.tier.material_type);
        check(out, "weapon", live.weapon, next.weapon);
        java.util.Set<String> weapons = new java.util.TreeSet<>();
        if (live.weapon_stats != null) {
            weapons.addAll(live.weapon_stats.keySet());
        }
        if (next.weapon_stats != null) {
            weapons.addAll(next.weapon_stats.keySet());
        }
        for (String weapon : weapons) {
            WeaponStats a = live.weapon_stats == null ? null : live.weapon_stats.get(weapon);
            WeaponStats b = next.weapon_stats == null ? null : next.weapon_stats.get(weapon);
            check(out, "weapon_stats." + weapon + ".durability", a == null ? null : a.durability, b == null ? null : b.durability);
        }
        return out;
    }

    private static void check(java.util.List<String> out, String path, Object a, Object b) {
        if (!java.util.Objects.equals(a, b)) {
            out.add(path);
        }
    }
}
