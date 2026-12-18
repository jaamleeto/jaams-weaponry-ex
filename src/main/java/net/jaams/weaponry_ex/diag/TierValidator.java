package net.jaams.weaponry_ex.diag;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.BonusDamageHit;
import net.jaams.weaponry_ex.data.ChainHit;
import net.jaams.weaponry_ex.data.Conditions;
import net.jaams.weaponry_ex.data.EntityFilters;
import net.jaams.weaponry_ex.data.ExplosionHit;
import net.jaams.weaponry_ex.data.FireEffect;
import net.jaams.weaponry_ex.data.HitEffect;
import net.jaams.weaponry_ex.data.HitEffectRef;
import net.jaams.weaponry_ex.data.ItemFilters;
import net.jaams.weaponry_ex.data.KnockbackHit;
import net.jaams.weaponry_ex.data.LaunchHit;
import net.jaams.weaponry_ex.data.LifestealHit;
import net.jaams.weaponry_ex.data.LightningHit;
import net.jaams.weaponry_ex.data.ModCondition;
import net.jaams.weaponry_ex.data.OnHit;
import net.jaams.weaponry_ex.data.ParticleHit;
import net.jaams.weaponry_ex.data.RecipeSpec;
import net.jaams.weaponry_ex.data.SpreadHit;
import net.jaams.weaponry_ex.data.StatusEffectHit;
import net.jaams.weaponry_ex.data.SummonHit;
import net.jaams.weaponry_ex.data.TagSection;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.TierProperties;
import net.jaams.weaponry_ex.data.TierRecipe;
import net.jaams.weaponry_ex.data.TierSection;
import net.jaams.weaponry_ex.data.TierTagSection;
import net.jaams.weaponry_ex.data.TierRecipe.RecipeType;
import net.jaams.weaponry_ex.data.TierSection.MaterialType;
import net.jaams.weaponry_ex.data.TooltipSection;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.pack.BaseLang;
import net.jaams.weaponry_ex.pack.PackFactory;
import net.jaams.weaponry_ex.tooltip.TierTooltip;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

public final class TierValidator {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private static final Pattern VALID_ID = Pattern.compile("[a-z0-9_.-]+");

    private static final String NAMESPACE = JaamsWeaponryExMod.ITEM_NAMESPACE;

    private static final int MAX_TOOLTIP_LINE = 256;

    private static final int MAX_SANE_TICKS = 7200;

    private static final float MAX_SANE_POWER = 12.0F;

    private static final float MAX_SANE_HEALING = 20.0F;

    private static final float MAX_SANE_DAMAGE = 20.0F;

    private static final float MAX_SANE_PERCENT = 100.0F;

    private static final float MAX_SANE_KNOCKBACK = 4.0F;

    private static final float MAX_SANE_LAUNCH = 6.0F;

    private static final float MAX_SANE_RADIUS = 16.0F;

    private static final int MAX_SANE_SUMMONS = 16;

    private static final int MAX_SANE_TARGETS = 64;

    private static final int MAX_SANE_PARTICLES = 512;

    private static final List<String> SMITHING_ONLY = List.of("base_tier", "smithing_template", "smithing_table");

    private static final Map<String, KeyType> FIELDS = knownFields(TierDefinition.class);

    private record KeyType(Class<?> raw, Type generic) {
    }

    private TierValidator() {
    }

    private static Map<String, KeyType> knownFields(Class<?> type) {
        Map<String, KeyType> fields = new TreeMap<>();
        for (Class<?> current = type; current != null && current != Object.class;
                current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                if (Modifier.isTransient(modifiers)) {
                    continue;
                }
                if (Modifier.isPublic(modifiers) && !Modifier.isStatic(modifiers)
                        && !fields.containsKey(field.getName())) {
                    fields.put(field.getName(), new KeyType(field.getType(), field.getGenericType()));
                }
            }
        }

