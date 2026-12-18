package net.jaams.weaponry_ex.pack;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.ItemFilters;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.TierSection.Density;
import net.jaams.weaponry_ex.data.TierSection.MaterialType;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.diag.TierDiagnostics;
import net.jaams.weaponry_ex.registry.TieredItems;
import net.jaams.weaponry_ex.registry.TieredItems.TierEntry;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PackFactory {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static final String DESCRIPTION_KEY = "pack.jaams_weaponry_ex.description";

    private static final String PRESET_FOLDER = "data/jaams_weaponry/weapon_attributes/jaams_presets/";

    private static final String CAPABILITY_FOLDER = "data/jaams_weaponry/capabilities/weapons/";

    private static final List<String> CAPABILITY_TIERS = List.of(
            "shinerite", "wooden", "stone", "iron", "golden", "diamond", "netherite",
            "copper", "electrum", "enderium", "rosegold");

    private static final String BASE_DATA = "jaams_weaponry";

    private PackFactory() {
    }

    private static void putWeaponData(GeneratedPack resources, String folder, String weapon, byte[] data) {
        String path = folder + "/" + weapon + ".json";
        resources.put(ResourceLocation.tryBuild(BASE_DATA, path), data);
        resources.put(ResourceLocation.tryBuild(JaamsWeaponryExMod.ITEM_NAMESPACE, path), data);
    }

    public static Pack clientPack() {
        GeneratedPack resources = new GeneratedPack("jaams_weaponry_ex_models", PackType.CLIENT_RESOURCES,
                "pack.jaams_weaponry_ex.description", JaamsWeaponryExMod.ITEM_NAMESPACE);

        Map<String, JsonObject> langs = new LinkedHashMap<>();
        // The base mod's tiers taken over: their weapons' models and names go in its namespace.
        resources.allowNamespace(JaamsWeaponryExMod.BASE_NAMESPACE);
        Map<String, JsonObject> baseLangs = new LinkedHashMap<>();
        // The textures of config/jaams/weaponry_ex/textures, used as "custom:<name>".
        for (Map.Entry<String, byte[]> texture : CustomTextures.forPack().entrySet()) {
            resources.put(ResourceLocation.tryBuild(JaamsWeaponryExMod.ITEM_NAMESPACE, texture.getKey()), texture.getValue());
        }
        for (TierEntry tier : TieredItems.entries()) {
            if (!net.jaams.weaponry_ex.registry.BaseTiers.usable(tier.definition())) {
                // A tier of the base mod that is not made here: its own models and names stay untouched.
                continue;
            }
            try {
                clientTier(resources, langs, baseLangs, tier);
            } catch (RuntimeException e) {
                // One file that cannot be drawn does not take the models of every other with it.
                JaamsWeaponryExMod.LOGGER.error("Could not make the models and textures of '{}'", tier.definition().id, e);
            }
        }
        for (Map.Entry<String, JsonObject> entry : langs.entrySet()) {
            resources.put(ResourceLocation.tryBuild(JaamsWeaponryExMod.ITEM_NAMESPACE,
                    "lang/" + entry.getKey() + ".json"), GSON.toJson(entry.getValue()));
        }
        for (Map.Entry<String, JsonObject> entry : baseLangs.entrySet()) {
            // Only the names changed here: the mod's own language files keep the rest (a pack's lang merges). The key
            // is "namespace/code".
            String key = entry.getKey();
            resources.put(ResourceLocation.tryBuild(key.substring(0, key.indexOf('/')),
                    "lang/" + key.substring(key.indexOf('/') + 1) + ".json"), GSON.toJson(entry.getValue()));
        }

        JaamsWeaponryExMod.LOGGER.debug("Client pack built for {} tier(s) with {} resources",
                TieredItems.entries().size(), resources.size());
        TierDiagnostics.finish(false);
        return wrap("jaams_weaponry_ex_models", resources, DESCRIPTION_KEY, PackType.CLIENT_RESOURCES);
    }

    /** The models, textures and names of one definition. */
    private static void clientTier(GeneratedPack resources, Map<String, JsonObject> langs, Map<String, JsonObject> baseLangs,
            TierEntry tier) {
        TierDefinition def = tier.definition();
        String base = def.id;

        for (Map.Entry<String, byte[]> texture : TextureSource.perTier(def).entrySet()) {
            resources.put(ResourceLocation.tryBuild(JaamsWeaponryExMod.ITEM_NAMESPACE,
                    texture.getKey()), texture.getValue());
        }

        int modelCount = 0;

        for (WeaponSpec weapon : def.weapons()) {
            if (def.base_mod) {
                modelCount += baseWeapon(resources, baseLangs, tier, weapon);
                continue;
            }
            modelCount += generateWeaponModels(resources, langs, tier, base, weapon);
        }

        MaterialType material = def.getMaterialType();
        String heavy = def.heavyMaterialName();
        String dbl = def.doubleMaterialName();
        int materialModels = 0;
        if (def.hasMaterials()) {
            materialModels = 2;
            resources.put(ResourceLocation.tryBuild(JaamsWeaponryExMod.ITEM_NAMESPACE,
                    "models/item/" + heavy + ".json"),
                    ModelSource.forTier(material.baseModelName(Density.HEAVY), def));
            resources.put(ResourceLocation.tryBuild(JaamsWeaponryExMod.ITEM_NAMESPACE,
                    "models/item/" + dbl + ".json"),
                    ModelSource.forTier(material.baseModelName(Density.LIGHT), def));
            for (String code : languagesOf(tier)) {
                JsonObject lang = langs.computeIfAbsent(code, k -> new JsonObject());
                lang.addProperty("item." + JaamsWeaponryExMod.ITEM_NAMESPACE + "." + heavy,
                        materialLabel(code, def, material, Density.HEAVY));
                lang.addProperty("item." + JaamsWeaponryExMod.ITEM_NAMESPACE + "." + dbl,
                        materialLabel(code, def, material, Density.LIGHT));
            }
        }
        JaamsWeaponryExMod.LOGGER.debug("Generated {} models + {} textures for {} '{}'",
                modelCount * 3 + materialModels,
                TextureSource.perTier(def).size(), def.standalone ? "item" : "tier", base);
    }

    /**
     * A weapon of a base mod tier: one it had keeps its model and name unless they are changed here (a look of this
     * mod, names of its own); one added to it gets them in the base mod's namespace.
     */
    private static int baseWeapon(GeneratedPack resources, Map<String, JsonObject> langs, TierEntry tier, WeaponSpec weapon) {
        TierDefinition def = tier.definition();
        String itemName = def.id + "_" + weapon.registryName();
        String baseName = def.baseName(weapon.registryName());
        String namespace = def.baseNamespace();
        boolean had = net.jaams.weaponry_ex.registry.BaseTiers.registeredByBase(def, weapon.registryName());
        if (!had || !def.properties.original_look) {
            // This mod's model (in its namespace, with its textures), and the base mod's id pointing to it.
            generateWeaponModels(resources, new LinkedHashMap<>(), tier, def.id, weapon);
            // The same model under the id of that mod (a copy, not a child: a model's loader is not inherited).
            byte[] model = resources.bytes(ResourceLocation.tryBuild(JaamsWeaponryExMod.ITEM_NAMESPACE,
                    "models/item/" + itemName + ".json"));
            if (model != null) {
                resources.put(ResourceLocation.tryBuild(namespace, "models/item/" + baseName + ".json"), model);
            }
        }
        Set<String> codes = new LinkedHashSet<>(def.translations.keySet());
        codes.addAll(def.nameOverrideCodes(weapon));
        if (def.display_name != null && !def.display_name.isBlank() && !def.display_name.trim().equals(humanize(def.id))) {
            // The display name was changed (the files ship it as the original's): the weapons are named after it.
            codes.add("en_us");
        }
        if (!had) {
            codes.addAll(languagesOf(tier));
        }
        for (String code : codes) {
            JsonObject lang = langs.computeIfAbsent(namespace + "/" + code, k -> new JsonObject());
            lang.addProperty("item." + namespace + "." + baseName,
                    weaponLabel(def, code, weapon, label(tier, code)));
        }
        return 1;
    }

    private static int generateWeaponModels(GeneratedPack resources, Map<String, JsonObject> langs,
            TierEntry tier, String base, WeaponSpec weapon) {
        TierDefinition def = tier.definition();
        String modelName = "base_" + weapon.name();
        String itemName = base + "_" + weapon.registryName();
        resources.put(ResourceLocation.tryBuild(JaamsWeaponryExMod.ITEM_NAMESPACE,
                "models/item/" + itemName + ".json"), ModelSource.forTier(weapon.name(), modelName, def));

        String specName = base + "_" + weapon.name();
        List<String> subModelNames = specName.equals(itemName)
                ? List.of(itemName)
                : List.of(specName, itemName);
        for (String model : ModelSource.closure(weapon.name())) {
            if (model.equals(weapon.name())) {
                continue;
            }
            for (String name : subModelNames) {

                String pose = "base_" + model;
                resources.put(ResourceLocation.tryBuild(JaamsWeaponryExMod.ITEM_NAMESPACE,
                        "models/item/" + name + model.substring(weapon.name().length()) + ".json"),
                        ModelSource.forTier(weapon.name(), pose, def));
            }
        }
        resources.put(ResourceLocation.tryBuild(JaamsWeaponryExMod.ITEM_NAMESPACE,
                "item_skins/" + itemName + ".json"),
                ItemSkinSource.forTier(weapon.registryName(), tier.definition().look(weapon).color(),
                        tier.definition().look(weapon).trailColor()));
        for (String code : languagesOf(tier)) {
            JsonObject lang = langs.computeIfAbsent(code, k -> new JsonObject());
            lang.addProperty("item." + JaamsWeaponryExMod.ITEM_NAMESPACE + "." + itemName,
                    weaponLabel(def, code, weapon, label(tier, code)));
        }
        return 1;
    }

    public static Pack serverPack() {
        GeneratedPack resources = new GeneratedPack("jaams_weaponry_ex_data", PackType.SERVER_DATA,
                "pack.jaams_weaponry_ex.description", BASE_DATA, JaamsWeaponryExMod.ITEM_NAMESPACE);

        Map<String, JsonArray> ownTags = new LinkedHashMap<>();
        Map<String, JsonArray> baseTags = new LinkedHashMap<>();
        Map<String, Map<String, LinkedHashSet<String>>> customTags = new LinkedHashMap<>();

        List<String> tierIds = new ArrayList<>();
        for (TierEntry tier : TieredItems.entries()) {
            TierDefinition def = tier.definition();
            String base = def.id;
            tierIds.add(base);
            boolean intoBase = def.tier.base_tags || def.base_mod;
            if (!net.jaams.weaponry_ex.registry.BaseTiers.usable(def)) {
                continue;
            }

            try {
                if (net.jaams.weaponry_ex.registry.BaseTiers.forced(def)) {
                    // Registered without the mod its mod waits for: that mod's recipes of it, without that wait
                    // (the tier's own recipes, below, still take their place when it has them).
                    RecipeFactory.withoutTheirConditions(resources, def);
                }
                for (WeaponSpec weapon : def.weapons()) {
                    processWeapon(resources, ownTags, intoBase ? baseTags : null, customTags, def, base,
                            weapon);
                }
                processMaterialTags(customTags, def);
                processTierTag(customTags, def);
                RecipeFactory.add(resources, tier);
            } catch (RuntimeException e) {
                // One file whose data cannot be made does not take every other's with it.
                JaamsWeaponryExMod.LOGGER.error("Could not make the recipes and tags of '{}'", def.id, e);
            }
        }

        // The tiers of Jaam's Weaponry turned off: none of their recipes.
        for (TierDefinition off : net.jaams.weaponry_ex.registry.BaseTiers.turnedOff()) {
            try {
                RecipeFactory.turnedOff(resources, off);
            } catch (RuntimeException e) {
                JaamsWeaponryExMod.LOGGER.error("Could not turn off the recipes of '{}'", off.id, e);
            }
        }

        // Dyeing: in place of the base mod's dye recipe, the same one minding each weapon's "dyeable".
        JsonObject dye = new JsonObject();
        dye.addProperty("type", JaamsWeaponryExMod.MODID + ":dyeable");
        dye.addProperty("category", "misc");
        resources.put(ResourceLocation.tryBuild(BASE_DATA, "recipes/dyeable_recipe.json"), GSON.toJson(dye));

        JsonArray tabEntries = buildTabEntries(TieredItems.entries(), JaamsWeaponryExMod.ITEM_NAMESPACE);

        for (Map.Entry<String, JsonArray> entry : ownTags.entrySet()) {
            resources.put(ResourceLocation.tryBuild(JaamsWeaponryExMod.ITEM_NAMESPACE,
                    tagPath(entry.getKey())), tagFile(entry.getValue()));
        }

        if (baseTags.isEmpty()) {
            JaamsWeaponryExMod.LOGGER.debug("No tier asked for the base mod's item tags, so "
                    + "{} tag file(s) are left alone. The weapons are only in this mod's own tags",
                    ownTags.size());
        } else {
            for (Map.Entry<String, JsonArray> entry : baseTags.entrySet()) {
                resources.put(ResourceLocation.tryBuild(BASE_DATA,
                        tagPath(entry.getKey())), tagFile(entry.getValue()));
            }
        }

        for (Map.Entry<String, Map<String, LinkedHashSet<String>>> namespace : customTags.entrySet()) {
            resources.allowNamespace(namespace.getKey());
            for (Map.Entry<String, LinkedHashSet<String>> entry : namespace.getValue().entrySet()) {
                JsonArray values = new JsonArray();
                for (String item : entry.getValue()) {
                    values.add(tagValue(item));
                }
                resources.put(ResourceLocation.tryBuild(namespace.getKey(), entry.getKey()),
                        tagFile(values));
            }
        }

        if (!tabEntries.isEmpty()) {
            writeTabModifiers(resources, tabEntries);
        }

        JaamsWeaponryExMod.LOGGER.debug("Server data pack built for {} tier(s) with {} resources",
                TieredItems.entries().size(), resources.size());

        TierDiagnostics.finish(false);
        return wrap("jaams_weaponry_ex_data", resources, DESCRIPTION_KEY, PackType.SERVER_DATA);
    }

    /**
     * The creative tab entries, in several files. Jaam's Weaponry and Jaam's Shinerite both read every
     * "jaams/tab_modifier" file and send each one to the players as one string, which cannot pass 32767 characters (a
     * longer one keeps players from joining). So the entries are split in files kept well below that.
     */
    private static void writeTabModifiers(GeneratedPack resources, JsonArray entries) {
        // They send it pretty printed (indented), so that is the size that counts; half of the limit leaves room for
        // the deeper indent inside the file.
        final int limit = 16000;
        Gson compact = new GsonBuilder().disableHtmlEscaping().create();
        List<JsonArray> parts = new ArrayList<>();
        JsonArray part = new JsonArray();
        int size = 0;
        for (JsonElement entry : entries) {
            int length = GSON.toJson(entry).length() * 3 / 2 + 8;
            if (part.size() > 0 && size + length > limit) {
                parts.add(part);
                part = new JsonArray();
                size = 0;
            }
            part.add(entry);
            size += length;
        }
        if (part.size() > 0) {
            parts.add(part);
        }
        for (int i = 0; i < parts.size(); i++) {
            JsonObject tab = new JsonObject();
            tab.addProperty("tab_id", "weaponry");
            tab.addProperty("priority", 0);
            tab.add("entries", parts.get(i));
            resources.put(ResourceLocation.tryBuild("jaams_weaponry",
                    "jaams/tab_modifier/jaams_weaponry_ex_tiers" + (i == 0 ? "" : "_" + (i + 1)) + ".json"),
                    compact.toJson(tab));
        }
    }

    private static void processWeapon(GeneratedPack resources, Map<String, JsonArray> ownTags,
            Map<String, JsonArray> baseTags, Map<String, Map<String, LinkedHashSet<String>>> customTags,
            TierDefinition def, String base, WeaponSpec weapon) {
        String itemName = base + "_" + weapon.registryName();
        String item = net.jaams.weaponry_ex.registry.TieredItems.itemId(def, weapon.registryName());
        if (def.base_mod && net.jaams.weaponry_ex.registry.BaseTiers.registeredByBase(def, weapon.registryName())) {
            // One of the base mod's own weapons: it has its tags and data already; only the file's own tags.
            for (String tag : def.tags.tagsFor(weapon)) {
                addCustomTag(customTags, tag, item);
            }
            return;
        }
        List<String> tags = new ArrayList<>();
        tags.add(weapon.tag());
        tags.addAll(WeaponSpec.EXTRA_TAGS.getOrDefault(weapon.name(), List.of()));
        for (String tag : tags) {
            ownTags.computeIfAbsent(tag, k -> new JsonArray()).add(tagValue(item));
            if (baseTags != null) {
                baseTags.computeIfAbsent(tag, k -> new JsonArray()).add(tagValue(item));
            }
        }
        for (String tag : def.tags.tagsFor(weapon)) {
            addCustomTag(customTags, tag, item);
        }
        if (hasWeaponPreset(weapon)) {
            putWeaponData(resources, "weapon_attributes", itemName, weaponAttributes(weapon));
        }
        byte[] capability = weaponCapability(weapon);
        if (capability != null) {
            putWeaponData(resources, "capabilities/weapons", itemName, capability);
        }
    }

    private static void processMaterialTags(Map<String, Map<String, LinkedHashSet<String>>> customTags,
            TierDefinition def) {
        if (!def.hasMaterials() || def.tags.materials.isEmpty()) {
            return;
        }
        for (String material : List.of(def.heavyMaterialName(), def.doubleMaterialName())) {
            String item = JaamsWeaponryExMod.ITEM_NAMESPACE + ":" + material;
            for (String tag : def.tags.materials) {
                addCustomTag(customTags, tag, item);
            }
        }
    }

    private static void processTierTag(Map<String, Map<String, LinkedHashSet<String>>> customTags,
            TierDefinition def) {
        if (def.standalone || !def.tags.tier_tag.enabled) {
            return;
        }
        String tag = tierTagId(def, def.tags.tier_tag.name);
        for (WeaponSpec weapon : def.weapons()) {
            if (ItemFilters.matchesName(def.tags.tier_tag.exclude_items, weapon.name())) {
                continue;
            }
            addCustomTag(customTags, tag,
                    JaamsWeaponryExMod.ITEM_NAMESPACE + ":" + def.id + "_" + weapon.registryName());
        }
        for (String extra : def.tags.tier_tag.include_items) {
            String value = resolveItemRef(extra);
            if (value != null) {
                addCustomTag(customTags, tag, value);
            }
        }
    }

    private static String tierTagId(TierDefinition def, String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) {
            return JaamsWeaponryExMod.ITEM_NAMESPACE + ":tier/" + def.id;
        }
        return value.indexOf(':') < 0
                ? JaamsWeaponryExMod.ITEM_NAMESPACE + ":" + value
                : value;
    }

    private static String resolveItemRef(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        boolean reference = value.charAt(0) == '#';
        String id = reference ? value.substring(1) : value;
        if (id.indexOf(':') < 0) {
            id = JaamsWeaponryExMod.ITEM_NAMESPACE + ":" + id;
        }
        return reference ? "#" + id : id;
    }

    private static void addCustomTag(Map<String, Map<String, LinkedHashSet<String>>> customTags,
            String rawTag, String item) {
        String tag = rawTag == null ? "" : rawTag.trim();
        if (tag.isEmpty()) {
            return;
        }
        int colon = tag.indexOf(':');
        ResourceLocation id = colon < 0
                ? ResourceLocation.tryParse(BASE_DATA + ":" + tag)
                : ResourceLocation.tryParse(tag);
        if (id == null) {
            return;
        }
        String file = "tags/items/" + id.getPath() + ".json";
        customTags.computeIfAbsent(id.getNamespace(), k -> new LinkedHashMap<>())
                .computeIfAbsent(file, k -> new LinkedHashSet<>())
                .add(item);
    }

    private static byte[] weaponCapability(WeaponSpec weapon) {
        for (String tier : CAPABILITY_TIERS) {
            byte[] capability = classpathBytes(CAPABILITY_FOLDER + tier + "_" + weapon.registryName() + ".json");
            if (capability != null) {
                return capability;
            }
        }
        return null;
    }

    private static String tagPath(String tag) {
        return "tags/items/" + (tag.indexOf('/') >= 0 ? tag : "item/" + tag) + ".json";
    }

    public static boolean hasWeaponPreset(WeaponSpec weapon) {
        return ModelSource.hasClasspath(PRESET_FOLDER + weapon.preset() + ".json");
    }

    public static boolean hasWeaponCapability(WeaponSpec weapon) {
        return weaponCapability(weapon) != null;
    }

    private static JsonObject tagValue(String item) {
        JsonObject value = new JsonObject();
        value.addProperty("id", item);
        value.addProperty("required", false);
        return value;
    }

    private static byte[] tagFile(JsonArray values) {
        JsonObject tag = new JsonObject();
        tag.addProperty("replace", false);
        tag.add("values", values);
        return GSON.toJson(tag).getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] weaponAttributes(WeaponSpec weapon) {
        JsonObject parentOnly = new JsonObject();
        parentOnly.addProperty("parent", "jaams_weaponry:jaams_presets/" + weapon.preset());
        return GSON.toJson(parentOnly).getBytes(StandardCharsets.UTF_8);
    }

    static JsonArray buildTabEntries(List<TierEntry> tiers, String namespace) {
        List<TabPlacement> placements = new ArrayList<>();
        for (TierEntry tier : tiers) {
            TierDefinition def = tier.definition();
            if (!net.jaams.weaponry_ex.registry.BaseTiers.usable(def)) {
                continue;
            }
            String tierAnchor = def.tier.tab_insert_after != null && !def.tier.tab_insert_after.isBlank()
                    ? def.tier.tab_insert_after.trim() : "jaams_weaponry:double_netherite_ingot";
            // A tier Jaam's Weaponry registers itself is in its tab already: only the weapons this mod adds to it go
            // in, each right after the weapon before it in the tab's order (a scattergun put in place of a pistol
            // takes the pistol's place), or before the first of the tier's own when none comes before it. A tier this
            // mod registers without the mod it waits for is not in that tab: all of it goes in.
            boolean inTheirTab = def.base_mod && !net.jaams.weaponry_ex.registry.BaseTiers.forced(def);
            List<String> order = new ArrayList<>();
            Set<String> theirs = new LinkedHashSet<>();
            Set<String> owned = new LinkedHashSet<>();
            for (WeaponSpec spec : def.weapons()) {
                owned.add(spec.name());
            }
            for (String weapon : WeaponSpec.TAB_ORDER) {
                WeaponSpec spec = WeaponSpec.byName(weapon);
                if (spec == null || !owned.contains(spec.name())) {
                    continue;
                }
                String id = net.jaams.weaponry_ex.registry.TieredItems.itemId(def, spec.registryName());
                order.add(id);
                if (inTheirTab && net.jaams.weaponry_ex.registry.BaseTiers.registeredByBase(def, spec.registryName())) {
                    theirs.add(id);
                }
            }
            String previous = null;
            for (int i = 0; i < order.size(); i++) {
                String id = order.get(i);
                if (theirs.contains(id)) {
                    previous = id;
                    continue;
                }
                if (previous != null) {
                    placements.add(new TabPlacement(id, previous, "after"));
                } else {
                    String next = null;
                    for (int k = i + 1; k < order.size() && next == null; k++) {
                        if (theirs.contains(order.get(k))) {
                            next = order.get(k);
                        }
                    }
                    if (next != null) {
                        placements.add(new TabPlacement(id, next, "before"));
                    } else {
                        placements.add(new TabPlacement(id, tierAnchor, "after"));
                    }
                }
                previous = id;
            }

            if (def.hasMaterials()) {
                String last = previous != null ? previous : tierAnchor;
                placements.add(new TabPlacement(namespace + ":" + def.heavyMaterialName(), last, "after"));
                placements.add(new TabPlacement(namespace + ":" + def.doubleMaterialName(), namespace + ":" + def.heavyMaterialName(), "after"));
            } else if (def.base_mod && net.jaams.weaponry_ex.registry.BaseTiers.forced(def)) {
                String last = previous != null ? previous : tierAnchor;
                for (String density : new String[] { "heavy", "double" }) {
                    ResourceLocation material = net.jaams.weaponry_ex.registry.BaseTiers.materialItem(def, density);
                    if (material != null) {
                        placements.add(new TabPlacement(material.toString(), last, "after"));
                        last = material.toString();
                    }
                }
            }
        }

        Map<String, TabPlacement> producers = new HashMap<>();
        for (TabPlacement placement : placements) {
            producers.put(placement.item(), placement);
        }
        JsonArray entries = new JsonArray();
        Set<String> emitted = new LinkedHashSet<>();
        for (TabPlacement placement : placements) {
            placement.append(producers, emitted, entries);
        }
        return entries;
    }

    private record TabPlacement(String item, String anchor, String position) {
        void append(Map<String, TabPlacement> producers, Set<String> emitted, JsonArray entries) {
            if (!emitted.add(item)) {
                return;
            }
            TabPlacement dependency = producers.get(anchor);
            if (dependency != null) {
                dependency.append(producers, emitted, entries);
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("item", item);
            entry.addProperty(position, anchor);
            entries.add(entry);
        }
    }

    private static byte[] classpathBytes(String path) {
        try (java.io.InputStream in = JaamsWeaponryExMod.class.getClassLoader().getResourceAsStream(path)) {
            if (in != null) {
                return in.readAllBytes();
            }
        } catch (Exception e) {
            JaamsWeaponryExMod.LOGGER.warn("Failed to read class path resource {}", path, e);
        }
        return null;
    }

    private static Pack wrap(String id, GeneratedPack resources, String descriptionKey, PackType type) {
        return Pack.readMetaAndCreate(id, Component.translatable(descriptionKey), true,
                name -> resources, type, Pack.Position.TOP, PackSource.BUILT_IN);
    }

    private static String humanize(String name) {
        for (WeaponSpec spec : WeaponSpec.WEAPONS) {
            if (spec.name().equals(name)) {
                return spec.label();
            }
        }
        String[] parts = name.split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    private static Set<String> languagesOf(TierEntry tier) {
        LinkedHashSet<String> codes = new LinkedHashSet<>(BaseLang.shipped());
        codes.addAll(tier.definition().translations.keySet());
        return codes;
    }

    private static String label(TierEntry tier, String code) {
        return label(tier.definition(), code);
    }

    private static String label(TierDefinition def, String code) {
        return def.displayNameFor(code);
    }

    private static String weaponLabel(TierDefinition def, String code, WeaponSpec weapon, String tierLabel) {
        String overridden = def == null ? null : def.overriddenName(weapon, code);
        if (overridden != null) {
            return overridden;
        }
        String fromBase = BaseLang.weapon(code, weapon.registryName(), tierLabel);
        return fromBase != null ? fromBase : tierLabel + " " + humanize(weapon.registryName());
    }

    private static String materialLabel(String code, TierDefinition def, MaterialType material,
            Density density) {
        boolean heavy = density == Density.HEAVY;
        String fromBase = switch (material) {
            case INGOT -> heavy ? BaseLang.heavyIngot(code, label(def, code))
                    : BaseLang.doubleIngot(code, label(def, code));
            case COMPRESSED -> heavy ? BaseLang.heavyCompressed(code, def.materialWord())
                    : BaseLang.doubleCompressed(code, def.materialWord());
            case GEM -> heavy ? BaseLang.heavyGem(code, def.materialWord())
                    : BaseLang.doubleGem(code, def.materialWord());
        };
        if (fromBase != null) {
            return fromBase;
        }
        return switch (material) {
            case INGOT -> density.label() + " " + label(def, code) + " Ingot";
            case COMPRESSED -> density.label() + " Compressed " + def.materialWord();
            case GEM -> density.label() + " " + def.materialWord();
        };
    }
}
