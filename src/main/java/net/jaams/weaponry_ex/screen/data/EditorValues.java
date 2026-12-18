package net.jaams.weaponry_ex.screen.data;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Rarity;

/**
 * The values the editors offer in their pickers (all of them can still be typed: these are suggestions), and the
 * numbers a weapon ends up with, worked out as the items work them out.
 */
public final class EditorValues {

    public static final List<String> RARITIES = List.of("common", "uncommon", "rare", "epic");
    public static final List<String> RECIPE_TYPES = List.of("none", "normal", "smithing");
    public static final List<String> MATERIAL_TYPES = List.of("ingot", "compressed", "gem");
    public static final List<String> BONUS_MODES = List.of("flat", "percent_target_missing", "percent_attacker_missing", "percent_max");

    public static final List<String> OPERATIONS = List.of("addition", "multiply_base", "multiply_total");
    public static final List<String> HANDS = List.of("mainhand", "offhand");
    public static final List<String> HELD_SLOTS = List.of("mainhand", "offhand", "either");
    public static final List<String> GLINTS = List.of("default", "always", "never");
    public static final List<String> EMISSIVE = List.of("none", "material", "handle", "both");
    public static final List<String> DYE_LAYERS = List.of("material", "handle");

    private EditorValues() {
    }

    public static List<String> items() {
        return ids(BuiltInRegistries.ITEM);
    }

    public static List<String> blocks() {
        return ids(BuiltInRegistries.BLOCK);
    }

    public static List<String> effects() {
        return ids(BuiltInRegistries.MOB_EFFECT);
    }

    public static List<String> entities() {
        return ids(BuiltInRegistries.ENTITY_TYPE);
    }

    public static List<String> particles() {
        return ids(BuiltInRegistries.PARTICLE_TYPE);
    }

    public static List<String> attributes() {
        return ids(BuiltInRegistries.ATTRIBUTE);
    }

    /** The ids of the mods loaded now. */
    public static List<String> mods() {
        return net.minecraftforge.fml.ModList.get().getMods().stream().map(info -> info.getModId()).sorted().toList();
    }

    public static List<String> weapons() {
        return WeaponSpec.WEAPONS.stream().map(WeaponSpec::name).toList();
    }

    /**
     * The tiers the base mod has (what {@code base_tier} names): every prefix of its daggers, "diamond" from
     * "jaams_weaponry:diamond_dagger".
     */
    public static List<String> baseTiers() {
        TreeSet<String> out = new TreeSet<>();
        for (var id : BuiltInRegistries.ITEM.keySet()) {
            if (id.getNamespace().equals(JaamsWeaponryExMod.BASE_NAMESPACE) && id.getPath().endsWith("_dagger")) {
                out.add(id.getPath().substring(0, id.getPath().length() - "_dagger".length()));
            }
        }
        List<String> all = new ArrayList<>(out);
        // The definitions of this mod: an upgrade from one of them ("ex:frost").
        for (net.jaams.weaponry_ex.registry.TieredItems.TierEntry entry : net.jaams.weaponry_ex.registry.TieredItems.entries()) {
            if (entry.definition().hasMaterials() && !entry.definition().base_mod) {
                all.add("ex:" + entry.definition().id);
            }
        }
        return all;
    }

    private static List<String> ids(Registry<?> registry) {
        // Read once per registry (they do not change once the game is loaded): the editors ask while laying out and
        // on every key typed in a field that names an id.
        IdList cached = IDS.get(registry);
        if (cached == null || cached.size() != registry.keySet().size()) {
            cached = new IdList(registry.keySet().stream().map(Object::toString).sorted().toList());
            IDS.put(registry, cached);
        }
        return cached;
    }

    private static final java.util.Map<Registry<?>, IdList> IDS = new java.util.IdentityHashMap<>();

    /** A sorted list of ids whose "contains" is a lookup, not a walk through thousands of them. */
    private static final class IdList extends java.util.AbstractList<String> implements java.util.RandomAccess {
        private final List<String> ids;
        private final java.util.Set<String> set;

        IdList(List<String> ids) {
            this.ids = ids;
            this.set = new java.util.HashSet<>(ids);
        }

        @Override
        public String get(int index) {
            return ids.get(index);
        }

        @Override
        public int size() {
            return ids.size();
        }