        return Collections.unmodifiableMap(fields);
    }

    public static TierReport parse(String json, String source) {
        return parse(json, source, false);
    }

    public static TierReport parse(String json, String source, boolean standalone) {
        TierReport report = new TierReport(source, json);
        if (json == null || json.isBlank()) {
            report.error("is empty - the file is skipped");
            return report;
        }

        JsonObject root;
        try {
            JsonElement element = JsonParser.parseString(json);
            if (element == null || !element.isJsonObject()) {
                report.error("expected a JSON object at the top level, found "
                        + describe(element) + " - the file is skipped");
                return report;
            }
            root = element.getAsJsonObject();
        } catch (JsonParseException e) {
            report.error("is not valid JSON: " + reason(e) + " - the file is skipped");
            return report;
        }

        if (shippedExample(root)) {
            report.quiet();
        }

        normalizeTooltip(root, report);
        checkKeys(root, report);
        checkLegacyLayout(root, report);
        if (checkSections(root, report)) {
            return report;
        }

        String id = readId(root, report);
        if (id == null) {
            return report;
        }

        TierDefinition def;
        try {
            def = GSON.fromJson(root, TierDefinition.class);
        } catch (JsonParseException e) {
            report.error("cannot be read: " + reason(e) + " - the file is skipped");
            return report;
        }
        if (def == null) {
            report.error("is empty - the file is skipped");
            return report;
        }

           def.id = id;
           if (def.display_name == null || def.display_name.isBlank()) {
               def.display_name = capitalize(id);
           }
           def.standalone = standalone;
           report.define(def);
        checkDefinition(def, root, report);

        if (!def.enabled) {
               report.skip("'enabled' is false, so the "
                       + (def.standalone ? "item" : "tier") + " is left out of the game for now");
        }
        return report;
    }

    private static boolean shippedExample(JsonObject root) {
        JsonElement example = root.get("example");
        if (example == null || !example.isJsonPrimitive()
                || !example.getAsJsonPrimitive().isBoolean()
                || !example.getAsBoolean()) {
            return false;
        }
        JsonElement enabled = root.get("enabled");
        return enabled == null || !enabled.isJsonPrimitive()
                || !enabled.getAsJsonPrimitive().isBoolean() || !enabled.getAsBoolean();
    }

    private static String readId(JsonObject root, TierReport report) {
        JsonElement element = root.get("id");
        String id = element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()
                ? element.getAsString().trim()
                : "";
        if (id.isEmpty()) {
            report.error("'id' is missing or is not a string; every item is named after it, so "
                    + "there is nothing to build - the file is skipped");
            return null;
        }
        if (!VALID_ID.matcher(id).matches()) {
            report.error("'id' '" + id + "' is not usable: it must match " + VALID_ID.pattern()
                    + " - the file is skipped");
            return null;
        }
        if (TierDefinition.RESERVED_IDS.contains(id)) {
            report.error("'id' '" + id + "' is used by this mod's own textures and models (\"" + id
                    + "_katana\" is one of them) - the file is skipped");
            return null;
        }
        return id;
    }

    private static void checkKeys(JsonObject root, TierReport report) {
        Set<String> unknown = new LinkedHashSet<>();
        for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
            String key = entry.getKey();
            KeyType field = FIELDS.get(key);
            if (field == null) {
                unknown.add(key);
                continue;
            }
            JsonElement value = entry.getValue();
            if (value.isJsonNull()) {
                report.warn("'" + key + "' is null, so its default is used");
            } else if (!fits(field, value)) {
                report.warn("'" + key + "' should be " + describe(field.raw()) + ", found " + describe(value)
                        + "; the value is read as best it can be");
            }
        }
        if (!unknown.isEmpty()) {
            report.warn("unknown " + (unknown.size() == 1 ? "key " : "keys ")
                    + quoted(unknown) + " - ignored. Known keys: " + String.join(", ", FIELDS.keySet()));
        }
    }

    private static boolean checkSections(JsonObject root, TierReport report) {
        boolean fatal = false;
        for (String name : List.of("properties", "recipe", "tier")) {
            JsonElement element = root.get(name);
            if (element == null) {
                continue;
            }
            if (!element.isJsonObject()) {
                report.warn("'" + name + "' should be a JSON object, found " + describe(element)
                        + ", so the whole section keeps its defaults");
                continue;
            }
            checkSubKeys(element.getAsJsonObject(), sectionType(name), name, report);
        }
        JsonElement tooltip = root.get("tooltip");
        if (tooltip != null && tooltip.isJsonObject()) {
            checkSubKeys(tooltip.getAsJsonObject(), TooltipSection.class, "tooltip", report);
        }
        JsonElement tags = root.get("tags");
        if (tags != null && tags.isJsonObject()) {
            checkSubKeys(tags.getAsJsonObject(), TagSection.class, "tags", report);
            JsonElement tierTag = tags.getAsJsonObject().get("tier_tag");
            if (tierTag != null && tierTag.isJsonObject()) {
                checkSubKeys(tierTag.getAsJsonObject(), TierTagSection.class, "tags.tier_tag", report);
            }
        }
        JsonElement conditions = root.get("conditions");
        if (conditions != null && conditions.isJsonObject()) {
            checkConditions(conditions.getAsJsonObject(), report);
        }
        JsonElement textures = root.get("textures");
        if (textures != null && textures.isJsonObject()) {
            checkSubKeys(textures.getAsJsonObject(), net.jaams.weaponry_ex.data.TextureSection.class, "textures", report);
            JsonElement weapons = textures.getAsJsonObject().get("weapons");
            if (weapons != null && weapons.isJsonObject()) {
                for (Map.Entry<String, JsonElement> entry : weapons.getAsJsonObject().entrySet()) {
                    if (entry.getValue().isJsonObject()) {
                        checkSubKeys(entry.getValue().getAsJsonObject(), net.jaams.weaponry_ex.data.WeaponTextures.class,
                                "textures.weapons." + entry.getKey(), report);
                    }
                }
            }
        }
        if (checkOnHitKeys(root, report)) {
            fatal = true;
        }
        checkTriggerKeys(root, "on_kill", report);
        checkTriggerKeys(root, "on_crit", report);
        checkListKeys(root, "while_held", net.jaams.weaponry_ex.data.HeldEffect.class, report);
        checkListKeys(root, "spawn", net.jaams.weaponry_ex.data.SpawnRule.class, report);
        checkListKeys(root, "loot", net.jaams.weaponry_ex.data.LootRule.class, report);
        checkListKeys(root, "attributes", net.jaams.weaponry_ex.data.AttributeEntry.class, report);
        JsonElement fx = root.get("fx");
        if (fx != null && fx.isJsonObject()) {
            checkSubKeys(fx.getAsJsonObject(), net.jaams.weaponry_ex.data.TierFx.class, "fx", report);
            for (String sound : List.of("hit_sound", "crit_sound", "kill_sound", "equip_sound")) {
                JsonElement each = fx.getAsJsonObject().get(sound);
                if (each != null && each.isJsonObject()) {
                    checkSubKeys(each.getAsJsonObject(), net.jaams.weaponry_ex.data.SoundSpec.class, "fx." + sound, report);
                }
            }
            JsonElement held = fx.getAsJsonObject().get("held_particle");
            if (held != null && held.isJsonObject()) {
                checkSubKeys(held.getAsJsonObject(), net.jaams.weaponry_ex.data.HeldParticle.class, "fx.held_particle", report);
            }
        }
        JsonElement recipes = root.get("weapon_recipes");
        if (recipes != null && recipes.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : recipes.getAsJsonObject().entrySet()) {
                if (WeaponSpec.byName(entry.getKey()) == null) {
                    report.warn("'weapon_recipes." + entry.getKey() + "': '" + entry.getKey() + "' is not a weapon, so it does nothing");
                } else if (entry.getValue().isJsonObject()) {
                    checkSubKeys(entry.getValue().getAsJsonObject(), net.jaams.weaponry_ex.data.WeaponRecipe.class,
                            "weapon_recipes." + entry.getKey(), report);
                }
            }
        }
        JsonElement use = root.get("on_use");
        if (use != null && use.isJsonObject()) {
            checkSubKeys(use.getAsJsonObject(), net.jaams.weaponry_ex.data.UseAbility.class, "on_use", report);
            JsonElement sound = use.getAsJsonObject().get("sound");
            if (sound != null && sound.isJsonObject()) {
                checkSubKeys(sound.getAsJsonObject(), net.jaams.weaponry_ex.data.SoundSpec.class, "on_use.sound", report);
            }
        }
        JsonElement stats = root.get("weapon_stats");
        if (stats != null && stats.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : stats.getAsJsonObject().entrySet()) {
                if (entry.getValue().isJsonObject()) {
                    String at = "weapon_stats." + entry.getKey();
                    checkSubKeys(entry.getValue().getAsJsonObject(), net.jaams.weaponry_ex.data.WeaponStats.class, at, report);
                    checkListKeys(entry.getValue().getAsJsonObject(), "attributes",
                            net.jaams.weaponry_ex.data.AttributeEntry.class, report, at + ".");
                }
            }
        }
        return fatal;
    }

    private static void checkConditions(JsonObject node, TierReport report) {
        checkSubKeys(node, Conditions.class, "conditions", report);
        JsonElement mods = node.get("mods");
        if (mods != null && mods.isJsonArray()) {
            for (int i = 0; i < mods.getAsJsonArray().size(); i++) {
                JsonElement entry = mods.getAsJsonArray().get(i);
                if (entry != null && entry.isJsonObject()) {
                    checkSubKeys(entry.getAsJsonObject(), ModCondition.class, "conditions.mods[" + i + "]", report);
                }
            }
        }
    }

    private static void normalizeTooltip(JsonObject root, TierReport report) {
        JsonElement element = root.get("tooltip");
        if (element == null || !element.isJsonArray()) {
            return;
        }
        JsonObject wrapped = new JsonObject();
        wrapped.add("lines", element);
        root.add("tooltip", wrapped);
        report.warn("'tooltip' is a plain list of lines, so 'exclude_items' cannot be used on it. "
                + "Write it as 'tooltip': { \"lines\": [ ... ], \"exclude_items\": [ ... ] } - the "
                + "lines are read as they are");
    }

    private static Class<?> sectionType(String name) {
        return switch (name) {
            case "properties" -> TierProperties.class;
            case "recipe" -> TierRecipe.class;
            default -> TierSection.class;
        };
    }

    private static final Map<String, String> MOVED_KEYS = movedKeys();

    private static Map<String, String> movedKeys() {
        Map<String, String> moved = new LinkedHashMap<>();
        for (String key : knownFields(TierProperties.class).keySet()) {
            moved.put(key, "properties");
        }
        for (String key : knownFields(TierRecipe.class).keySet()) {
            moved.put(key, "recipe");
        }
        for (String key : knownFields(TierSection.class).keySet()) {
            moved.put(key, "tier");
        }
        return Collections.unmodifiableMap(moved);
    }

    private static void checkLegacyLayout(JsonObject root, TierReport report) {
        Set<String> flat = new LinkedHashSet<>();
        Map<String, String> homes = new LinkedHashMap<>();
        for (String key : MOVED_KEYS.keySet()) {
            if (root.has(key)) {
                flat.add(key);
                homes.put(key, MOVED_KEYS.get(key));
            }
        }
        if (flat.isEmpty()) {
            return;
        }
        StringBuilder where = new StringBuilder();
        for (String key : flat) {
            if (where.length() > 0) {
                where.append(", ");
            }
            where.append('\'').append(key).append("' -> '").append(homes.get(key)).append('.').append(key).append('\'');
        }
        report.error("the keys " + where + " used to sit at the top level and are no longer read. "
                + "Wrap them in a 'properties', 'recipe' or 'tier' object - the file is skipped");
    }

    private static boolean checkOnHitKeys(JsonObject root, TierReport report) {
        JsonElement element = root.get("on_hit");
        if (element == null || !element.isJsonObject()) {
            return false;
        }
        JsonObject onHit = element.getAsJsonObject();
        if (checkLegacyOnHit(onHit, report)) {
            return true;
        }
        checkSubKeys(onHit, OnHit.class, "on_hit", report);
        JsonElement fire = onHit.get("fire");
        if (fire != null && fire.isJsonObject()) {
            checkSubKeys(fire.getAsJsonObject(), FireEffect.class, "on_hit.fire", report);
        }
        checkEffectKeys(onHit, "lightning", LightningHit.class, report);
        checkEffectKeys(onHit, "explosion", ExplosionHit.class, report);
        checkEffectKeys(onHit, "lifesteal", LifestealHit.class, report);
        checkEffectKeys(onHit, "bonus_damage", BonusDamageHit.class, report);
        checkEffectKeys(onHit, "knockback", KnockbackHit.class, report);
        checkEffectKeys(onHit, "launch", LaunchHit.class, report);
        checkEffectKeys(onHit, "summon", SummonHit.class, report);
        checkEffectKeys(onHit, "chain", ChainHit.class, report);
        checkEffectKeys(onHit, "spread", SpreadHit.class, report);
        checkEffectKeys(onHit, "particle", ParticleHit.class, report);
        JsonElement status = onHit.get("status");
        if (status == null || !status.isJsonArray()) {
            return false;
        }
        for (int i = 0; i < status.getAsJsonArray().size(); i++) {
            JsonElement entry = status.getAsJsonArray().get(i);
            if (entry != null && entry.isJsonObject()) {
                checkSubKeys(entry.getAsJsonObject(), StatusEffectHit.class, "on_hit.status[" + i + "]", report);
            }
        }
        return false;
    }

    /** The keys of on_kill and on_crit: the same effects as on_hit. */
    private static void checkTriggerKeys(JsonObject root, String name, TierReport report) {
        JsonElement element = root.get(name);
        if (element == null || !element.isJsonObject()) {
            return;
        }
        JsonObject trigger = element.getAsJsonObject();
        checkSubKeys(trigger, OnHit.class, name, report);
        Map<String, Class<?>> effects = new java.util.LinkedHashMap<>();
        effects.put("fire", FireEffect.class);
        effects.put("lightning", LightningHit.class);
        effects.put("explosion", ExplosionHit.class);
        effects.put("lifesteal", LifestealHit.class);
        effects.put("bonus_damage", BonusDamageHit.class);
        effects.put("knockback", KnockbackHit.class);
        effects.put("launch", LaunchHit.class);
        effects.put("summon", SummonHit.class);
        effects.put("chain", ChainHit.class);
        effects.put("spread", SpreadHit.class);
        effects.put("particle", ParticleHit.class);
        for (Map.Entry<String, Class<?>> effect : effects.entrySet()) {
            JsonElement value = trigger.get(effect.getKey());
            if (value != null && value.isJsonObject()) {
                checkSubKeys(value.getAsJsonObject(), effect.getValue(), name + "." + effect.getKey(), report);
            }
        }
        checkListKeys(trigger, "status", StatusEffectHit.class, report, name + ".");
    }

    private static void checkListKeys(JsonObject root, String key, Class<?> type, TierReport report) {
        checkListKeys(root, key, type, report, "");
    }

    /** Each entry of a list ("while_held", "spawn"...) against the keys of its class. */
    private static void checkListKeys(JsonObject root, String key, Class<?> type, TierReport report, String prefix) {
        JsonElement list = root.get(key);
        if (list == null) {
            return;
        }
        if (!list.isJsonArray()) {
            report.warn("'" + prefix + key + "' should be a list, found " + describe(list) + "; it is ignored");
            return;
        }
        for (int i = 0; i < list.getAsJsonArray().size(); i++) {
            JsonElement entry = list.getAsJsonArray().get(i);
            if (entry != null && entry.isJsonObject()) {
                checkSubKeys(entry.getAsJsonObject(), type, prefix + key + "[" + i + "]", report);
            }
        }
    }

    private static void checkEffectKeys(JsonObject onHit, String key, Class<?> type, TierReport report) {
        JsonElement value = onHit.get(key);
        if (value != null && value.isJsonObject()) {
            checkSubKeys(value.getAsJsonObject(), type, "on_hit." + key, report);
        }
    }

    private static final List<String> LEGACY_ON_HIT =
            List.of("fire", "fire_chance", "fire_ticks", "fire_max_ticks", "max_ticks");

    private static boolean checkLegacyOnHit(JsonObject onHit, TierReport report) {
        Set<String> flat = new LinkedHashSet<>();
        for (String key : LEGACY_ON_HIT) {
            JsonElement value = onHit.get(key);
            if (value == null) {
                continue;
            }
            if (!key.equals("fire") || !value.isJsonObject()) {
                flat.add(key);
            }
        }
        if (flat.isEmpty()) {
            return false;
        }
        report.error("'on_hit." + String.join("', 'on_hit.", flat) + "' belong to the old flat layout and "
                + "cannot be read. Each hit effect now has its own subcategory with a single 'ticks' "
                + "value, so use "
                + "'on_hit.fire': { \"enabled\": true, \"chance\": 1.0, \"ticks\": 100 } "
                + "and 'on_hit.status': [ { \"enabled\": true, \"chance\": 1.0, \"effect\": "
                + "\"minecraft:poison\", \"ticks\": 80, \"amplifier\": 0 } ] - the file is skipped");
        return true;
    }

    private static void checkSubKeys(JsonObject node, Class<?> type, String path, TierReport report) {
        Map<String, KeyType> known = knownFields(type);
        Set<String> unknown = new LinkedHashSet<>();
        for (Map.Entry<String, JsonElement> entry : node.entrySet()) {
            String key = entry.getKey();
            KeyType field = known.get(key);
            if (field == null) {
                unknown.add(key);
                continue;
            }
            JsonElement value = entry.getValue();
            if (value.isJsonNull()) {
                report.warn("'" + path + "." + key + "' is null, so its default is used");
            } else if (!fits(field, value)) {
                report.warn("'" + path + "." + key + "' should be " + describe(field.raw()) + ", found "
                        + describe(value) + "; the value is read as best it can be");
            }
        }
        if (!unknown.isEmpty()) {
            report.warn("unknown " + (unknown.size() == 1 ? "key " : "keys ")
                    + path + "." + String.join(", ", unknown) + " - ignored. Known keys: "
                    + String.join(", ", known.keySet()));
        }
    }

    private static void checkDefinition(TierDefinition def, JsonObject root, TierReport report) {
        RecipeType type = recipeType(def, report);
        String name = type.name().toLowerCase(Locale.ROOT);

        if (type == RecipeType.NORMAL || type == RecipeType.SMITHING) {
            if (def.hasBaseMaterial()) {
                checkIngredientSyntax(def.recipe.base_material, "base_material", report);
            } else {
                report.error("'recipe_type' is '" + name + "' but 'base_material' is missing, so no "
                        + "recipe can be built; set it or use 'recipe_type': 'none'");
            }
        }
        if (def.hasIngotMaterial()) {
            checkIngredientSyntax(def.recipe.ingot_material, "ingot_material", report);
        }
        if (def.hasRepairItem()) {
            checkIngredientSyntax(def.properties.repair_item, "repair_item", report);
        }

        if (type == RecipeType.SMITHING) {
            if (!def.hasBaseTier()) {
                report.error("'recipe_type' is 'smithing' but 'base_tier' is empty, so no weapon of "
                        + "the base mod would be upgraded");
            } else if (def.tier.base_tier.trim().equalsIgnoreCase(def.id)) {
                report.error("'base_tier' is this tier's own id ('" + def.id + "'), so every upgrade "
                        + "would try to transform the item it produces");
            }
            if (!def.hasSmithingTemplate()) {
                report.error("'recipe_type' is 'smithing' but 'smithing_template' is empty, so no "
                        + "upgrade can be forged");
            }
            if (def.hasCustomSmithingTable()) {
                checkIngredientSyntax(def.smithingTable(), "smithing_table", report);
            }
        } else {
            for (String key : SMITHING_ONLY) {
                if (root.has(key) && present(root.get(key))) {
                    report.warn("'" + key + "' is set but only used when 'recipe_type' is 'smithing', "
                            + "which this tier is not");
                }
            }
        }

        if (def.properties.color != null && !colorLike(def.properties.color)) {
            report.warn("'color' '" + def.properties.color + "' is not a #RRGGBB colour, so the items are "
                    + "tinted white");
        }
        if (def.properties.durability <= 0) {
            report.error("'durability' is " + def.properties.durability + ", so every weapon of the tier "
                    + "breaks as soon as it is used");
        }
        if (!Float.isFinite(def.properties.speed) || def.properties.speed <= 0) {
            report.error("'speed' is " + def.properties.speed + ", but it is the weapons' attack speed and has "
                    + "to be a positive number");
        }
        if (!Float.isFinite(def.properties.attack_damage_bonus)) {
            report.error("'attack_damage_bonus' is " + def.properties.attack_damage_bonus + ", which is not a number");
        }
        if (def.properties.enchantability < 0) {
            report.warn("'enchantability' is negative (" + def.properties.enchantability + ")");
        }
        if (def.properties.harvest_level < 0) {
            report.warn("'harvest_level' is negative (" + def.properties.harvest_level + ")");
        }
        checkTooltip(def, report);
        checkTextures(def, report);
        checkExtras(def, report);
        checkLooksAndFx(def, report);
        for (String code : def.translations.keySet()) {
            if (code.isBlank()) {
                report.warn("'translations' has a key that is empty, so no language file is written for it");
            } else if (!code.equals(code.toLowerCase(Locale.ROOT))) {
                report.warn("'translations' key '" + code + "' is not lowercase; Minecraft reads '"
                        + code.toLowerCase(Locale.ROOT) + "' instead, so this entry is never used");
            }
        }
        if (!def.base_mod) {
            // A tier of the original mod keeps that mod's own names (and its data) unless they are changed here.
            untranslatedBaseModLanguages(def, report);
        }
        materialType(def, report);
        tierWeapons(def, report);
        weaponChoice(def, report);
        rarity(def, report);
        nameOverrides(def, report);
        if (!def.base_mod) {
            missingBaseWeaponData(def, report);
        }
        onHit(def, report);
        checkTags(def, report);
    }

    private static void nameOverrides(TierDefinition def, TierReport report) {
        if (def.name_overrides == null || def.name_overrides.isEmpty()) {
            return;
        }
        Set<String> known = new LinkedHashSet<>();
        for (WeaponSpec weapon : WeaponSpec.WEAPONS) {
            known.add(weapon.name());
            known.add(weapon.registryName());
        }
        Set<String> unknown = new LinkedHashSet<>();
        for (Map.Entry<String, Map<String, String>> entry : def.name_overrides.entrySet()) {
            String weapon = entry.getKey() == null ? null : entry.getKey().trim();
            if (weapon == null || weapon.isEmpty()) {
                report.error("'name_overrides' has a key that is empty, so it names no weapon");
                continue;
            }
            if (!known.contains(weapon)) {
                unknown.add(weapon);
            }
            Map<String, String> names = entry.getValue();
            if (names == null || names.isEmpty()) {
                report.error("'name_overrides." + weapon + "' has no languages, so the name is never "
                        + "used; write at least 'en_us'");
                continue;
            }
            for (Map.Entry<String, String> name : names.entrySet()) {
                String code = name.getKey() == null ? "" : name.getKey().trim();
                if (code.isEmpty()) {
                    report.error("'name_overrides." + weapon + "' has a language that is empty");
                } else if (!code.equals(code.toLowerCase(Locale.ROOT))) {
                    report.warn("'name_overrides." + weapon + "' key '" + code + "' is not lowercase; "
                            + "Minecraft reads '" + code.toLowerCase(Locale.ROOT) + "' instead, so "
                            + "this name is never used");
                }
                if (name.getValue() == null || name.getValue().isBlank()) {
                    report.warn("'name_overrides." + weapon + "." + code + "' is empty, so the name "
                            + "is worked out from the base mod's names instead");
                }
            }
        }
        if (!unknown.isEmpty()) {
            report.error("'name_overrides' names " + quoted(unknown) + ", which are not weapons of "
                    + "the base mod, so those names are never used. Use one of: "
                    + String.join(", ", known));
        }
        for (WeaponSpec weapon : WeaponSpec.WEAPONS) {
            boolean byItem = def.name_overrides.containsKey(weapon.registryName());
            boolean byKind = def.name_overrides.containsKey(weapon.name());
            if (byItem && byKind && !weapon.name().equals(weapon.registryName())) {
                report.warn("'name_overrides' has both '" + weapon.registryName() + "' and '"
                        + weapon.name() + "', which are the same weapon; only '"
                        + weapon.registryName() + "' is read");
            }
        }
    }

    private static void checkTags(TierDefinition def, TierReport report) {
        if (def.tags == null || def.tags.isEmpty()) {
            return;
        }
        checkTagIds("tags.tier", def.tags.tier, report);
        checkTagIds("tags.materials", def.tags.materials, report);
        Set<String> generated = new LinkedHashSet<>();
        for (WeaponSpec weapon : def.weapons()) {
            generated.add(weapon.name());
            generated.add(weapon.registryName());
        }
        for (Map.Entry<String, List<String>> entry : def.tags.items.entrySet()) {
            String weapon = entry.getKey() == null ? "" : entry.getKey().trim();
            if (weapon.isEmpty()) {
                report.error("'tags.items' has a key that is empty, so it names no weapon");
                continue;
            }
            if (!generated.contains(weapon)) {
                report.error("'tags.items' names '" + weapon + "', which this "
                        + (def.standalone ? "item" : "tier") + " does not generate, so that tag is "
                        + "never applied. Use one of: " + String.join(", ", generated));
            }
            checkTagIds("tags.items." + weapon, entry.getValue(), report);
        }
        if (!def.tags.materials.isEmpty() && !def.hasMaterials()) {
            report.warn("'tags.materials' only applies to tiers that build the two material items, "
                    + "and this file is a single weapon, so those tags are never applied");
        }
        checkTierTag(def, report);
    }

    private static void checkTierTag(TierDefinition def, TierReport report) {
        TierTagSection group = def.tags.tier_tag;
        if (group == null) {
            return;
        }
        if (def.standalone) {
            boolean configured = !group.isDefault() || !group.enabled;
            if (configured) {
                report.warn("'tags.tier_tag' only works for tiers, and this file is a single weapon, "
                        + "so no tier tag is created");
            }
            return;
        }
        if (group.name != null && !group.name.isBlank()) {
            String id = group.name.trim();
            String qualified = id.indexOf(':') < 0
                    ? JaamsWeaponryExMod.ITEM_NAMESPACE + ":" + id
                    : id;
            if (ResourceLocation.tryParse(qualified) == null) {
                report.error("'tags.tier_tag.name' is '" + group.name + "', which is not a valid tag "
                        + "id; write it as 'namespace:path' like '"
                        + JaamsWeaponryExMod.ITEM_NAMESPACE + ":tier/" + def.id + "'");
            }
        }
        checkItemFilter("tags.tier_tag", "exclude_items", group.exclude_items, report, false);
        for (String entry : group.include_items) {
            String value = entry == null ? "" : entry.trim();
            if (value.isEmpty()) {
                report.error("'tags.tier_tag.include_items' has an empty value; write it as "
                        + "'namespace:path' or '#namespace:path'");
                continue;
            }
            String id = value.charAt(0) == '#' ? value.substring(1) : value;
            if (id.indexOf(':') < 0) {
                id = JaamsWeaponryExMod.ITEM_NAMESPACE + ":" + id;
            }
            if (ResourceLocation.tryParse(id) == null) {
                report.error("'tags.tier_tag.include_items' has '" + value + "', which is not a valid "
                        + "item or tag id; write it as 'namespace:path' or '#namespace:path'");
            }
        }
    }

    private static void checkTagIds(String path, List<String> entries, TierReport report) {
        if (entries == null) {
            return;
        }
        for (String entry : entries) {
            if (entry == null || entry.trim().isEmpty()) {
                report.error("'" + path + "' has an empty value; write it as 'namespace:path' like "
                        + "'" + JaamsWeaponryExMod.BASE_NAMESPACE + ":trait/decapitation'");
                continue;
            }
            String value = entry.trim();
            String id = value.indexOf(':') < 0 ? JaamsWeaponryExMod.BASE_NAMESPACE + ":" + value : value;
            if (ResourceLocation.tryParse(id) == null) {
                report.error("'" + path + "' has '" + value + "', which is not a valid tag id; write "
                        + "it as 'namespace:path' like '" + JaamsWeaponryExMod.BASE_NAMESPACE
                        + ":trait/decapitation'");
            }
        }
    }

    private static void missingBaseWeaponData(TierDefinition def, TierReport report) {
        List<String> noPreset = new ArrayList<>();
        List<String> noCapability = new ArrayList<>();
        for (WeaponSpec weapon : def.weapons()) {
            if (!PackFactory.hasWeaponPreset(weapon)) {
                noPreset.add(weapon.name());
            }
            if (!PackFactory.hasWeaponCapability(weapon)) {
                noCapability.add(weapon.name());
            }
        }
        if (!noPreset.isEmpty()) {
            report.warn("the base mod ships no weapon_attributes preset for " + String.join(", ", noPreset)
                    + ", so no attribute data is written for the " + noPreset.size()
                    + " item(s) this tier makes from them, and they use the base mod's defaults");
        }
        if (!noCapability.isEmpty()) {
            report.warn("the base mod ships no capability data for " + String.join(", ", noCapability)
                    + ", so the " + noCapability.size() + " item(s) this tier makes from them have "
                    + "no capability of their own, like bare hands");
        }
    }

    /** Lines of a tooltip list: empty ones, too long ones, keys written wrong. */
    private static void tooltipLines(String at, @Nullable List<String> lines, TierReport report) {
        if (lines == null) {
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line == null || line.isBlank()) {
                report.info("'" + at + "' line " + (i + 1) + " is empty, so no line is drawn for it");
            } else if (line.length() > MAX_TOOLTIP_LINE) {
                report.warn("'" + at + "' line " + (i + 1) + " is " + line.length() + " characters "
                        + "long; lines longer than " + MAX_TOOLTIP_LINE + " are cut off in game");
            } else if (looksLikeKey(line) && !TierTooltip.isTranslationKey(line)) {
                report.warn("'" + at + "' line " + (i + 1) + " looks like a translation key but '"
                        + line.trim() + "' is not one; keys are written as 'namespace:path' in "
                        + "lowercase, and anything else is drawn as plain text");
            }
        }
    }

    private static void tooltipTranslations(String at, @Nullable Map<String, List<String>> translations, TierReport report) {
        if (translations == null) {
            return;
        }
        for (Map.Entry<String, List<String>> entry : translations.entrySet()) {
            String code = entry.getKey();
            if (code == null || code.isBlank() || !code.equals(code.toLowerCase(Locale.ROOT))) {
                report.warn("'" + at + "' key '" + code + "' is not a lowercase language code (like es_es), so those "
                        + "lines are never used");
                continue;
            }
            tooltipLines(at + "." + code, entry.getValue(), report);
        }
    }

    private static void checkTooltip(TierDefinition def, TierReport report) {
        if (def.tooltip == null) {
            return;
        }
        checkItemFilter("tooltip", "only_items", def.tooltip.only_items, report, true);
        checkExclusions("tooltip", def.tooltip.exclude_items, report);
        if (ItemFilters.isWildcarded(def.tooltip.only_items) && ItemFilters.isWildcarded(def.tooltip.exclude_items)) {
            report.warn("'tooltip.only_items' is '" + ItemFilters.EXCLUDE_ALL
                    + "' and so is 'tooltip.exclude_items', so no weapon of this tier ever "
                    + "shows these tooltip lines");
        }
        tooltipLines("tooltip.lines", def.tooltip.lines, report);
        tooltipTranslations("tooltip.translations", def.tooltip.translations, report);
        if (def.tooltip.color != null && !def.tooltip.color.isBlank()
                && !def.tooltip.color.trim().matches("#?[0-9A-Fa-f]{6}")) {
            report.warn("'tooltip.color' '" + def.tooltip.color + "' is not a colour like \"#FFAA00\", so the lines use "
                    + "the tier's colour");
        }
        if (def.tooltip.weapons != null) {
            for (Map.Entry<String, TooltipSection.WeaponLines> entry : def.tooltip.weapons.entrySet()) {
                String at = "tooltip.weapons." + entry.getKey();
                if (WeaponSpec.byName(entry.getKey()) == null) {
                    report.warn("'" + at + "': '" + entry.getKey() + "' is not a weapon, so these lines are never shown");
                    continue;
                }
                if (entry.getValue() == null) {
                    continue;
                }
                tooltipLines(at + ".lines", entry.getValue().lines, report);
                tooltipTranslations(at + ".translations", entry.getValue().translations, report);
            }
        }
    }

    private static boolean looksLikeKey(String line) {
        String value = line.trim();
        return value.indexOf(':') > 0 && value.indexOf(' ') < 0;
    }

    private static void onHit(TierDefinition def, TierReport report) {
        if (def.on_hit == null) {
            return;
        }
        for (HitEffectRef ref : def.on_hit.entries()) {
            HitEffect effect = ref.effect();
            if (effect == null) {
                continue;
            }
            String path = ref.path();
            if (effect.chance < 0.0F || effect.chance > 1.0F) {
                report.warn("'" + path + ".chance' is " + effect.chance + ", but it is read as the "
                        + "chance of the effect being applied, so it has to be between 0 and 1; 1 is used");
                effect.chance = 1.0F;
            }
            if (effect.hasDuration()) {
                if (effect.enabled && effect.duration() <= 0) {
                    report.warn("'" + path + "' is enabled but '" + path + ".ticks' is "
                            + effect.duration() + ", so it never applies");
                } else if (effect.duration() > MAX_SANE_TICKS) {
                    report.warn("'" + path + ".ticks' is " + effect.duration() + ", which is over "
                            + (MAX_SANE_TICKS / 20) + "s), so the effect "
                            + "stays on the enemy for a very long time");
                }
            }
            if (effect instanceof StatusEffectHit status) {
                if (status.resolve() == null) {
                    report.warn("'" + path + ".effect' is '" + status.effect + "', which is not a known "
                            + "mob effect, so the effect never applies");
                }
            }
            if (effect instanceof ExplosionHit blast) {
                checkAmount(path, "power", blast.power, MAX_SANE_POWER, report, true);
                if (blast.enabled && blast.breaks_blocks) {
                    report.warn("'" + path + ".breaks_blocks' is true, so every hit with these weapons "
                            + "destroys the terrain around the enemy, not just the enemy");
                }
            }
            if (effect instanceof LifestealHit drain) {
                checkAmount(path, "amount", drain.amount, MAX_SANE_HEALING, report, true);
            }
            if (effect instanceof BonusDamageHit bonus) {
                String mode = bonus.mode == null ? "" : bonus.mode.trim().toLowerCase(Locale.ROOT);
                if (!BonusDamageHit.MODES.contains(mode)) {
                    report.error("'" + path + ".mode' is '" + bonus.mode + "', but only "
                            + String.join(", ", BonusDamageHit.MODES) + " are known; 'flat' is used");
                    bonus.mode = BonusDamageHit.FLAT;
                    checkAmount(path, "amount", bonus.amount, MAX_SANE_DAMAGE, report, true);
                } else if (BonusDamageHit.FLAT.equals(mode)) {
                    checkAmount(path, "amount", bonus.amount, MAX_SANE_DAMAGE, report, true);
                } else {
                    checkAmount(path, "amount", bonus.amount, MAX_SANE_PERCENT, report, true);
                }
                checkEntityFilter(path, bonus.targets, bonus.enabled, report);
            }
            if (effect instanceof KnockbackHit knock) {
                checkAmount(path, "power", knock.power, MAX_SANE_KNOCKBACK, report, false);
            }
            if (effect instanceof LaunchHit launch) {
                checkAmount(path, "power", launch.power, MAX_SANE_LAUNCH, report, false);
            }
            if (effect instanceof SummonHit summon) {
                if (summon.count > MAX_SANE_SUMMONS) {
                    report.warn("'" + path + ".count' is " + summon.count + ", so a single hit spawns "
                            + summon.count + " entities; at most " + MAX_SANE_SUMMONS + " are spawned");
                    summon.count = MAX_SANE_SUMMONS;
                } else if (summon.enabled && summon.count < 0) {
                    report.warn("'" + path + ".count' is " + summon.count + ", so it never spawns anything");
                    summon.count = 0;
                }
                checkAmount(path, "spread", summon.spread, MAX_SANE_RADIUS, report, false);
                if (summon.enabled && summon.resolve() == null) {
                    report.error("'" + path + ".entity' is '" + summon.entity + "', which is not an entity "
                            + "type, so nothing is ever spawned; write it as 'minecraft:zombie'");
                }
            }
            if (effect instanceof ChainHit chain) {
                checkAmount(path, "amount", chain.amount, MAX_SANE_DAMAGE, report, true);
                checkAmount(path, "radius", chain.radius, MAX_SANE_RADIUS, report, false);
                checkCount(path, "max_targets", chain.max_targets, MAX_SANE_TARGETS, report);
                checkEntityFilter(path, chain.targets, chain.enabled, report);
            }
            if (effect instanceof SpreadHit spread) {
                checkAmount(path, "radius", spread.radius, MAX_SANE_RADIUS, report, false);
                checkCount(path, "max_targets", spread.max_targets, MAX_SANE_TARGETS, report);
                checkEntityFilter(path, spread.targets, spread.enabled, report);
                if (spread.enabled && spread.instance() == null) {
                    report.error("'" + path + ".effect' is '" + spread.effect + "' with "
                            + spread.ticks + " ticks, which never applies; write it as "
                            + "'minecraft:poison' with 'ticks' over 0");
                }
            }
            if (effect instanceof ParticleHit dust) {
                checkAmount(path, "radius", dust.radius, MAX_SANE_RADIUS, report, false);
                checkCount(path, "count", dust.count, MAX_SANE_PARTICLES, report);
                if (dust.speed < 0.0D) {
                    report.warn("'" + path + ".speed' is " + dust.speed + ", which pushes the particles "
                            + "towards the enemy; it is read as a speed, so 0 is used");
                    dust.speed = 0.0D;
                }
                if (dust.enabled && dust.resolve() == null) {
                    report.error("'" + path + ".particle' is '" + dust.particle + "', which is not a "
                            + "particle type, so no particles appear; write it as 'minecraft:crit'");
                }
            }
            if (effect.show_tooltip) {
                if (!effect.enabled) {
                    report.info("'" + path + ".show_tooltip' is true, but '" + path + "' is not "
                            + "enabled, so no line is drawn for it on the weapons");
                } else if (!effect.canDescribe()) {
                    report.warn("'" + path + ".show_tooltip' is true, but the effect cannot be "
                            + "named, so no line is drawn for it on the weapons");
                }
            }
            checkItemFilter(path, "only_items", effect.only_items, report, true);
            checkExclusions(path, effect.exclude_items, report);
            if (ItemFilters.isWildcarded(effect.only_items) && ItemFilters.isWildcarded(effect.exclude_items)) {
                report.warn("'" + path + ".only_items' is '" + ItemFilters.EXCLUDE_ALL
                        + "' and so is '" + path + ".exclude_items', so '" + path + "' can never apply");
            }
            if (!effect.at_max_strength && !effect.below_max_strength) {
                report.error("'" + path + ".at_max_strength' and '" + path + ".below_max_strength' are both "
                        + "false, so '" + path + "' can never apply; leave at least one of them true");
            } else if (effect.at_max_strength != effect.below_max_strength) {
                report.info("'" + path + "' only applies " + (effect.at_max_strength
                        ? "when the attack strength scale is at its maximum"
                        : "when the attack strength scale is below its maximum"));
            }
            if (!effect.enabled && effect.at_max_strength != effect.below_max_strength) {
                report.info("'" + path + "' is not enabled, so its 'at_max_strength' and "
                        + "'below_max_strength' options are not used");
            }
            if (!effect.enabled && effect.chance != 1.0F) {
                report.info("'" + path + "' is not enabled, so its 'chance' and 'ticks' are not used");
            }
        }
    }

    private static void checkExclusions(String path, List<String> entries, TierReport report) {
        checkItemFilter(path, "exclude_items", entries, report, true);
    }

    private static void checkItemFilter(String path, String key, List<String> entries, TierReport report,
            boolean tagsAllowed) {
        if (entries == null || entries.isEmpty()) {
            return;
        }
        Set<String> unknown = new LinkedHashSet<>();
        Set<String> known = new LinkedHashSet<>();
        for (WeaponSpec weapon : WeaponSpec.WEAPONS) {
            known.add(weapon.name());
        }
        for (String entry : entries) {
            if (entry == null) {
                continue;
            }
            String value = entry.trim();
            if (value.isEmpty()) {
                continue;
            }
            if (ItemFilters.EXCLUDE_ALL.equals(value)) {
                continue;
            }
            if (value.charAt(0) == '#') {
                String id = value.substring(1);
                if (ResourceLocation.tryParse(id) == null) {
                    report.error("'" + path + "." + key + "' has '" + value + "', which is not a "
                            + "valid tag id; write it as '#namespace:path'");
                } else if (!tagsAllowed) {
                    report.error("'" + path + "." + key + "' has '" + value + "', but tags are not "
                            + "read here: the items of a tier are decided before any item tag exists, "
                            + "so only weapon names and '*' work. List the weapons instead");
                }
                continue;
            }
            if (!known.contains(value)) {
                unknown.add(value);
            }
        }
        if (!unknown.isEmpty()) {
            report.error("'" + path + "." + key + "' names " + quoted(unknown)
                    + ", which are not weapons of the base mod, so they match nothing. Use '*' for "
                    + "every weapon" + (tagsAllowed ? ", '#namespace:path' for a tag" : "")
                    + ", or one of: " + String.join(", ", known));
        }
    }

    private static void checkCount(String path, String key, int value, int max, TierReport report) {
        if (value < 0) {
            report.warn("'" + path + "." + key + "' is " + value + ", so the effect never touches "
                    + "anything; 0 is used");
        } else if (value > max) {
            report.warn("'" + path + "." + key + "' is " + value + ", so one hit can affect that many "
                    + "entities; at most " + max + " are affected");
        }
    }

    private static void checkAmount(String path, String key, float value, float max, TierReport report,
            boolean fatal) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            report.error("'" + path + "." + key + "' is " + value + ", which is not a number, so the "
                    + "effect never applies");
            return;
        }
        if (value <= 0.0F) {
            if (fatal) {
                report.warn("'" + path + "." + key + "' is " + value + ", so the effect never applies");
            }
        } else if (value > max) {
            report.warn("'" + path + "." + key + "' is " + value + ", which is over " + max
                    + ", so the effect is far stronger than any weapon of the base mod");
        }
    }

    private static void checkEntityFilter(String path, List<String> entries, boolean enabled,
            TierReport report) {
        if (entries == null || entries.isEmpty()) {
            if (enabled) {
                report.warn("'" + path + ".targets' is empty, so the effect matches no enemy and never "
                        + "applies; write '*' for every enemy, 'minecraft:zombie' for one kind, or "
                        + "'#minecraft:skeletons' for a tag");
            }
            return;
        }
        Set<String> unknown = new LinkedHashSet<>();
        for (String entry : entries) {
            if (entry == null) {
                continue;
            }
            String value = entry.trim();
            if (value.isEmpty()) {
                continue;
            }
            if (EntityFilters.ANY.equals(value)) {
                continue;
            }
            if (value.charAt(0) == '#') {
                ResourceLocation tag = ResourceLocation.tryParse(value.substring(1));
                if (tag == null) {
                    report.error("'" + path + ".targets' has '" + value + "', which is not a valid tag "
                            + "id; write it as '#namespace:path'");
                }
                continue;
            }
            ResourceLocation id = EntityFilters.idOf(value);
            if (id == null) {
                report.error("'" + path + ".targets' has '" + value + "', which is not a valid entity "
                        + "type id; write it as 'minecraft:zombie' or as '#namespace:path' for a tag");
            } else if (ForgeRegistries.ENTITY_TYPES.getValue(id) == null) {
                unknown.add(value);
            }
        }
        if (!unknown.isEmpty()) {
            report.error("'" + path + ".targets' names " + quoted(unknown) + ", which are not entity "
                    + "types, so the effect never applies to them. Use '*' for every enemy, or "
                    + "'#namespace:path' for a tag");
        }
    }

    private static void rarity(TierDefinition def, TierReport report) {
        String value = def.properties.rarity;
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        String name = value.trim().toLowerCase(Locale.ROOT);
        int colon = name.indexOf(':');
        if (colon >= 0) {
            name = name.substring(colon + 1).trim();
        }
        for (Rarity known : Rarity.values()) {
            if (known.name().equalsIgnoreCase(name)) {
                return;
            }
        }
        report.warn("'rarity' is '" + value + "', but only " + java.util.Arrays.toString(Rarity.values())
                + " are known; the items are named in the common colour");
    }

    public static void checkNameCollisions(TierDefinition def, Collection<TierDefinition> accepted,
            TierReport report) {
        if (def == null || !def.enabled || def.standalone || accepted.isEmpty() || !def.hasMaterials()) {
            return;
        }
        for (TierDefinition other : accepted) {
            if (other == def || !other.enabled || !other.hasMaterials()) {
                continue;
            }

            for (String mine : List.of(def.naturalHeavyName(), def.naturalDoubleName())) {
                for (String theirs : List.of(other.naturalHeavyName(), other.naturalDoubleName())) {
                    if (mine.equals(theirs)) {
                        report.warn("'" + NAMESPACE + ":" + mine + "' is what this tier and tier '"
                                + other.id + "' are both named after, so only the first of them can "
                                + "be called that; the other gets its own id put into its name");
                        return;
                    }
                }
            }
        }
    }

    private static void tierWeapons(TierDefinition def, TierReport report) {
        checkItemFilter("tier", "only_items", def.tier.only_items, report, false);
        checkItemFilter("tier", "exclude_items", def.tier.exclude_items, report, false);
        if (def.standalone) {
            return;
        }
        if (def.tier.only_items.isEmpty() && def.tier.exclude_items.isEmpty()) {
            return;
        }
        List<String> itemOnly = new ArrayList<>();
        for (String entry : def.tier.only_items) {
            if (entry == null) {
                continue;
            }
            WeaponSpec spec = WeaponSpec.byName(entry.trim());
            if (spec != null && spec.itemOnly()) {
                itemOnly.add(spec.name());
            }
        }
        if (!itemOnly.isEmpty()) {
            report.error("'tier.only_items' names " + quoted(itemOnly) + ", which are only built from "
                    + "the 'item' folder as a single weapon, so no tier can make " + (itemOnly.size() == 1
                            ? "it" : "them") + ". Move " + (itemOnly.size() == 1 ? "it" : "them")
                    + " to the 'item' folder and use 'weapon' there instead");
        }
        List<String> dropped = new ArrayList<>();
        if (!ItemFilters.isWildcarded(def.tier.only_items)) {
            for (String entry : def.tier.exclude_items) {
                if (entry != null && ItemFilters.matchesName(def.tier.only_items, entry.trim())) {
                    dropped.add(entry.trim());
                }
            }
        }
        if (!dropped.isEmpty()) {
            report.warn("'tier.exclude_items' names " + quoted(dropped) + ", which 'tier.only_items' "
                    + "also lists, so those weapons are left out either way");
        }

        List<WeaponSpec> weapons = def.weapons();
        if (weapons.isEmpty()) {
            report.error("'tier.only_items' and 'tier.exclude_items' together leave this tier with no "
                    + "weapons at all, so only its two material items are registered");
            return;
        }
        if (!def.tier.only_items.isEmpty()) {
            List<String> names = new ArrayList<>();
            boolean ranged = false;
            for (WeaponSpec weapon : weapons) {
                names.add(weapon.name());
                ranged = ranged || WeaponSpec.RANGED_WEAPONS.contains(weapon.name());
            }
            report.info("'tier.only_items' makes this tier " + String.join(", ", names) + (ranged
                    ? ", and it already picks the ranged weapon, so 'tier.ranged_tiered' is not read"
                    : ". It lists no ranged weapon, so 'tier.ranged_tiered' adds none either"));
        } else {
            List<String> names = new ArrayList<>();
            for (WeaponSpec weapon : weapons) {
                names.add(weapon.name());
            }
            report.info("'tier.exclude_items' leaves this tier with " + String.join(", ", names));
        }
    }

    private static void weaponChoice(TierDefinition def, TierReport report) {
        String value = def.weapon == null ? "" : def.weapon.trim();
        if (value.isEmpty()) {
            return;
        }
        if (def.standalone) {
            return;
        }
        if (WeaponSpec.byName(value) == null) {
            report.error("'weapon' is '" + def.weapon + "', which is not one of the weapons of the base "
                    + "mod, so nothing can be built from it. Use one of: " + knownWeapons());
            return;
        }
        report.error("'weapon' only works inside the 'item' folder, which creates a single weapon. "
                + "This file is in the 'tier' folder, so move it there to use 'weapon', or use "
                + "'tier.only_items' instead");
    }

    private static String knownWeapons() {
        List<String> names = new ArrayList<>();
        for (WeaponSpec weapon : WeaponSpec.WEAPONS) {
            names.add(weapon.name());
        }
        return String.join(", ", names);
    }

    private static void materialType(TierDefinition def, TierReport report) {
        if (!def.tier.base_tags) {
            report.info("'base_tags' is false, so this tier's weapons are not added to the base "
                    + "mod's item tags; they are only in '" + NAMESPACE + ":item/*', so recipes, "
                    + "loot and quests that look for the base tags will not find them");
        }
        String value = def.tier.material_type;
        if (value == null || value.trim().isEmpty()) {
            return;
        }
        try {
            MaterialType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            report.error("'material_type' is '" + value + "', but only "
                    + java.util.Arrays.toString(MaterialType.values()) + " are known; the tier falls "
                    + "back to 'ingot'");
        }
    }

    private static void untranslatedBaseModLanguages(TierDefinition def, TierReport report) {
        Set<String> missing = new LinkedHashSet<>(BaseLang.shipped());
        missing.remove("en_us");
        missing.removeAll(def.translations.keySet());
        if (missing.isEmpty()) {
            return;
        }
        report.warn("'translations' has no entry for " + String.join(", ", missing)
                + ", which the base mod is written in, so this tier's weapons are named "
                + "after '" + def.display_name + "' there");
    }

    private static RecipeType recipeType(TierDefinition def, TierReport report) {
        if (def.recipe.recipe_type == null || def.recipe.recipe_type.isBlank()) {
            def.recipe.recipe_type = "none";
            return RecipeType.NONE;
        }
        try {
            return RecipeType.valueOf(def.recipe.recipe_type.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            report.error("'recipe_type' '" + def.recipe.recipe_type + "' is not one of normal, smithing or "
                    + "none, so no recipes are generated for this tier");
            def.recipe.recipe_type = "none";
            return RecipeType.NONE;
        }
    }

    public static void audit(TierDefinition def, TierReport report, boolean checkTags) {
        if (def == null || report.audited()) {
            return;
        }
        report.markAudited();
        try {
            if (!registryUsable()) {
                report.info("the item registry is not usable yet, so the item and tag checks "
                        + "were skipped");
                return;
            }
            if (def.hasRepairItem()) {
                reportIngredient(def.properties.repair_item, "repair_item", report, checkTags, true);
            }
            if (def.hasBaseMaterial()) {
                reportIngredient(def.recipe.base_material, "base_material", report, checkTags, true);
            }
            if (def.hasIngotMaterial()) {
                reportIngredient(def.recipe.ingot_material, "ingot_material", report, checkTags, true);
            }
            if (def.getRecipeType() == RecipeType.SMITHING) {
                auditSmithing(def, report, checkTags);
            }
        } catch (Exception e) {
            report.warn("the registry checks could not be completed: " + e);
        }
    }

    private static void auditSmithing(TierDefinition def, TierReport report, boolean checkTags) {
        if (def.hasSmithingTemplate()) {
            reportIngredient(def.recipe.smithing_template, "smithing_template", report, checkTags, true);
        }
        if (def.hasCustomSmithingTable()) {

            reportIngredient(def.recipe.smithing_table, "smithing_table", report, checkTags, false);
        }
        if (!def.hasBaseTier()) {
            return;
        }
        String extended = net.jaams.weaponry_ex.data.TierUpgrades.extendedTier(def.tier.base_tier);
        if (extended != null) {
            // An upgrade from another definition: it has to be loaded, and not this one.
            net.jaams.weaponry_ex.data.TierDefinition base = net.jaams.weaponry_ex.data.TierUpgrades.definition(def.tier.base_tier);
            if (extended.equals(def.id)) {
                report.error("'base_tier' names this tier itself, so no weapon can be upgraded into it");
            } else if (base == null) {
                report.error("'base_tier' '" + def.tier.base_tier.trim() + "' names no loaded tier of "
                        + JaamsWeaponryExMod.MOD_NAME + ", so none of its upgrades can be performed");
            } else if (!base.enabled) {
                report.warn("'base_tier' '" + extended + "' is turned off, so its weapons do not exist to upgrade");
            }
            return;
        }
            String prefix = def.tier.base_tier.trim() + "_";
            List<String> missing = new ArrayList<>();
            for (RecipeSpec spec : RecipeSpec.RECIPES) {
                WeaponSpec weapon = WeaponSpec.byName(spec.weapon());
                String baseWeapon = weapon != null ? weapon.registryName() : spec.weapon();
                if (!baseShips(prefix + baseWeapon)) {
                    missing.add(baseWeapon);
                }
            }
            if (missing.size() == RecipeSpec.RECIPES.size()) {
                report.error("'base_tier' '" + def.tier.base_tier.trim() + "' is not a tier the base "
                        + "mod ships: it has no '" + JaamsWeaponryExMod.BASE_NAMESPACE + ":" + prefix + "*' items, so none "
                        + "of its upgrades can be performed." + shippedTiersHint());
            } else if (!missing.isEmpty()) {
                report.info((RecipeSpec.RECIPES.size() - missing.size()) + " of " + RecipeSpec.RECIPES.size()
                        + " upgrades will be generated; the base mod ships no '" + def.tier.base_tier.trim()
                        + "' version of " + join(missing));
        }
    }

    private static void reportIngredient(String value, String field, TierReport report,
            boolean checkTags, boolean fatal) {
        String trimmed = value.trim();
        boolean tag = trimmed.startsWith("#");
        String id = tag ? trimmed.substring(1) : trimmed;
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null) {

            if (!fatal) {
                report.warn("'" + field + "' '" + value + "' is not a valid item id, so the recipes "
                        + "are offered at the vanilla smithing table instead");
            }
            return;
        }
        if (tag) {
            if (checkTags && !tagExists(key)) {
                report.error("'" + field + "' names the tag '#" + key + "', which no item is in yet");
            }
        } else if (!ForgeRegistries.ITEMS.containsKey(key)) {
            report.error("'" + field + "' names '" + key + "', which no registered item is"
                    + (fatal ? "; the tier falls back to its own ingots" : ", so the recipes are "
                    + "offered at the vanilla smithing table instead"));
        }
    }

    private static void checkIngredientSyntax(String value, String field, TierReport report) {
        String trimmed = value == null ? "" : value.trim();
        boolean tag = trimmed.startsWith("#");
        String id = tag ? trimmed.substring(1) : trimmed;
        if (id.isEmpty() || ResourceLocation.tryParse(id) == null) {
            report.error("'" + field + "' '" + value + "' is not a valid " + (tag ? "tag" : "item")
                    + " id - it is ignored");
        }
    }

    private static boolean baseShips(String path) {
        return BaseLang.ships(path, true);
    }

    private static String shippedTiersHint() {
        List<String> tiers = BaseLang.registeredTiers();
        if (tiers.isEmpty()) {
            return "";
        }
        return " The tiers it does ship: " + String.join(", ", tiers) + ".";
    }

    private static boolean exists(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        return key != null && ForgeRegistries.ITEMS.containsKey(key);
    }

    private static boolean registryUsable() {
        var items = ForgeRegistries.ITEMS;
        if (items.isEmpty()) {
            return false;
        }
        ResourceLocation vanilla = ResourceLocation.tryParse("minecraft:stone");
        return vanilla != null && items.containsKey(vanilla);
    }

    private static boolean tagExists(ResourceLocation id) {
        return ForgeRegistries.ITEMS.tags().isKnownTagName(ItemTags.create(id));
    }

    private static boolean fits(KeyType field, JsonElement value) {
        if (value instanceof JsonPrimitive primitive) {
            Class<?> raw = field.raw();
            if (raw == String.class) {
                return primitive.isString();
            }
            if (raw == boolean.class || raw == Boolean.class) {
                return primitive.isBoolean();
            }
            if (raw == int.class || raw == float.class
                    || raw == Integer.class || raw == Float.class) {
                return primitive.isNumber();
            }
            return true;
        }
        if (value.isJsonObject()) {
            return Map.class.isAssignableFrom(field.raw()) || isPlainObject(field.raw());
        }
        if (value.isJsonArray()) {
            Class<?> element = elementType(field);
            if (element == null) {
                return false;
            }
            for (JsonElement child : value.getAsJsonArray()) {
                if (!fits(new KeyType(element, element), child)) {
                    return false;
                }
            }
            return true;
        }
        return true;
    }

    private static boolean isPlainObject(Class<?> field) {
        if (field.isPrimitive() || field.isEnum() || field.isArray() || field == Object.class) {
            return false;
        }
        return field != String.class && !Number.class.isAssignableFrom(field)
                && !Boolean.class.isAssignableFrom(field) && !Character.class.isAssignableFrom(field);
    }

    private static Class<?> elementType(KeyType field) {
        if (!Collection.class.isAssignableFrom(field.raw())) {
            return null;
        }
        if (field.generic() instanceof ParameterizedType parameterized) {
            Type[] arguments = parameterized.getActualTypeArguments();
            if (arguments.length == 1 && arguments[0] instanceof Class<?> raw) {
                return raw;
            }
        }
        return Object.class;
    }

    private static String describe(Class<?> field) {
        if (field == String.class) {
            return "a string";
        }
        if (field == boolean.class || field == Boolean.class) {
            return "true or false";
        }
        if (field == int.class || field == float.class
                || field == Integer.class || field == Float.class) {
            return "a number";
        }
        if (Collection.class.isAssignableFrom(field)) {
            return "a list of strings";
        }
        return "an object";
    }

    private static String describe(JsonElement value) {
        if (value == null || value.isJsonNull()) {
            return "null";
        }
        if (value.isJsonArray()) {
            return "an array";
        }
        if (value.isJsonObject()) {
            return "an object";
        }
        JsonPrimitive primitive = value.getAsJsonPrimitive();
        if (primitive.isBoolean()) {
            return "true or false";
        }
        return primitive.isString() ? "the string \"" + primitive.getAsString() + '"' : "a number";
    }

    private static boolean colorLike(String value) {
        String hex = value.trim();
        if (hex.startsWith("0x") || hex.startsWith("0X")) {
            hex = hex.substring(2);
        } else if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        if (hex.length() != 6 && hex.length() != 8) {
            return false;
        }
        for (int i = 0; i < hex.length(); i++) {
            if (Character.digit(hex.charAt(i), 16) < 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean present(JsonElement value) {
        if (value == null || value.isJsonNull()) {
            return false;
        }
        return !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                || !value.getAsString().isBlank();
    }

    private static String reason(JsonParseException e) {
        Throwable cause = e.getCause();
        String message = cause == null ? e.getMessage() : cause.getMessage();
        return message == null ? e.toString() : message;
    }

    private static String quoted(Collection<String> keys) {
        return keys.stream().map(key -> "'" + key + "'").collect(java.util.stream.Collectors.joining(", "));
    }

    private static String join(List<String> names) {
        return String.join(", ", names);
    }

    private static String capitalize(String value) {
        return Character.toUpperCase(value.charAt(0)) + value.substring(1);
    }

    /** The handle colour and the textures of one's own: colours that read, weapons that exist, textures found. */
    private static void checkTextures(TierDefinition def, TierReport report) {
        checkColor(def.properties.handle_color, "properties.handle_color", report);
        net.jaams.weaponry_ex.data.TextureSection textures = def.textures;
        if (textures == null) {
            return;
        }
        if (textures.weapons != null) {
            for (Map.Entry<String, net.jaams.weaponry_ex.data.WeaponTextures> entry : textures.weapons.entrySet()) {
                String name = entry.getKey();
                String at = "textures.weapons." + name;
                if (!name.equals("*") && WeaponSpec.byName(name) == null) {
                    report.warn("'" + at + "': '" + name + "' is not a weapon, so this entry does nothing; use \"*\" "
                            + "for every weapon or one of the weapon names");
                    continue;
                }
                net.jaams.weaponry_ex.data.WeaponTextures look = entry.getValue();
                if (look == null) {
                    continue;
                }
                checkColor(look.color, at + ".color", report);
                checkColor(look.handle_color, at + ".handle_color", report);
                checkTexture(look.material, at + ".material", report);
                checkTexture(look.handle, at + ".handle", report);
                checkTexture(look.icon, at + ".icon", report);
                checkTexture(look.handheld_material, at + ".handheld_material", report);
                checkTexture(look.handheld_handle, at + ".handheld_handle", report);
                checkTexture(look.handheld, at + ".handheld", report);
                if (look.icon != null && (look.material != null || look.handle != null)) {
                    report.warn("'" + at + "' has 'icon' and 'material' or 'handle': 'icon' is the whole texture, so "
                            + "the others are not used");
                }
                if (Boolean.TRUE.equals(look.tint_handle) && look.handle_color == null
                        && (def.properties.handle_color == null || def.properties.handle_color.isBlank())) {
                    report.warn("'" + at + ".tint_handle' is true but there is no handle colour (here or in "
                            + "'properties.handle_color'), so the handle is not tinted");
                }
            }
        }
        checkTexture(textures.heavy_material, "textures.heavy_material", report);
        checkTexture(textures.double_material, "textures.double_material", report);
        if (def.standalone && (textures.heavy_material != null || textures.double_material != null)) {
            report.warn("'textures.heavy_material' and 'textures.double_material' do nothing in an 'item' file: it "
                    + "makes no material items");
        }
    }

    private static void checkColor(String value, String at, TierReport report) {
        if (value != null && !value.isBlank()
                && !value.trim().matches("(#|0[xX])?([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")) {
            report.warn("'" + at + "' '" + value + "' is not a colour like \"#5A3A22\", so white is used");
        }
    }

    private static void checkTexture(String value, String at, TierReport report) {
        if (value == null || value.isBlank()) {
            return;
        }
        String id = net.jaams.weaponry_ex.data.TextureSection.modelId(value);
        if (id == null) {
            report.warn("'" + at + "' '" + value + "' is not a texture id; use \"custom:<name>\" for a PNG of "
                    + "config/jaams/weaponry_ex/textures or \"mod:item/name\" - the default texture is used");
            return;
        }
        String trimmed = value.trim().toLowerCase(Locale.ROOT);
        if (trimmed.startsWith(net.jaams.weaponry_ex.data.TextureSection.CUSTOM_PREFIX)) {
            String name = trimmed.substring(net.jaams.weaponry_ex.data.TextureSection.CUSTOM_PREFIX.length());
            if (name.endsWith(".png")) {
                name = name.substring(0, name.length() - 4);
            }
            if (!net.jaams.weaponry_ex.pack.CustomTextures.has(name)) {
                report.warn("'" + at + "': there is no '" + name + ".png' in config/jaams/weaponry_ex/textures, so "
                        + "the item shows the missing texture");
            }
        } else if (!net.jaams.weaponry_ex.data.TextureSection.inItemAtlas(id)) {
            report.warn("'" + at + "' '" + value + "': only textures under textures/item or textures/block can be "
                    + "used by an item model, so this one shows as the missing texture");
        }
    }

    /** The options added for the editors' features: per-weapon numbers, attributes, triggers, spawns, loot, looks. */
    private static void checkExtras(TierDefinition def, TierReport report) {
        oneOf(def.properties.glint, "properties.glint", List.of("default", "always", "never"), report);
        oneOf(def.properties.emissive, "properties.emissive", List.of("none", "material", "handle", "both"), report);
        oneOf(def.properties.dye_layer, "properties.dye_layer", List.of("material", "handle"), report);
        checkColor(def.properties.trail_color, "properties.trail_color", report);
        checkAttributes(def.attributes, "attributes", report);
        if (def.weapon_stats != null) {
            for (Map.Entry<String, net.jaams.weaponry_ex.data.WeaponStats> entry : def.weapon_stats.entrySet()) {
                String at = "weapon_stats." + entry.getKey();
                if (!entry.getKey().equals("*") && WeaponSpec.byName(entry.getKey()) == null) {
                    report.warn("'" + at + "': '" + entry.getKey() + "' is not a weapon, so this entry does nothing");
                    continue;
                }
                net.jaams.weaponry_ex.data.WeaponStats stats = entry.getValue();
                if (stats == null) {
                    continue;
                }
                if (stats.attack_damage != null && stats.attack_damage < 0) {
                    report.warn("'" + at + ".attack_damage' is below 0");
                }
                if (stats.attack_speed != null && (stats.attack_speed <= 0 || stats.attack_speed > 20)) {
                    report.warn("'" + at + ".attack_speed' " + stats.attack_speed + " is outside 0 to 20");
                }
                if (stats.durability != null && stats.durability < 1) {
                    report.warn("'" + at + ".durability' is below 1, so 1 is used");
                }
                checkAttributes(stats.attributes, at + ".attributes", report);
            }
        }
        if (def.while_held != null) {
            for (int i = 0; i < def.while_held.size(); i++) {
                net.jaams.weaponry_ex.data.HeldEffect held = def.while_held.get(i);
                if (held == null) {
                    continue;
                }
                idSyntax(held.effect, "while_held[" + i + "].effect", report);
                oneOf(held.slot, "while_held[" + i + "].slot", List.of("mainhand", "offhand", "either", "any"), report);
            }
        }
        if (def.spawn != null) {
            for (int i = 0; i < def.spawn.size(); i++) {
                net.jaams.weaponry_ex.data.SpawnRule rule = def.spawn.get(i);
                if (rule == null) {
                    continue;
                }
                String at = "spawn[" + i + "]";
                chance(rule.chance, at + ".chance", report);
                chance(rule.drop_chance, at + ".drop_chance", report);
                if (rule.entities == null || rule.entities.isEmpty()) {
                    report.warn("'" + at + ".entities' is empty, so no mob spawns with these weapons");
                }
                weaponNames(rule.weapons, at + ".weapons", report);
            }
        }
        if (def.loot != null) {
            for (int i = 0; i < def.loot.size(); i++) {
                net.jaams.weaponry_ex.data.LootRule rule = def.loot.get(i);
                if (rule == null) {
                    continue;
                }
                String at = "loot[" + i + "]";
                chance(rule.chance, at + ".chance", report);
                chance(rule.damage_min, at + ".damage_min", report);
                chance(rule.damage_max, at + ".damage_max", report);
                if (rule.tables == null || rule.tables.isEmpty()) {
                    report.warn("'" + at + ".tables' is empty, so the weapons are added to no loot table");
                }
                weaponNames(rule.weapons, at + ".weapons", report);
            }
        }
    }

    /**
     * A tier of Jaam's Weaponry registered by this mod without the mod its mod waits for ("base_requires"): its
     * repair item or recipe material from a mod that is not installed leaves it unrepairable or uncraftable.
     */
    private static void checkRegisteredWithout(TierDefinition def, TierReport report) {
        if (def.base_requires == null || def.base_requires.isEmpty() || !def.enabled
                || (def.conditions != null && !def.conditions.matches()) || net.minecraftforge.fml.ModList.get() == null) {
            return;
        }
        List<String> missing = new ArrayList<>();
        for (String mod : def.base_requires) {
            if (mod != null && !mod.isBlank() && !net.minecraftforge.fml.ModList.get().isLoaded(mod.trim())) {
                missing.add(mod.trim());
            }
        }
        if (missing.isEmpty()) {
            return;
        }
        report.info("Jaam's Weaponry registers this tier only with " + String.join(", ", missing)
                + "; this mod registers it without it, with that mod's recipes of it");
        for (String[] field : new String[][] { { "properties.repair_item", def.properties.repair_item },
                { "recipe.base_material", def.recipe == null ? null : def.recipe.base_material } }) {
            String value = field[1] == null ? "" : field[1].trim();
            ResourceLocation id = ResourceLocation.tryParse(value.startsWith("#") ? value.substring(1) : value);
            if (id != null && !value.isEmpty() && !value.startsWith("#") && !"minecraft".equals(id.getNamespace())
                    && !net.minecraftforge.fml.ModList.get().isLoaded(id.getNamespace())) {
                report.warn("'" + field[0] + "' is from '" + id.getNamespace() + "', which is not installed: without it the "
                        + "tier's weapons can not be " + (field[0].startsWith("properties") ? "repaired" : "made")
                        + " with it; pick an item that exists");
            }
        }
    }

    /** Palettes, masks, the name's colour, the sounds and particles, and the right click. */
    private static void checkLooksAndFx(TierDefinition def, TierReport report) {
        if (def.base_mod) {
            oneOf(def.tier.left_out, "tier.left_out", List.of("hide", "remove"), report);
            checkRegisteredWithout(def, report);
            if (def.standalone) {
                report.error("'base_mod' is only for tier files: a single weapon file is not one of Jaam's Weaponry's tiers");
            } else if (def.base_namespace != null && !def.base_namespace.isBlank()
                    && !net.jaams.weaponry_ex.registry.BaseTiers.handles(def.base_namespace.trim())) {
                report.error("'base_namespace' '" + def.base_namespace.trim() + "' is not Jaam's Weaponry or one of the "
                        + "addons whose tiers can be edited: " + String.join(", ",
                                new java.util.TreeSet<>(net.jaams.weaponry_ex.registry.BaseTiers.NAMESPACES)));
            } else if (def.fromAddon()) {
                // A tier of an addon: what it ships is only known once it registered (see BaseTiers).
            } else if (!List.of("wooden", "stone", "iron", "golden", "diamond", "netherite", "copper", "rosegold", "electrum",
                    "enderium", "shinerite").contains(def.id) && !BaseLang.registeredTiers().contains(def.id)) {
                report.warn("'base_mod' is true but '" + def.id + "' is not a tier of Jaam's Weaponry, so no item of it is "
                        + "taken over; its weapons are added under jaams_weaponry:" + def.id + "_*");
            }
        }
        checkPalette(def.properties.palette, "properties.palette", report);
        checkPalette(def.properties.handle_palette, "properties.handle_palette", report);
        checkColor(def.properties.name_color, "properties.name_color", report);
        if (def.properties.name_style != null && !def.properties.name_style.isBlank()) {
            for (String part : def.properties.name_style.toLowerCase(Locale.ROOT).split("[,\\s]+")) {
                if (!part.isEmpty() && !List.of("bold", "italic", "underline", "underlined", "strikethrough", "obfuscated").contains(part)) {
                    report.warn("'properties.name_style' '" + part + "' is not bold, italic, underline, strikethrough or "
                            + "obfuscated, so it is left out");
                }
            }
        }
        if (def.textures != null && def.textures.weapons != null) {
            for (Map.Entry<String, net.jaams.weaponry_ex.data.WeaponTextures> entry : def.textures.weapons.entrySet()) {
                net.jaams.weaponry_ex.data.WeaponTextures look = entry.getValue();
                if (look == null) {
                    continue;
                }
                String at = "textures.weapons." + entry.getKey();
                checkPalette(look.palette, at + ".palette", report);
                checkPalette(look.handle_palette, at + ".handle_palette", report);
                checkMask(look.mask, at + ".mask", report);
                checkMask(look.handheld_mask, at + ".handheld_mask", report);
                if (entry.getKey().equals("*") && (look.mask != null || look.handheld_mask != null)) {
                    report.warn("'" + at + "' has a mask: each weapon has its own shape, so a mask for every weapon "
                            + "fits only the one it was drawn for");
                }
            }
        }
        if (def.fx != null) {
            sound(def.fx.hit_sound, "fx.hit_sound", report);
            sound(def.fx.crit_sound, "fx.crit_sound", report);
            sound(def.fx.kill_sound, "fx.kill_sound", report);
            sound(def.fx.equip_sound, "fx.equip_sound", report);
            if (def.fx.held_particle != null && def.fx.held_particle.isSet()) {
                idSyntax(def.fx.held_particle.particle, "fx.held_particle.particle", report);
                if (def.fx.held_particle.rate > 8) {
                    report.warn("'fx.held_particle.rate' " + def.fx.held_particle.rate + " is over 8 a tick, so 8 are drawn");
                }
            }
        }
        net.jaams.weaponry_ex.data.UseAbility use = def.on_use;
        if (use != null && use.enabled) {
            oneOf(use.ability, "on_use.ability", net.jaams.weaponry_ex.data.UseAbility.ABILITIES, report);
            if (use.cooldown < 0) {
                report.warn("'on_use.cooldown' is below 0, so there is none");
            } else if (use.cooldown < 5) {
                report.info("'on_use.cooldown' is " + use.cooldown + " ticks: the ability can be used almost every tick");
            }
            if ("projectile".equals(use.kind())) {
                idSyntax(use.projectile, "on_use.projectile", report);
            }
            if ("effect".equals(use.kind())) {
                idSyntax(use.effect, "on_use.effect", report);
            }
            sound(use.sound, "on_use.sound", report);
            if (use.particle != null && !use.particle.isBlank()) {
                idSyntax(use.particle, "on_use.particle", report);
            }
        }
    }

    private static void sound(@javax.annotation.Nullable net.jaams.weaponry_ex.data.SoundSpec sound, String at, TierReport report) {
        if (sound != null && sound.isSet()) {
            idSyntax(sound.sound, at + ".sound", report);
        }
    }

    private static void checkPalette(@javax.annotation.Nullable List<String> palette, String at, TierReport report) {
        if (palette == null) {
            return;
        }
        for (String color : palette) {
            checkColor(color, at, report);
        }
        if (palette.size() < 2) {
            report.warn("'" + at + "' has fewer than two colours, so the plain colour is used; give two to six, darkest first");
        } else if (palette.size() > 6) {
            report.info("'" + at + "' has " + palette.size() + " colours: a 16 x 16 texture has few shades, so most blend");
        }
    }

    private static void checkMask(@javax.annotation.Nullable List<String> mask, String at, TierReport report) {
        if (mask == null) {
            return;
        }
        for (String row : mask) {
            if (row != null && !row.matches("[mhdMHD.\\-]*")) {
                report.warn("'" + at + "' has characters other than m (material), h (handle), d (decoration), . "
                        + "(removed) and - (as drawn); they are read as -");
                return;
            }
        }
    }

    private static void checkAttributes(@javax.annotation.Nullable List<net.jaams.weaponry_ex.data.AttributeEntry> entries,
            String at, TierReport report) {
        if (entries == null) {
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            net.jaams.weaponry_ex.data.AttributeEntry entry = entries.get(i);
            if (entry == null) {
                continue;
            }
            String where = at + "[" + i + "]";
            if (entry.attribute == null || entry.attribute.isBlank()) {
                report.warn("'" + where + ".attribute' is missing, so the entry does nothing");
            } else {
                idSyntax(entry.attribute, where + ".attribute", report);
            }
            if (entry.operation() == null) {
                report.warn("'" + where + ".operation' '" + entry.operation + "' is not addition, multiply_base or "
                        + "multiply_total; the entry does nothing");
            }
            if (entry.slot() == null) {
                report.warn("'" + where + ".slot' '" + entry.slot + "' is not mainhand or offhand; the entry does nothing");
            }
        }
    }

    private static void oneOf(String value, String at, List<String> allowed, TierReport report) {
        if (value != null && !value.isBlank() && !allowed.contains(value.trim().toLowerCase(Locale.ROOT))) {
            report.warn("'" + at + "' '" + value + "' is not one of " + String.join(", ", allowed) + ", so '"
                    + allowed.get(0) + "' is used");
        }
    }

    private static void chance(float value, String at, TierReport report) {
        if (Float.isNaN(value) || value < 0 || value > 1) {
            report.warn("'" + at + "' " + value + " is outside 0 to 1, so it is cut to it");
        }
    }

    private static void idSyntax(String value, String at, TierReport report) {
        if (value == null || !value.trim().matches("([a-z0-9_.-]+:)?[a-z0-9_./-]+")) {
            report.warn("'" + at + "' '" + value + "' is not an id like \"mod:name\"; the entry does nothing");
        }
    }

    private static void weaponNames(List<String> names, String at, TierReport report) {
        if (names == null) {
            return;
        }
        for (String name : names) {
            if (name != null && !name.equals("*") && WeaponSpec.byName(name) == null) {
                boolean registry = WeaponSpec.WEAPONS.stream().anyMatch(spec -> spec.registryName().equals(name));
                if (!registry) {
                    report.warn("'" + at + "': '" + name + "' is not a weapon; use \"*\" or weapon names");
                }
            }
        }
    }
}
