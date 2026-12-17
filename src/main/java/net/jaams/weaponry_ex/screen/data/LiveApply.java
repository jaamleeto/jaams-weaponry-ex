package net.jaams.weaponry_ex.screen.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.diag.TierValidator;
import net.jaams.weaponry_ex.item.TierItemHooks;
import net.jaams.weaponry_ex.registry.TieredItems;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles.Kind;

/**
 * Applying a saved definition while the game runs. Only what makes the items needs a restart: which items exist and
 * how they are registered (their names, durability, rarity, fire resistance, repair item, the tier's numbers baked
 * into them). Everything else is copied onto the definition the items read: effects, attributes, damage and speed of
 * single weapons, colours and textures (a resource reload), recipes, tags and loot (a data reload, in singleplayer).
 */
public final class LiveApply {

    /** What only a restart changes. A path ending in ".*." stands for every entry of a map. */
    public static final List<String> RESTART = List.of("id", "enabled", "base_mod", "base_namespace", "base_prefix", "tier.left_out", "weapon", "conditions", "tier.only_items",
            "tier.exclude_items", "tier.ranged_tiered", "tier.material_type", "tier.base_tags", "tier.tab_insert_after",
            "recipe.smithing_table", "properties.durability", "properties.speed", "properties.attack_damage_bonus",
            "properties.harvest_level", "properties.fire_resistant", "properties.repair_item",
            "weapon_stats.*.durability");

    /** How an apply went. */
    public record Result(boolean applied, List<String> restart, @Nullable String problem) {
    }

    private LiveApply() {
    }

    /** The definition as the loader reads it, with every default filled in (so "missing" equals "default"). */
    @Nullable
    private static JsonObject normalized(Kind kind, @Nullable JsonObject json) {
        if (json == null) {
            return null;
        }
        TierDefinition def = TierValidator.parse(DefinitionFiles.GSON.toJson(json), "apply", kind.standalone()).definition();
        return def == null ? null : normalized(def);
    }

    private static JsonObject normalized(TierDefinition def) {
        JsonObject tree = DefinitionFiles.GSON.toJsonTree(def).getAsJsonObject();
        // Caches of the classes, not options of the file.
        if (tree.has("properties")) {
            tree.getAsJsonObject("properties").remove("parsedColor");
        }
        if (tree.has("tier")) {
            tree.getAsJsonObject("tier").remove("heavyName");
            tree.getAsJsonObject("tier").remove("doubleName");
        }
        return tree;
    }

    /** The options that changed between two versions and need a restart ("properties.durability"...). */
    public static List<String> restartChanges(Kind kind, @Nullable JsonObject before, JsonObject after) {
        List<String> out = new ArrayList<>();
        JsonObject a = normalized(kind, before);
        JsonObject b = normalized(kind, after);
        if (a == null || b == null) {
            out.add("id");
            return out;
        }
        for (String path : RESTART) {
            if (path.contains(".*.")) {
                String map = path.substring(0, path.indexOf(".*."));
                String leaf = path.substring(path.indexOf(".*.") + 3);
                java.util.Set<String> keys = new java.util.LinkedHashSet<>();
                keys.addAll(keysOf(a, map));
                keys.addAll(keysOf(b, map));
                for (String key : keys) {
                    if (!same(DefinitionFiles.get(a, map + "." + key + "." + leaf), DefinitionFiles.get(b, map + "." + key + "." + leaf))) {
                        out.add(map + "." + key + "." + leaf);
                    }
                }
            } else if (!same(DefinitionFiles.get(a, path), DefinitionFiles.get(b, path))) {
                out.add(path);
            }
        }
        return out;
    }

    /** Whether anything a live apply would change differs between what the game uses and the file. */
    public static boolean differsFromLive(Kind kind, JsonObject json) {
        TierDefinition live = live(json);
        if (live == null) {
            return false;
        }
        JsonObject a = normalized(live);
        JsonObject b = normalized(kind, json);
        if (b == null) {
            return false;
        }
        for (String path : RESTART) {
            if (!path.contains("*")) {
                DefinitionFiles.set(a, path, null);
                DefinitionFiles.set(b, path, null);
            }
        }
        return !a.equals(b);
    }

    private static List<String> keysOf(JsonObject root, String path) {
        JsonElement map = DefinitionFiles.get(root, path);
        return map != null && map.isJsonObject() ? new ArrayList<>(map.getAsJsonObject().keySet()) : List.of();
    }

    private static boolean same(@Nullable JsonElement a, @Nullable JsonElement b) {
        return a == null ? b == null || b.isJsonNull() : a.equals(b);
    }

    /** The definition the registered items read, for a file's id; null when no item of it was registered. */
    @Nullable
    public static TierDefinition live(JsonObject json) {
        String id = DefinitionFiles.string(json, "id");
        TieredItems.TierEntry entry = TieredItems.getTierEntries().get(id);
        return entry == null ? null : entry.definition();
    }

    /**
     * Copies everything that does not need a restart from the file onto the definition the items read, and reloads
     * what was built from it (resources always; the data in singleplayer). Returns what still needs a restart.
     */
    public static Result apply(Kind kind, JsonObject json, @Nullable JsonObject startup) {
        TierDefinition live = live(json);
        if (live == null) {
            return new Result(false, List.of("id"), "not_loaded");
        }
        TierDefinition next = TierValidator.parse(DefinitionFiles.GSON.toJson(json), DefinitionFiles.string(json, "id"),
                kind.standalone()).definition();
        if (next == null) {
            return new Result(false, List.of(), "invalid");
        }
        net.jaams.weaponry_ex.data.HotFields.copy(next, live);
        live.changed();
        TierItemHooks.changed();
        reload();
        return new Result(true, restartChanges(kind, startup, json), null);
    }

    /** Builds the generated resource pack again (models, colours, names) and, in singleplayer, the data pack. */
    private static void reload() {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        net.minecraft.client.server.IntegratedServer server = minecraft.getSingleplayerServer();
        if (server != null) {
            server.execute(() -> {
                var packs = server.getPackRepository();
                packs.reload();
                server.reloadResources(packs.getSelectedIds()).exceptionally(error -> {
                    JaamsWeaponryExMod.LOGGER.warn("Could not reload the data after applying a definition", error);
                    return null;
                });
            });
        }
        minecraft.reloadResourcePacks();
    }

    /** The names of the options a restart is needed for, for the status ("durability, rarity"). */
    public static String describe(List<String> paths) {
        List<String> names = new ArrayList<>();
        for (String path : paths) {
            String leaf = path.substring(path.lastIndexOf('.') + 1).replace('_', ' ');
            if (!names.contains(leaf)) {
                names.add(leaf);
            }
        }
        return String.join(", ", names);
    }
}