        @Override
        public boolean contains(Object value) {
            return set.contains(value);
        }
    }

    // --------------------------------------------------------------------------------------------
    // Stats
    // --------------------------------------------------------------------------------------------

    /** What a weapon of a definition ends up with; NaN for what it does not have (a gun has no melee damage). */
    public record Stats(double damage, double speed, int durability, int enchantability) {
    }

    public static Stats stats(JsonObject json, WeaponSpec spec) {
        return stats(DefinitionFiles.number(json, "properties.attack_damage_bonus", 0.0D),
                (int) DefinitionFiles.number(json, "properties.durability", 1461),
                (int) DefinitionFiles.number(json, "properties.enchantability", 14), spec, own(json, spec));
    }

    /** The numbers of a weapon of a tier with these values, before any of its own ({@code weapon_stats}). */
    public static Stats stats(double tierBonus, int tierDurability, int tierEnchantability, WeaponSpec spec,
            @javax.annotation.Nullable JsonObject own) {
        double bonus = tierBonus + spec.damageBonus();
        int durability = tierDurability + spec.usesOffset();
        int enchant = tierEnchantability + spec.enchantOffset();
        double damage = switch (spec.kind()) {
            // SwordItem and DiggerItem: the modifier (whole for swords and pickaxes) plus the tier's bonus, plus the
            // player's own 1 the tooltip adds.
            case SWORD, PICKAXE -> 1.0D + (int) spec.attackModifier() + bonus;
            case AXE -> 1.0D + spec.attackModifier() + bonus;
            case GAUNTLET -> 1.0D + bonus;
            case BLADED_GUN -> 5.0D;
            default -> Double.NaN;
        };
        double speed = switch (spec.kind()) {
            case SWORD, PICKAXE, AXE, GAUNTLET -> 4.0D + spec.attackSpeed();
            case BLADED_GUN -> 1.6D;
            default -> Double.NaN;
        };
        if (own != null) {
            damage = own.has("attack_damage") ? own.get("attack_damage").getAsDouble() : damage;
            speed = own.has("attack_speed") ? own.get("attack_speed").getAsDouble() : speed;
            durability = own.has("durability") ? own.get("durability").getAsInt() : durability;
            enchant = own.has("enchantability") ? own.get("enchantability").getAsInt() : enchant;
        }
        return new Stats(damage, speed, durability, enchant);
    }

