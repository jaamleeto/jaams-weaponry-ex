package net.jaams.weaponry_ex.pack;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.RecipeSpec;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.TierRecipe.RecipeType;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.registry.TieredItems.TierEntry;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RecipeFactory {

    private static final String NAMESPACE = "jaams_weaponry";

    private static final String OWN = JaamsWeaponryExMod.ITEM_NAMESPACE;

    private static final String FORGING_TOOL = "#jaams_weaponry:misc/forging_tool";
    private static final String SMITHING_TRANSFORM = "minecraft:smithing_transform";
    private static final String TABLE_SMITHING_TRANSFORM =
            JaamsWeaponryExMod.MODID + ":smithing_transform";
    private static final com.google.gson.Gson GSON =
            new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static final AtomicBoolean CATALOG_CHECKED = new AtomicBoolean();

    private RecipeFactory() {
    }

    public static void add(GeneratedPack resources, TierEntry tier) {
        add(resources, tier.definition());
    }

    /**
     * The recipe that would be generated for one weapon of a definition (or for one of its materials, by its item
     * name), for the editors' preview; null when there is none.
     */
    @javax.annotation.Nullable
    public static JsonObject preview(TierDefinition def, String name) {
        GeneratedPack pack = new GeneratedPack("jaams_weaponry_ex_preview", net.minecraft.server.packs.PackType.SERVER_DATA,
                "pack.jaams_weaponry_ex.description", NAMESPACE, OWN);
        try {
            add(pack, def);
        } catch (RuntimeException e) {
            return null;
        }
        WeaponSpec named = WeaponSpec.byName(name);
        byte[] bytes = pack.bytes(recipe(named != null ? weaponPath(def, named.name(), named.registryName())
                : "ex_" + def.id + "_" + name + "_recipe"));
        return bytes == null ? null : GSON.fromJson(new String(bytes, java.nio.charset.StandardCharsets.UTF_8), JsonObject.class);
    }

    private static void add(GeneratedPack resources, TierDefinition def) {
        RecipeType type = def.getRecipeType();
        String id = def.id;
        JsonObject material = def.hasBaseMaterial() ? ingredientValue(def.recipe.base_material.trim()) : null;
        String doubleIngot = OWN + ":" + def.doubleMaterialName();
        String heavyIngot = OWN + ":" + def.heavyMaterialName();
        if (!def.hasMaterials()) {
            doubleIngot = null;
            heavyIngot = null;
        }
        if (def.base_mod) {
            // A tier of the base mod: its own material items ("double_diamond", "heavy_iron_ingot"), and its weapons
            // left out lose their recipes (they still exist, for the worlds that have them).
            ResourceLocation dblId = net.jaams.weaponry_ex.registry.BaseTiers.materialItem(def, "double");
            ResourceLocation heavyId = net.jaams.weaponry_ex.registry.BaseTiers.materialItem(def, "heavy");
            doubleIngot = dblId != null ? dblId.toString() : baseItem(def, "double_" + def.id, "double_" + def.id + "_ingot");
            heavyIngot = heavyId != null ? heavyId.toString() : baseItem(def, "heavy_" + def.id, "heavy_" + def.id + "_ingot");
            disableHidden(resources, def);
        }
        // The weapons with a recipe of their own: theirs, whatever the recipe type (and none for "none").
        int own = ownRecipes(resources, def, material, doubleIngot, heavyIngot);
        if (type == RecipeType.NONE) {
            JaamsWeaponryExMod.LOGGER.debug("Tier '{}': recipe_type is 'none', {} recipe(s) of its own", id, own);
            return;
        }
        if (material == null) {
            JaamsWeaponryExMod.LOGGER.warn("Tier '{}': recipe_type is '{}' but 'base_material' is missing, "
                    + "only the weapons' own recipes are generated.", id, type.name().toLowerCase(java.util.Locale.ROOT));
            return;
        }

        checkCatalog();
        int count = def.hasMaterials() ? ingots(resources, def, ingotMaterial(def), doubleIngot, heavyIngot) : 0;
        count += switch (type) {
            case NORMAL -> normal(resources, def, material, doubleIngot, heavyIngot);
            case SMITHING -> smithing(resources, def, material, doubleIngot, heavyIngot);
            case NONE -> 0;
        };
        JaamsWeaponryExMod.LOGGER.debug("Tier '{}': generated {} recipe(s) for recipe_type '{}', {} of their own",
                def.id, count, type.name().toLowerCase(java.util.Locale.ROOT), own);
    }

    /** Where a weapon's recipe goes: in place of the base mod's for one of its tiers, else a file of this mod. */
    private static String weaponPath(TierDefinition def, String weapon, String registryName) {
        return def.base_mod ? def.baseNamespace() + ":" + def.baseName(registryName) + "_recipe"
                : "ex_" + def.id + "_" + weapon + "_recipe";
    }

    /** The first of these base mod items that exists, as an id; null when none does. */
    @javax.annotation.Nullable
    private static String baseItem(TierDefinition def, String... names) {
        String namespace = def.baseNamespace();
        for (String name : names) {
            boolean ships = NAMESPACE.equals(namespace) ? net.jaams.weaponry_ex.pack.BaseLang.ships(name, true)
                    : net.jaams.weaponry_ex.registry.BaseTiers.registeredByBase(ResourceLocation.fromNamespaceAndPath(namespace, name));
            if (ships) {
                return namespace + ":" + name;
            }
        }
        return null;
    }

    // --------------------------------------------------------------------------------------------
    // The recipes Jaam's Weaponry (and its addons) ship, for the tiers turned off and those registered without the
    // mods they wait for
    // --------------------------------------------------------------------------------------------

    /** A recipe file of one of those mods: where it is ("ns:path", no ".json") and what it says. */
    private record BaseRecipe(String path, JsonObject json) {
    }

    private static final java.util.Map<String, List<BaseRecipe>> BASE_RECIPES = new java.util.concurrent.ConcurrentHashMap<>();

    /** Every recipe a mod ships in its jar (read once). */
    private static List<BaseRecipe> baseRecipes(String namespace) {
        return BASE_RECIPES.computeIfAbsent(namespace, ns -> {
            List<BaseRecipe> out = new java.util.ArrayList<>();
            try {
                var info = net.minecraftforge.fml.ModList.get().getModFileById(ns);
                java.nio.file.Path root = info == null ? null : info.getFile().findResource("data", ns, "recipes");
                if (root == null || !java.nio.file.Files.isDirectory(root)) {
                    return out;
                }
                try (var files = java.nio.file.Files.walk(root)) {
                    for (java.nio.file.Path file : (Iterable<java.nio.file.Path>) files::iterator) {
                        String name = root.relativize(file).toString().replace('\\', '/');
                        if (!name.endsWith(".json")) {
                            continue;
                        }
                        try {
                            String text = java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
                            if (text.startsWith("\uFEFF")) {
                                text = text.substring(1);
                            }
                            out.add(new BaseRecipe(ns + ":" + name.substring(0, name.length() - 5),
                                    com.google.gson.JsonParser.parseString(text).getAsJsonObject()));
                        } catch (Exception e) {
                            // A file that can not be read is left as it is.
                        }
                    }
                }
            } catch (Exception e) {
                JaamsWeaponryExMod.LOGGER.warn("Could not read the recipes of '{}'", ns, e);
            }
            return out;
        });
    }

    /** The item a recipe makes ({"result": {"item"}}, {"result": "id"} or {"output": ...}), or null. */
    @javax.annotation.Nullable
    private static ResourceLocation resultOf(JsonObject recipe) {
        for (String key : new String[] { "result", "output" }) {
            JsonElement result = recipe.get(key);
            if (result == null) {
                continue;
            }
            if (result.isJsonPrimitive()) {
                return ResourceLocation.tryParse(result.getAsString());
            }
            if (result.isJsonObject() && result.getAsJsonObject().has("item")) {
                return ResourceLocation.tryParse(result.getAsJsonObject().get("item").getAsString());
            }
        }
        return null;
    }

    /**
     * A tier this mod registers although its mod would not: that mod's recipes of it wait for the same mod
     * ("forge:mod_loaded"), so they are written again without the conditions that do not hold.
     */
    public static void withoutTheirConditions(GeneratedPack resources, TierDefinition def) {
        for (BaseRecipe recipe : baseRecipes(def.baseNamespace())) {
            ResourceLocation result = resultOf(recipe.json());
            if (result == null || !net.jaams.weaponry_ex.registry.BaseTiers.belongsTo(def, result.getNamespace(), result.getPath())
                    || !recipe.json().has("conditions") || !recipe.json().get("conditions").isJsonArray()) {
                continue;
            }
            JsonArray kept = new JsonArray();
            boolean changed = false;
            for (JsonElement condition : recipe.json().getAsJsonArray("conditions")) {
                if (condition.isJsonObject() && "forge:mod_loaded".equals(string(condition.getAsJsonObject(), "type"))
                        && !net.minecraftforge.fml.ModList.get().isLoaded(string(condition.getAsJsonObject(), "modid"))) {
                    changed = true;
                    continue;
                }
                kept.add(condition);
            }
            if (!changed) {
                continue;
            }
            JsonObject copy = recipe.json().deepCopy();
            if (kept.isEmpty()) {
                copy.remove("conditions");
            } else {
                copy.add("conditions", kept);
            }
            put(resources, recipe.path(), copy);
        }
    }

    /** A tier turned off: every recipe its mod has for its weapons and materials, turned off. */
    public static void turnedOff(GeneratedPack resources, TierDefinition def) {
        for (BaseRecipe recipe : baseRecipes(def.baseNamespace())) {
            ResourceLocation result = resultOf(recipe.json());
            if (result != null && net.jaams.weaponry_ex.registry.BaseTiers.belongsTo(def, result.getNamespace(), result.getPath())) {
                put(resources, recipe.path(), never());
            }
        }
    }

    private static JsonObject never() {
        JsonObject off = new JsonObject();
        JsonArray conditions = new JsonArray();
        JsonObject never = new JsonObject();
        never.addProperty("type", "forge:false");
        conditions.add(never);
        off.add("conditions", conditions);
        return off;
    }

    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    /** The base mod's recipes of the weapons a tier leaves out, turned off (a recipe whose condition is false). */
    private static void disableHidden(GeneratedPack resources, TierDefinition def) {
        for (WeaponSpec spec : WeaponSpec.WEAPONS) {
            String name = def.baseNamespace() + ":" + def.baseName(spec.registryName());
            boolean exists = net.jaams.weaponry_ex.registry.BaseTiers.registeredByBase(def, spec.registryName())
                    || net.jaams.weaponry_ex.registry.BaseTiers.removed(def, spec.registryName());
            if (spec.unique() || spec.name().endsWith("_bladed") || !exists
                    || !net.jaams.weaponry_ex.registry.BaseTiers.hidden(def, spec)) {
                continue;
            }
            JsonObject off = new JsonObject();
            JsonArray conditions = new JsonArray();
            JsonObject never = new JsonObject();
            never.addProperty("type", "forge:false");
            conditions.add(never);
            off.add("conditions", conditions);
            put(resources, name + "_recipe", off);
            put(resources, name + "_recipe_alt", off);
        }
    }

    /** Whether a weapon has a recipe of its own (then the tier's recipe type makes none for it). */
    private static boolean hasOwn(TierDefinition def, String weapon) {
        return def.weapon_recipes != null && def.weapon_recipes.get(weapon) != null;
    }

    private static int ownRecipes(GeneratedPack resources, TierDefinition def, JsonObject material, String doubleIngot,
            String heavyIngot) {
        if (def.weapon_recipes == null || def.weapon_recipes.isEmpty()) {
            return 0;
        }
        int count = 0;
        for (WeaponSpec spec : def.weapons()) {
            net.jaams.weaponry_ex.data.WeaponRecipe own = def.weapon_recipes.get(spec.name());
            if (own == null || own.kind().equals("none")) {
                continue;
            }
            JsonObject recipe = ownRecipe(def, spec, own, material, doubleIngot, heavyIngot);
            if (recipe != null) {
                put(resources, weaponPath(def, spec.name(), spec.registryName()), recipe);
                count++;
            }
        }
        return count;
    }

    @javax.annotation.Nullable
    private static JsonObject ownRecipe(TierDefinition def, WeaponSpec spec, net.jaams.weaponry_ex.data.WeaponRecipe own,
            JsonObject material, String doubleIngot, String heavyIngot) {
        String result = net.jaams.weaponry_ex.registry.TieredItems.itemId(def, spec.registryName());
        JsonObject recipe = new JsonObject();
        switch (own.kind()) {
            case "smithing" -> {
                JsonObject template = cell(own.template, material, doubleIngot, heavyIngot);
                JsonObject base = cell(own.base, material, doubleIngot, heavyIngot);
                JsonObject addition = cell(own.addition, material, doubleIngot, heavyIngot);
                if (template == null || base == null || addition == null) {
                    JaamsWeaponryExMod.LOGGER.warn("'{}': the smithing recipe of '{}' misses a slot, it is left out", def.id,
                            spec.name());
                    return null;
                }
                recipe.addProperty("type", SMITHING_TRANSFORM);
                recipe.add("template", template);
                recipe.add("base", base);
                recipe.add("addition", addition);
                recipe.add("result", result(result));
                return recipe;
            }
            case "shapeless" -> {
                JsonArray ingredients = new JsonArray();
                for (int i = 0; i < 9; i++) {
                    JsonObject ingredient = cell(own.cell(i), material, doubleIngot, heavyIngot);
                    if (ingredient != null) {
                        ingredients.add(ingredient);
                    }
                }
                if (ingredients.isEmpty()) {
                    return null;
                }
                recipe.addProperty("type", "minecraft:crafting_shapeless");
                recipe.addProperty("category", "equipment");
                recipe.add("ingredients", ingredients);
            }
            default -> {
                // The shape as it was put in the grid, without the empty rows and columns around it.
                int top = 3, bottom = -1, left = 3, right = -1;
                for (int i = 0; i < 9; i++) {
                    if (!own.cell(i).isEmpty()) {
                        top = Math.min(top, i / 3);
                        bottom = Math.max(bottom, i / 3);
                        left = Math.min(left, i % 3);
                        right = Math.max(right, i % 3);
                    }
                }
                if (bottom < 0) {
                    return null;
                }
                JsonArray pattern = new JsonArray();
                JsonObject key = new JsonObject();
                java.util.Map<String, Character> letters = new java.util.LinkedHashMap<>();
                for (int row = top; row <= bottom; row++) {
                    StringBuilder line = new StringBuilder();
                    for (int column = left; column <= right; column++) {
                        String value = own.cell(row * 3 + column);
                        if (value.isEmpty()) {
                            line.append(' ');
                            continue;
                        }
                        Character letter = letters.get(value);
                        if (letter == null) {
                            JsonObject ingredient = cell(value, material, doubleIngot, heavyIngot);
                            if (ingredient == null) {
                                return null;
                            }
                            letter = (char) ('a' + letters.size());
                            letters.put(value, letter);
                            key.add(String.valueOf(letter), ingredient);
                        }
                        line.append(letter);
                    }
                    pattern.add(line.toString());
                }
                recipe.addProperty("type", "minecraft:crafting_shaped");
                recipe.addProperty("category", "equipment");
                recipe.add("pattern", pattern);
                recipe.add("key", key);
            }
        }
        JsonObject out = result(result);
        out.addProperty("count", Math.max(1, Math.min(64, own.count)));
        recipe.add("result", out);
        return recipe;
    }

    /** A cell: an item, a tag, or the tier's material ("@raw", "@double", "@heavy"); null when empty or unknown. */
    @javax.annotation.Nullable
    private static JsonObject cell(@javax.annotation.Nullable String value, JsonObject material, String doubleIngot,
            String heavyIngot) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.trim();
        if (v.startsWith("@")) {
            if (material == null) {
                return null;
            }
            return resolve(v, material, doubleIngot, heavyIngot);
        }
        return ingredientValue(v);
    }

    private static void checkCatalog() {
        if (!CATALOG_CHECKED.compareAndSet(false, true)) {
            return;
        }
        Set<String> weapons = new LinkedHashSet<>();
        for (WeaponSpec weapon : WeaponSpec.WEAPONS) {
            if (!weapon.unique()) {
                // The unique weapons have no recipe of a tier: only their own (weapon_recipes).
                weapons.add(weapon.name());
            }
        }
        Set<String> specs = new LinkedHashSet<>();
        for (RecipeSpec spec : RecipeSpec.RECIPES) {
            specs.add(spec.weapon());
        }

        List<String> unreceipable = weapons.stream().filter(w -> !specs.contains(w)).toList();
        List<String> unregistered = specs.stream().filter(w -> !weapons.contains(w)).toList();
        if (!unreceipable.isEmpty()) {
            JaamsWeaponryExMod.LOGGER.error("These weapons are registered but have no recipe, so a "
                    + "tier carrying them could not obtain them: {}. Add a RecipeSpec for each.",
                    String.join(", ", unreceipable));
        }
        if (!unregistered.isEmpty()) {
            JaamsWeaponryExMod.LOGGER.warn("These recipes have no matching weapon, so they are never "
                    + "written: {}", String.join(", ", unregistered));
        }
    }

    private static List<RecipeSpec> weaponsOf(TierDefinition def) {
        Set<String> owned = new LinkedHashSet<>();
        for (WeaponSpec spec : def.weapons()) {
            owned.add(spec.name());
        }
        List<RecipeSpec> specs = new ArrayList<>();
        for (RecipeSpec spec : RecipeSpec.RECIPES) {
            if (owned.contains(spec.weapon()) && !hasOwn(def, spec.weapon())) {
                specs.add(spec);
            }
        }
        return specs;
    }

    private static int normal(GeneratedPack resources, TierDefinition def, JsonObject material,
            String doubleIngot, String heavyIngot) {
        int count = 0;
        for (RecipeSpec spec : weaponsOf(def)) {
            count += craft(resources, def, spec, material, doubleIngot, heavyIngot);
        }
        return count;
    }

    private static int craft(GeneratedPack resources, TierDefinition def, RecipeSpec spec,
            JsonObject material, String doubleIngot, String heavyIngot) {
        JsonObject recipe = new JsonObject();
        recipe.addProperty("type", "minecraft:crafting_shaped");
        recipe.addProperty("group", spec.weapon());
        recipe.addProperty("category", spec.category());
        JsonArray pattern = new JsonArray();
        spec.pattern().forEach(pattern::add);
        recipe.add("pattern", pattern);
        JsonObject key = new JsonObject();
        for (Map.Entry<Character, String> entry : spec.key().entrySet()) {
            key.add(String.valueOf(entry.getKey()),
                    resolve(entry.getValue(), material, doubleIngot, heavyIngot));
        }
        recipe.add("key", key);
        recipe.add("result", result(net.jaams.weaponry_ex.registry.TieredItems.itemId(def, registryName(spec))));
        put(resources, weaponPath(def, spec.weapon(), registryName(spec)), recipe);
        return 1;
    }

    private static int ingots(GeneratedPack resources, TierDefinition def, JsonObject raw,
            String doubleIngot, String heavyIngot) {
        if (raw == null) {
            return 0;
        }
        put(resources, "ex_" + def.id + "_" + def.doubleMaterialName() + "_recipe", shapeless("double_ingot",
                "misc", doubleIngot, ingredientTag(FORGING_TOOL), raw, raw));
        put(resources, "ex_" + def.id + "_" + def.heavyMaterialName() + "_recipe", shapeless("heavy_ingot",
                "misc", heavyIngot, ingredientTag(FORGING_TOOL), item(doubleIngot), item(doubleIngot)));
        return 2;
    }

    private static int smithing(GeneratedPack resources, TierDefinition def, JsonObject material,
            String doubleIngot, String heavyIngot) {
        if (!def.hasBaseTier() || !def.hasSmithingTemplate()) {
            JaamsWeaponryExMod.LOGGER.warn("Tier '{}': recipe_type is 'smithing' but 'base_tier' or "
                    + "'smithing_template' is missing, so the weapons are crafted at a table "
                    + "instead of upgraded.", def.id);
            return normal(resources, def, material, doubleIngot, heavyIngot);
        }
        String baseTier = def.tier.base_tier.trim();
        String template = def.recipe.smithing_template.trim();
        String table = def.smithingTable();
        boolean vanillaTable = !def.hasCustomSmithingTable();
        if (!vanillaTable && ResourceLocation.tryParse(table) == null) {
            JaamsWeaponryExMod.LOGGER.warn("Tier '{}': 'smithing_table' '{}' is not a valid item id, "
                    + "falling back to the vanilla smithing table.", def.id, table);
            vanillaTable = true;
        }

        int count = 0;
        List<String> crafted = new ArrayList<>();
        for (RecipeSpec spec : weaponsOf(def)) {
            count += generateSmithingRecipe(resources, def, spec, baseTier, template, table, vanillaTable,
                    material, doubleIngot, heavyIngot, crafted);
        }
        if (!crafted.isEmpty()) {
            JaamsWeaponryExMod.LOGGER.debug("Tier '{}': the base mod ships no '{}' version of {}, so "
                    + "those weapons are crafted at a table instead of upgraded.", def.id,
                    baseTier, String.join(", ", crafted));
        }
        return count;
    }

    private static int generateSmithingRecipe(GeneratedPack resources, TierDefinition def, RecipeSpec spec,
            String baseTier, String template, String table, boolean vanillaTable,
            JsonObject material, String doubleIngot, String heavyIngot, List<String> crafted) {
        String basePath = baseTier + "_" + registryName(spec);
        // An upgrade from another definition of this mod: its weapon is the base.
        String extended = net.jaams.weaponry_ex.data.TierUpgrades.extendedTier(baseTier);
        String baseItem = extended != null ? OWN + ":" + extended + "_" + registryName(spec) : NAMESPACE + ":" + basePath;
        boolean baseExists = extended != null
                ? net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.ResourceLocation.parse(baseItem))
                : baseItemExists(basePath);
        if (!baseExists) {

            crafted.add(spec.weapon());
            return craft(resources, def, spec, material, doubleIngot, heavyIngot);
        }
        JsonObject recipe = new JsonObject();
        recipe.addProperty("type", vanillaTable ? SMITHING_TRANSFORM : TABLE_SMITHING_TRANSFORM);
        recipe.add("template", item(template));
        recipe.add("base", item(baseItem));
        recipe.add("addition", resolve(spec.smithingAddition(), material, doubleIngot, heavyIngot));
        recipe.add("result", result(net.jaams.weaponry_ex.registry.TieredItems.itemId(def, registryName(spec))));
        if (!vanillaTable) {
            recipe.addProperty("smithing_table", table);
        }
        put(resources, weaponPath(def, spec.weapon(), registryName(spec)), recipe);
        return 1;
    }

    private static String registryName(RecipeSpec spec) {
        WeaponSpec weapon = WeaponSpec.byName(spec.weapon());
        return weapon != null ? weapon.registryName() : spec.weapon();
    }

    private static boolean baseItemExists(String path) {
        return BaseLang.ships(path, true);
    }

    private static JsonObject ingotMaterial(TierDefinition def) {
        if (def.hasIngotMaterial()) {
            return ingredientValue(def.recipe.ingot_material.trim());
        }
        return def.hasBaseMaterial() ? ingredientValue(def.recipe.base_material.trim()) : null;
    }

    /** A recipe file: "path" in the base mod's namespace, or "namespace:path". */
    private static ResourceLocation recipe(String path) {
        int colon = path.indexOf(':');
        return colon < 0 ? ResourceLocation.tryBuild(NAMESPACE, "recipes/" + path + ".json")
                : ResourceLocation.tryBuild(path.substring(0, colon), "recipes/" + path.substring(colon + 1) + ".json");
    }

    private static void put(GeneratedPack resources, String path, JsonObject recipe) {
        resources.put(recipe(path), GSON.toJson(recipe));
    }

    private static JsonObject ingredientValue(String value) {
        return value.startsWith("#") ? ingredientTag(value) : item(value);
    }

    private static JsonObject item(String id) {
        JsonObject json = new JsonObject();
        json.addProperty("item", id);
        return json;
    }

    private static JsonObject ingredientTag(String tag) {
        JsonObject json = new JsonObject();
        json.addProperty("tag", tag.startsWith("#") ? tag.substring(1) : tag);
        return json;
    }

    private static JsonObject result(String id) {
        JsonObject json = new JsonObject();
        json.addProperty("item", id);
        json.addProperty("count", 1);
        return json;
    }

    private static JsonObject shapeless(String group, String category, String output,
            JsonObject... ingredients) {
        JsonObject recipe = new JsonObject();
        recipe.addProperty("type", "minecraft:crafting_shapeless");
        recipe.addProperty("group", group);
        recipe.addProperty("category", category);
        JsonArray array = new JsonArray();
        for (JsonObject ingredient : ingredients) {
            array.add(ingredient);
        }
        recipe.add("ingredients", array);
        recipe.add("result", result(output));
        return recipe;
    }

    private static JsonObject resolve(String token, JsonObject raw, String doubleIngot,
            String heavyIngot) {
        return switch (token) {
            case RecipeSpec.RAW -> raw;
            case RecipeSpec.DOUBLE -> doubleIngot == null ? raw : item(doubleIngot);
            case RecipeSpec.HEAVY -> heavyIngot == null ? raw : item(heavyIngot);
            default -> ingredientValue(token);
        };
    }
}
