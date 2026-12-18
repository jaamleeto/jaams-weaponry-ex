package net.jaams.weaponry_ex.data;

import java.util.List;
import java.util.Map;
import java.util.Set;

public record WeaponSpec(
        String name,
        Kind kind,
        String tag,
        float damageBonus,
        float attackModifier,
        float attackSpeed,
        int usesOffset,
        int enchantOffset
) {

    public enum Kind {
        SWORD, AXE, PICKAXE, SIMPLE, BLADED_GUN, GAUNTLET, BOW, CROSSBOW
    }

    private static final String BLADED_SUFFIX = "_bladed";

    public String label() {
        StringBuilder out = new StringBuilder();
        for (String part : registryName().split("_")) {
            if (part.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    public String registryName() {
        return name.endsWith(BLADED_SUFFIX)
                ? name.substring(0, name.length() - BLADED_SUFFIX.length())
                : name;
    }

    private static final Set<String> ITEM_ONLY = Set.of("gauntlet");

    /** The weapons made from the base mod's own items (a class of their own each, see UniqueItems). */
    public static final Set<String> UNIQUE = Set.of("rustic_whip", "nunchaku", "bokken", "tessen", "royal_sword", "royal_spear", "royal_rapier", "royal_axe", "giant_shuriken", "pronged_kunai", "hunters_boomerang", "war_pick", "flint_hammer", "flint_mallet", "sharp_stone_blade", "short_bow", "flat_bow", "compound_bow", "hunters_bow", "royal_bow", "hunters_crossbow", "royal_crossbow", "great_crossbow", "stake_crossbow", "broom");

    public boolean itemOnly() {
        return ITEM_ONLY.contains(name) || UNIQUE.contains(name);
    }

    public boolean unique() {
        return UNIQUE.contains(name);
    }

    public static final List<WeaponSpec> WEAPONS = List.of(
            new WeaponSpec("gauntlet", Kind.GAUNTLET, "gauntlets", 1.0F, 0, -2.4F, 0, 0),
            new WeaponSpec("dagger", Kind.SWORD, "daggers", 0.0F, 3, -1.8F, 0, 0),
            new WeaponSpec("dagger_reverse", Kind.SWORD, "reverse_daggers", -0.5F, 3, -1.4F, 0, 0),
            new WeaponSpec("knuckle", Kind.SWORD, "knuckles", 0.5F, 3, -1.6F, 0, 0),
            new WeaponSpec("cleaver", Kind.SWORD, "cleavers", 3.0F, 3, -3.2F, 0, 0),
            new WeaponSpec("ring", Kind.SWORD, "rings", 1.0F, 3, -1.8F, 0, 0),
            new WeaponSpec("kama", Kind.SWORD, "kamas", 1.5F, 3, -2.2F, 0, 0),
            new WeaponSpec("claw", Kind.SWORD, "claws", 1.0F, 3, -2.0F, 0, 0),
            new WeaponSpec("spear", Kind.SWORD, "spears", 2.0F, 3, -2.6F, 0, 0),
            new WeaponSpec("machete", Kind.SWORD, "machetes", 2.5F, 3, -2.5F, 100, 0),
            new WeaponSpec("katar", Kind.SWORD, "katars", 3.0F, 3, -2.6F, 100, 0),
            new WeaponSpec("sickle", Kind.SWORD, "sickles", 2.0F, 3, -2.2F, 100, 0),
            new WeaponSpec("butterfly_sword", Kind.SWORD, "butterfly_swords", 4.0F, 3, -2.6F, 100, 0),
            new WeaponSpec("hook_sword", Kind.SWORD, "hook_swords", 4.5F, 3, -2.6F, 100, 0),
            new WeaponSpec("katana", Kind.SWORD, "katanas", 3.5F, 3, -2.2F, 0, 0),
            new WeaponSpec("saw_cleaver", Kind.SWORD, "saw_cleavers", 5.5F, 3, -2.6F, 100, 0),
            new WeaponSpec("saw_cleaver_unfolded", Kind.SWORD, "saw_cleavers_unfolded", 4.5F, 3, -2.8F, 100, 0),
            new WeaponSpec("scythe", Kind.SWORD, "scythes", 6.0F, 3, -3.1F, 100, 0),
            new WeaponSpec("twinblade", Kind.SWORD, "twinblades", 2.0F, 3, -2.2F, 100, 0),
            new WeaponSpec("battle_axe", Kind.AXE, "battle_axes", 10.0F, 1.0F, -3.3F, 100, 0),
            new WeaponSpec("greatsword", Kind.SWORD, "greatswords", 7.0F, 3, -3.2F, 200, 0),
            new WeaponSpec("longsword", Kind.SWORD, "longswords", 5.0F, 3, -2.9F, 200, 0),
            new WeaponSpec("broadsword", Kind.SWORD, "broadswords", 5.0F, 3, -2.8F, 220, 0),
            new WeaponSpec("zweihander", Kind.SWORD, "zweihanders", 5.0F, 3, -3.1F, 220, 0),
            new WeaponSpec("buster_sword", Kind.SWORD, "buster_swords", 9.0F, 3, -3.4F, 300, 0),
            new WeaponSpec("hammer", Kind.PICKAXE, "hammers", 7.0F, 3, -3.4F, 300, 0),
            new WeaponSpec("greathammer", Kind.PICKAXE, "greathammers", 11.0F, 3, -3.6F, 400, 0),
            new WeaponSpec("pistol", Kind.SIMPLE, "pistols", 0.0F, 0, 0.0F, 0, 8),
            new WeaponSpec("scattergun", Kind.SIMPLE, "scatterguns", 2.0F, 0, 0.0F, 0, 8),
            new WeaponSpec("shotgun", Kind.SIMPLE, "shotguns", 5.0F, 0, 0.0F, 50, 8),
            new WeaponSpec("shotgun_bladed", Kind.BLADED_GUN, "shotguns", 6.0F, 0, 0.0F, 100, 8),
            new WeaponSpec("slingshot", Kind.SIMPLE, "slingshots", 1.5F, 0, 0.0F, 0, 8),
            // The other weapons of Jaam's Weaponry, for weapons of their own (the Weapon Editor): a tier does not make
            // them. Their numbers are the base mod's (with a tier damage bonus of 0 and an enchantability of 14).
            new WeaponSpec("rustic_whip", Kind.SWORD, "whips", 0.0F, 0.0F, -2.2F, 0, -12),
            new WeaponSpec("nunchaku", Kind.SWORD, "nunchakus", 0.0F, 3.0F, -2.0F, 0, 1),
            new WeaponSpec("bokken", Kind.SWORD, "bokkens", -3.0F, 3.0F, -2.8F, 0, 1),
            new WeaponSpec("tessen", Kind.SWORD, "tessens", -1.0F, 3.0F, -1.8F, 0, 1),
            new WeaponSpec("royal_sword", Kind.SWORD, "royal_swords", 4.0F, 3.0F, -2.6F, 0, 2),
            new WeaponSpec("royal_spear", Kind.SWORD, "royal_spears", 6.0F, 3.0F, -2.6F, 0, 2),
            new WeaponSpec("royal_rapier", Kind.SWORD, "rapiers", 2.0F, 3.0F, -2.2F, 0, 2),
            new WeaponSpec("royal_axe", Kind.AXE, "royal_axes", 10.0F, 1.0F, -3.2F, 0, 2),
            new WeaponSpec("giant_shuriken", Kind.SWORD, "giant_shurikens", 2.0F, 3.0F, -2.6F, 0, -9),
            new WeaponSpec("pronged_kunai", Kind.SWORD, "pronged_kunais", 0.0F, 3.0F, -2.2F, 0, -9),
            new WeaponSpec("hunters_boomerang", Kind.SWORD, "boomerangs", -0.5F, 3.0F, -1.8F, 0, 1),
            new WeaponSpec("war_pick", Kind.PICKAXE, "war_picks", 6.0F, 1.0F, -2.5F, 0, -12),
            new WeaponSpec("flint_hammer", Kind.PICKAXE, "flint_hammers", 1.0F, 3.0F, -3.0F, 0, -9),
            new WeaponSpec("flint_mallet", Kind.PICKAXE, "flint_mallets", -1.0F, 1.0F, -2.2F, 0, 2),
            new WeaponSpec("sharp_stone_blade", Kind.SWORD, "stone_blades", -2.0F, 3.0F, -1.6F, 0, -9),
            new WeaponSpec("short_bow", Kind.BOW, "bows", 0.0F, 0, 0.0F, 0, -13),
            new WeaponSpec("flat_bow", Kind.BOW, "bows", 0.0F, 0, 0.0F, 0, -13),
            new WeaponSpec("compound_bow", Kind.BOW, "bows", 0.0F, 0, 0.0F, 0, -13),
            new WeaponSpec("hunters_bow", Kind.BOW, "bows", 0.0F, 0, 0.0F, 0, -13),
            new WeaponSpec("royal_bow", Kind.BOW, "bows", 0.0F, 0, 0.0F, 0, -13),
            new WeaponSpec("hunters_crossbow", Kind.CROSSBOW, "crossbows", 0.0F, 0, 0.0F, 0, -13),
            new WeaponSpec("royal_crossbow", Kind.CROSSBOW, "crossbows", 0.0F, 0, 0.0F, 0, -13),
            new WeaponSpec("great_crossbow", Kind.CROSSBOW, "crossbows", 0.0F, 0, 0.0F, 0, -13),
            new WeaponSpec("stake_crossbow", Kind.CROSSBOW, "crossbows", 0.0F, 0, 0.0F, 0, -13),
            // The broom: Jaam's Weaponry's BroomItem (a SwordItem of damage bonus -3, modifier 3, speed -2.2,
            // enchantability 2); thrown, sweeping and its traits come from the brooms tag.
            new WeaponSpec("broom", Kind.SWORD, "brooms", -3.0F, 3.0F, -2.2F, 0, -12)
    );

    public static final List<String> TAB_ORDER = List.of(
            "dagger", "gauntlet", "knuckle", "cleaver", "ring", "kama", "claw", "machete", "katar",
            "hammer", "battle_axe", "sickle", "longsword", "zweihander", "greatsword",
            "broadsword", "buster_sword", "katana", "butterfly_sword", "hook_sword",
            "scythe", "greathammer", "spear", "twinblade", "saw_cleaver", "pistol",
            "scattergun", "shotgun", "shotgun_bladed", "slingshot", "rustic_whip", "nunchaku", "bokken", "tessen", "royal_sword", "royal_spear", "royal_rapier", "royal_axe", "giant_shuriken", "pronged_kunai", "hunters_boomerang", "war_pick", "flint_hammer", "flint_mallet", "sharp_stone_blade", "short_bow", "flat_bow", "compound_bow", "hunters_bow", "royal_bow", "hunters_crossbow", "royal_crossbow", "great_crossbow", "stake_crossbow", "broom");

    public static final List<String> RANGED_WEAPONS = List.of(
            "pistol", "scattergun", "shotgun", "shotgun_bladed", "slingshot");

    /** Bows and crossbows (their own animations of pulling and loading). */
    public boolean bow() {
        return kind == Kind.BOW;
    }

    public boolean crossbow() {
        return kind == Kind.CROSSBOW;
    }

    public static final Map<String, List<String>> EXTRA_TAGS = Map.of(
            "shotgun_bladed", List.of("misc/bladed_shotgun"));

    public static final Map<String, String> PRESET_ALIASES = Map.of(
            "shotgun_bladed", "shotgun_axe");

    public String preset() {
        return PRESET_ALIASES.getOrDefault(name, name);
    }

    private static final Map<String, WeaponSpec> BY_NAME = WEAPONS.stream()
            .collect(java.util.stream.Collectors.toUnmodifiableMap(WeaponSpec::name, w -> w));

    public static WeaponSpec byName(String name) {
        return BY_NAME.get(name);
    }

    public static final List<String> MELEE_WEAPONS = WEAPONS.stream()
            .filter(w -> !RANGED_WEAPONS.contains(w.name()))
            .map(WeaponSpec::name)
            .toList();
}