    /** "*" and then the weapon's own entry of weapon_stats, merged (only the numbers). */
    @javax.annotation.Nullable
    public static JsonObject own(JsonObject json, WeaponSpec spec) {
        com.google.gson.JsonElement all = DefinitionFiles.get(json, "weapon_stats.*");
        com.google.gson.JsonElement mine = DefinitionFiles.get(json, "weapon_stats." + spec.name());
        if ((all == null || !all.isJsonObject()) && (mine == null || !mine.isJsonObject())) {
            return null;
        }
        JsonObject out = new JsonObject();
        for (com.google.gson.JsonElement part : new com.google.gson.JsonElement[] { all, mine }) {
            if (part != null && part.isJsonObject()) {
                for (String key : List.of("attack_damage", "attack_speed", "durability", "enchantability")) {
                    com.google.gson.JsonElement value = part.getAsJsonObject().get(key);
                    if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
                        out.add(key, value);
                    }
                }
            }
        }
        return out;
    }

    /** A weapon of a vanilla tier (by the game's own Tiers), when the base mod has no item for it. */
    public static Stats vanilla(String tier, WeaponSpec spec) {
        net.minecraft.world.item.Tiers vanilla = switch (tier) {
            case "wooden" -> net.minecraft.world.item.Tiers.WOOD;
            case "stone" -> net.minecraft.world.item.Tiers.STONE;
            case "iron" -> net.minecraft.world.item.Tiers.IRON;
            case "golden" -> net.minecraft.world.item.Tiers.GOLD;
            case "netherite" -> net.minecraft.world.item.Tiers.NETHERITE;
            default -> net.minecraft.world.item.Tiers.DIAMOND;
        };
        return stats(vanilla.getAttackDamageBonus(), vanilla.getUses(), vanilla.getEnchantmentValue(), spec, null);
    }

    /** The groups of tiers the balance compares with: the game's, those of Jaam's Weaponry, those of this mod. */
    public static final List<String> COMPARE_GROUPS = List.of("vanilla", "weaponry", "extended");

    /** The tiers of the game, from weakest to strongest (as the base mod names its weapons). */
    public static final List<String> VANILLA_TIERS = List.of("wooden", "stone", "iron", "golden", "diamond", "netherite");

    private static final java.util.Map<String, Integer> TIER_COLORS = java.util.Map.ofEntries(
            java.util.Map.entry("wooden", 0xFF9C7A4B), java.util.Map.entry("stone", 0xFF8F8F8F),
            java.util.Map.entry("iron", 0xFFD8D8D8), java.util.Map.entry("golden", 0xFFFCDB4A),
            java.util.Map.entry("diamond", 0xFF4AEDD9), java.util.Map.entry("netherite", 0xFF6E5A5A),
            java.util.Map.entry("copper", 0xFFE77C56), java.util.Map.entry("rosegold", 0xFFE8A0A0),
            java.util.Map.entry("electrum", 0xFFE8D36B), java.util.Map.entry("enderium", 0xFF2F9F98),
            java.util.Map.entry("shinerite", 0xFFB4B4DC));

    /** A tier to compare with: its name, the colour of its bar and the numbers of its version of the weapon. */
    public record Compared(String id, Component name, int color, Stats stats) {
    }

    /**
     * The same weapon in the tiers of a group, read from the items the game registered (so their numbers are exactly
     * the game's): the base mod's {@code <tier>_<weapon>} items, or this mod's other tiers. A vanilla tier the base
     * mod has no such weapon for is worked out from the game's tier. {@code exclude} is the tier being edited.
     */
    public static List<Compared> compare(WeaponSpec spec, String group, @javax.annotation.Nullable String exclude) {
        List<Compared> out = new ArrayList<>();
        String suffix = "_" + spec.registryName();
        switch (group) {
            case "weaponry" -> {
                for (var id : BuiltInRegistries.ITEM.keySet()) {
                    String path = id.getPath();
                    if (!id.getNamespace().equals(JaamsWeaponryExMod.BASE_NAMESPACE) || !path.endsWith(suffix)) {
                        continue;
                    }
                    String tier = path.substring(0, path.length() - suffix.length());
                    if (VANILLA_TIERS.contains(tier) || tier.isEmpty() || tier.contains("_")) {
                        continue;
                    }
                    out.add(new Compared(tier, Component.literal(words(tier)), TIER_COLORS.getOrDefault(tier, 0xFFAAAAAA),
                            ofItem(BuiltInRegistries.ITEM.get(id))));
                }
            }
            case "extended" -> {
                for (var entry : net.jaams.weaponry_ex.registry.TieredItems.entries()) {
                    String tier = entry.definition().id;
                    int index = entry.specs().indexOf(spec);
                    if (tier.equals(exclude) || entry.definition().base_mod || index < 0 || !entry.weapons().get(index).isPresent()) {
                        continue;
                    }
                    out.add(new Compared(tier, Component.literal(entry.definition().display_name == null ? words(tier)
                            : entry.definition().display_name), entry.definition().getColor(),
                            ofItem(entry.weapons().get(index).get())));
                }
            }
            default -> {
                for (String tier : VANILLA_TIERS) {
                    var id = net.minecraft.resources.ResourceLocation.tryBuild(JaamsWeaponryExMod.BASE_NAMESPACE, tier + suffix);
                    Stats stats = id != null && BuiltInRegistries.ITEM.containsKey(id) ? ofItem(BuiltInRegistries.ITEM.get(id))
                            : vanilla(tier, spec);
                    out.add(new Compared(tier, Component.translatableWithFallback("screen.jaams_weaponry_ex.tier." + tier,
                            words(tier)), TIER_COLORS.get(tier), stats));
                }
            }
        }
        return out;
    }

    /** What a registered weapon has: its attack damage and speed as the tooltip shows them, durability, enchantability. */
    public static Stats ofItem(net.minecraft.world.item.Item item) {
        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(item);
        double damage = 1.0D;
        double speed = 4.0D;
        boolean melee = false;
        var modifiers = item.getAttributeModifiers(net.minecraft.world.entity.EquipmentSlot.MAINHAND, stack);
        for (var modifier : modifiers.get(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)) {
            if (modifier.getOperation() == net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION) {
                damage += modifier.getAmount();
                melee = true;
            }
        }
        for (var modifier : modifiers.get(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED)) {
            if (modifier.getOperation() == net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION) {
                speed += modifier.getAmount();
            }
        }
        return new Stats(melee ? damage : Double.NaN, melee ? speed : Double.NaN, stack.getMaxDamage(),
                item.getEnchantmentValue());
    }

    /** "rosegold" as "Rosegold", "dagger_reverse" as "Dagger reverse". */
    private static String words(String id) {
        String text = id.replace('_', ' ');
        return text.isEmpty() ? id : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** The numbers of a tier (for every weapon) that give a weapon of a kind these numbers; damage NaN when it has none. */
    public record TierNumbers(double damageBonus, int durability, int enchantability) {
    }

    /**
     * What the tier's numbers have to be for {@code spec} to end up with {@code target} (the inverse of
     * {@link #stats}): every weapon of the tier moves with it, each by what its kind adds.
     */
    public static TierNumbers fitTo(Stats target, WeaponSpec spec) {
        Stats zero = stats(0.0D, 0, 0, spec, null);
        double bonus = Double.isNaN(target.damage()) || Double.isNaN(zero.damage()) || spec.kind() == WeaponSpec.Kind.BLADED_GUN
                ? Double.NaN : Math.round((target.damage() - zero.damage()) * 2.0D) / 2.0D;
        int durability = Math.max(1, target.durability() - zero.durability());
        int enchant = Math.max(0, target.enchantability() - zero.enchantability());
        return new TierNumbers(bonus, durability, enchant);
    }

    /** Numbers between two (at {@code t}, 0 the first, 1 the second); {@code t} past 1 goes beyond the second. */
    public static Stats between(Stats a, Stats b, double t) {
        return new Stats(a.damage() + (b.damage() - a.damage()) * t, a.speed() + (b.speed() - a.speed()) * t,
                (int) Math.round(a.durability() + (b.durability() - a.durability()) * t),
                (int) Math.round(a.enchantability() + (b.enchantability() - a.enchantability()) * t));
    }

    /** Every sound of the game, mods and packs. */
    public static List<String> sounds() {
        return ids(BuiltInRegistries.SOUND_EVENT);
    }

    /** Projectiles one can shoot with a right click (every entity: a mod's projectile fits too). */
    public static List<String> projectiles() {
        List<String> out = new ArrayList<>(List.of("minecraft:arrow", "minecraft:spectral_arrow", "minecraft:snowball",
                "minecraft:egg", "minecraft:small_fireball", "minecraft:fireball", "minecraft:dragon_fireball",
                "minecraft:wither_skull", "minecraft:shulker_bullet", "minecraft:llama_spit"));
        for (String id : entities()) {
            if (!out.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    public static final List<String> ABILITIES = net.jaams.weaponry_ex.data.UseAbility.ABILITIES;

    public static final List<String> NAME_STYLES = List.of("bold", "italic", "underline", "bold, italic",
            "bold, underline", "strikethrough", "obfuscated");

    /** Damage per second: damage times attacks a second; NaN when the weapon has no melee attack. */
    public static double dps(Stats stats) {
        return Double.isNaN(stats.damage()) || Double.isNaN(stats.speed()) ? Double.NaN : stats.damage() * stats.speed();
    }

    public static Rarity rarity(JsonObject json) {
        String value = DefinitionFiles.string(json, "properties.rarity").trim().toUpperCase(Locale.ROOT);
        try {
            return value.isEmpty() ? Rarity.COMMON : Rarity.valueOf(value);
        } catch (IllegalArgumentException e) {
            return Rarity.COMMON;
        }
    }

    /** "katana" as "Katana", "dagger_reverse" as "Dagger Reverse" (the weapon's own label). */
    public static Component weaponName(WeaponSpec spec) {
        return Component.translatableWithFallback("screen.jaams_weaponry_ex.weapon." + spec.name(), spec.label());
    }

    public static String number(double value) {
        if (Double.isNaN(value)) {
            return "-";
        }
        String text = String.format(Locale.ROOT, "%.1f", value);
        return text.endsWith(".0") ? text.substring(0, text.length() - 2) : text;
    }
}
