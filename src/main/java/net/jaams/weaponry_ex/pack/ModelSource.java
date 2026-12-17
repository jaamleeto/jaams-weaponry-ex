package net.jaams.weaponry_ex.pack;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.TextureSection;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.data.TierSection.Density;
import net.jaams.weaponry_ex.data.TierSection.MaterialType;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class ModelSource {

    private static final Logger LOGGER = LogManager.getLogger(JaamsWeaponryExMod.MOD_NAME);
    private static final String BASE_MODEL = "assets/jaams_weaponry_ex/models/item/";
    private static final String BASE_NAMESPACE = JaamsWeaponryExMod.MODID;

    private static final String ITEM_PREFIX = JaamsWeaponryExMod.ITEM_NAMESPACE + ":item/";

    private static final String BASE_PREFIX = ITEM_PREFIX + "base_";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private ModelSource() {
    }

    public static boolean has(String baseModelName) {
        return JaamsWeaponryExMod.class.getClassLoader()
                .getResource(BASE_MODEL + baseModelName + ".json") != null;
    }

    public static boolean hasClasspath(String path) {
        return JaamsWeaponryExMod.class.getClassLoader().getResource(path) != null;
    }

    public static Set<String> closure(String weaponName) {
        Set<String> found = new LinkedHashSet<>();
        Deque<String> pending = new ArrayDeque<>();
        pending.add(weaponName);
        while (!pending.isEmpty()) {
            String name = pending.pop();
            if (!found.add(name)) {
                continue;
            }

            pending.addAll(references(readModel(name)));
        }
        return found;
    }

    public static Set<String> sprites(String weaponName) {
        Set<String> found = new LinkedHashSet<>();
        found.add("base_" + weaponName);
        for (String model : closure(weaponName)) {
            collectSprites(readModel(model), found);
        }
        return found;
    }

    private static Set<String> references(JsonObject model) {
        Set<String> found = new LinkedHashSet<>();
        collectReferences(model, found);
        return found;
    }

    private static void collectSprites(JsonElement element, Set<String> out) {
        if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                JsonElement value = entry.getValue();
                if ("textures".equals(entry.getKey()) && value.isJsonObject()) {
                    for (JsonElement sprite : value.getAsJsonObject().asMap().values()) {
                        addSprite(sprite, out);
                    }
                } else {
                    collectSprites(value, out);
                }
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                collectSprites(child, out);
            }
        }
    }

    private static void addSprite(JsonElement value, Set<String> out) {
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
            String sprite = value.getAsString();
            if (sprite.startsWith(ITEM_PREFIX)) {
                out.add(sprite.substring(ITEM_PREFIX.length()));
            }
        }
    }

    private static void collectReferences(JsonElement element, Set<String> out) {
        if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                if ("textures".equals(entry.getKey())) {
                    continue;
                }
                collectReferences(entry.getValue(), out);
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                collectReferences(child, out);
            }
        } else if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            String value = element.getAsString();
            if (value.startsWith(BASE_PREFIX)) {
                out.add(value.substring(BASE_PREFIX.length()));
            }
        }
    }

    private static JsonObject readModel(String baseModelName) {
        try (InputStream in = JaamsWeaponryExMod.class.getClassLoader()
                .getResourceAsStream(BASE_MODEL + "base_" + baseModelName + ".json")) {
            if (in != null) {
                JsonObject model = GSON.fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8),
                        JsonObject.class);
                if (model != null) {
                    return model;
                }
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to read base model {}", baseModelName, e);
        }
        return new JsonObject();
    }

    public static byte[] forTier(String weaponName, String baseModelName, TierDefinition tier) {        String tierId = tier.id;
        MaterialType material = tier.getMaterialType();
        String path = BASE_MODEL + baseModelName + ".json";
        try (InputStream in = JaamsWeaponryExMod.class.getClassLoader().getResourceAsStream(path)) {
            if (in != null) {
                String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                JsonObject model = GSON.fromJson(json, JsonObject.class);
                if (model != null) {
                    stripForgeData(model);
                    json = GSON.toJson(model);
                }

                json = json.replace("\"" + BASE_NAMESPACE + ":item/" + material.baseTextureName(Density.HEAVY),
                        "\"" + JaamsWeaponryExMod.ITEM_NAMESPACE + ":item/" + tier.heavyMaterialName());
                json = json.replace("\"" + BASE_NAMESPACE + ":item/" + material.baseTextureName(Density.LIGHT),
                        "\"" + JaamsWeaponryExMod.ITEM_NAMESPACE + ":item/" + tier.doubleMaterialName());
                json = json.replace("\"" + BASE_NAMESPACE + ":item/base_",
                        "\"" + JaamsWeaponryExMod.ITEM_NAMESPACE + ":item/" + tierId + "_");
                return applyTextures(json, weaponName, baseModelName, tier).getBytes(StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to read base model {}", path, e);
        }
        return fallback(weaponName, baseModelName, tierId);
    }

    public static byte[] forTier(String baseModelName, TierDefinition tier) {
        return forTier(baseModelName.substring("base_".length()), baseModelName, tier);
    }

    private static void stripForgeData(JsonElement element) {
        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            object.remove("forge_data");
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                stripForgeData(entry.getValue());
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                stripForgeData(child);
            }
        }
    }

    private static byte[] fallback(String weaponName, String baseModelName, String tierId) {
        JsonObject model = new JsonObject();
        if (!baseModelName.equals("base_" + weaponName)) {
            model.addProperty("parent", "item/generated");
            JsonObject textures = new JsonObject();
            textures.addProperty("layer0", JaamsWeaponryExMod.ITEM_NAMESPACE + ":item/"
                    + tierId + "_" + baseModelName.substring("base_".length()));
            model.add("textures", textures);
        } else {
            model.addProperty("parent", JaamsWeaponryExMod.MODID + ":item/" + baseModelName);
        }
        return GSON.toJson(model).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * The textures of one's own ({@code textures} of the definition) put in the model's layers: layer 0 is the
     * material, layer 1 the handle, in the inventory model and in the big in-hand one (its textures say "_handheld").
     * A whole icon takes layer 0 and drops the others. A material item takes its own texture as layer 0.
     */
    private static String applyTextures(String json, String weaponName, String baseModelName, TierDefinition tier) {
        String out = ownTextures(json, weaponName, baseModelName, tier);
        return emissive(out, baseModelName, tier);
    }

    /**
     * The layers that glow in the dark ({@code properties.emissive}): full light on them, as Forge's item_layers
     * model reads it ({@code forge_data.layers}). A model drawn by the vanilla generator gets that loader for it.
     */
    private static String emissive(String json, String baseModelName, TierDefinition tier) {
        String value = tier.properties.emissive == null ? "none" : tier.properties.emissive.trim().toLowerCase(java.util.Locale.ROOT);
        boolean material = value.equals("material") || value.equals("both");
        boolean handle = value.equals("handle") || value.equals("both");
        if (!material && !handle) {
            return json;
        }
        JsonObject model;
        try {
            model = GSON.fromJson(json, JsonObject.class);
        } catch (RuntimeException e) {
            return json;
        }
        if (model == null || !model.has("textures") || !model.getAsJsonObject("textures").has("layer0")
                || model.has("loader") && !"forge:item_layers".equals(model.get("loader").getAsString())) {
            return json;
        }
        JsonObject textures = model.getAsJsonObject("textures");
        boolean materialItem = baseModelName.startsWith(Density.HEAVY.prefix()) || baseModelName.startsWith(Density.LIGHT.prefix());
        JsonObject layers = new JsonObject();
        for (int i = 0; textures.has("layer" + i); i++) {
            boolean glows = i == 0 ? material : i == 1 && handle && !materialItem;
            if (glows) {
                JsonObject light = new JsonObject();
                light.addProperty("block_light", 15);
                light.addProperty("sky_light", 15);
                layers.add(String.valueOf(i), light);
            }
        }
        if (layers.size() == 0) {
            return json;
        }
        if (!model.has("loader")) {
            model.addProperty("loader", "forge:item_layers");
        }
        JsonObject forgeData = new JsonObject();
        forgeData.add("layers", layers);
        model.add("forge_data", forgeData);
        return GSON.toJson(model);
    }

    private static String ownTextures(String json, String weaponName, String baseModelName, TierDefinition tier) {
        if (tier.textures == null) {
            return json;
        }
        JsonObject model;
        try {
            model = GSON.fromJson(json, JsonObject.class);
        } catch (RuntimeException e) {
            return json;
        }
        if (model == null) {
            return json;
        }
        boolean heavy = baseModelName.startsWith(Density.HEAVY.prefix());
        boolean light = baseModelName.startsWith(Density.LIGHT.prefix());
        if (heavy || light) {
            String texture = TextureSection.modelId(tier.textures.material(heavy));
            if (texture == null) {
                return json;
            }
            forEachTextures(model, textures -> {
                if (textures.has("layer0")) {
                    textures.addProperty("layer0", texture);
                }
            });
            return GSON.toJson(model);
        }
        WeaponSpec spec = WeaponSpec.byName(weaponName);
        if (spec == null) {
            return json;
        }
        TextureSection.Look look = tier.look(spec);
        forEachTextures(model, textures -> {
            JsonElement first = textures.get("layer0");
            if (first == null || !first.isJsonPrimitive()) {
                return;
            }
            boolean handheld = first.getAsString().contains("_handheld");
            // A mask with decoration: its pixels in a third layer, never tinted (the colours give it white).
            if (look.decorated(handheld) && textures.has("layer1") && first.getAsString().endsWith("_0")) {
                String layer0 = first.getAsString();
                textures.addProperty("layer2", layer0.substring(0, layer0.length() - 2) + "_2");
            }
            String material = TextureSection.modelId(handheld ? look.handheldMaterial() : look.material());
            String handle = TextureSection.modelId(handheld ? look.handheldHandle() : look.handle());
            boolean whole = handheld ? look.wholeHandheld() : look.wholeIcon();
            if (material != null) {
                textures.addProperty("layer0", material);
            }
            if (whole) {
                for (int i = 1; textures.has("layer" + i); i++) {
                    textures.remove("layer" + i);
                }
            } else if (handle != null) {
                textures.addProperty("layer1", handle);
            }
        });
        return GSON.toJson(model);
    }

    /** Every "textures" object of a model (the model's own and those of its parts). */
    private static void forEachTextures(JsonElement element, java.util.function.Consumer<JsonObject> action) {
        if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                if ("textures".equals(entry.getKey()) && entry.getValue().isJsonObject()) {
                    action.accept(entry.getValue().getAsJsonObject());
                } else {
                    forEachTextures(entry.getValue(), action);
                }
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                forEachTextures(child, action);
            }
        }
    }
}
