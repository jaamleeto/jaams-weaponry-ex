package net.jaams.weaponry_ex.registry;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.loader.TierLoader;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The order of Jaam's Weaponry's creative tab, as the Tab Editor saved it ("tab_layout.json" in this mod's config
 * folder). Each item is written as its id (with its NBT when it has one, as the enchanted books). The tab shows those
 * items in that order; anything the file does not name (a tier added later) stays right after the item it followed.
 * The creative tab is the player's own screen: each game uses its own file.
 */
public final class TabLayout {

    /** Jaam's Weaponry's tab. */
    public static final ResourceLocation TAB = ResourceLocation.fromNamespaceAndPath("jaams_weaponry", "weaponry");
    public static final String FILE = "jaams/weaponry_ex/tab_layout.json";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    @Nullable
    private static volatile List<String> order;

    private TabLayout() {
    }

    public static Path file() {
        return TierLoader.configCandidates(FILE).get(0);
    }

    /** The saved order (empty: the tab as the mods make it). */
    public static List<String> order() {
        List<String> read = order;
        if (read == null) {
            read = new ArrayList<>();
            try {
                Path path = file();
                if (Files.isRegularFile(path)) {
                    JsonObject json = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
                    if (json.has("order") && json.get("order").isJsonArray()) {
                        for (JsonElement entry : json.getAsJsonArray("order")) {
                            if (entry.isJsonPrimitive() && !entry.getAsString().isBlank()) {
                                read.add(entry.getAsString().trim());
                            }
                        }
                    }
                }
            } catch (Exception e) {
                JaamsWeaponryExMod.LOGGER.warn("Could not read the creative tab order ({})", FILE, e);
            }
            order = read;
        }
        return read;
    }

    /** Saves an order (empty: the file is removed, the tab is as the mods make it). */
    public static void save(List<String> keys) throws java.io.IOException {
        Path path = file();
        if (keys.isEmpty()) {
            Files.deleteIfExists(path);
        } else {
            Files.createDirectories(path.getParent());
            JsonObject json = new JsonObject();
            JsonArray array = new JsonArray();
            keys.forEach(array::add);
            json.add("order", array);
            Files.writeString(path, GSON.toJson(json), StandardCharsets.UTF_8);
        }
        order = List.copyOf(keys);
    }

    /** How the order names a stack: its id, and its NBT when it has one. */
    public static String key(ItemStack stack) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        String name = id == null ? "minecraft:air" : id.toString();
        return stack.hasTag() ? name + stack.getTag() : name;
    }

    /**
     * The stacks in the saved order: the ones it names in its order, each followed by the ones it does not name that
     * came right after it; the ones before every named one stay first.
     */
    public static <T> List<T> apply(List<T> stacks, java.util.function.Function<T, String> keyOf, List<String> layout) {
        if (layout.isEmpty() || stacks.isEmpty()) {
            return stacks;
        }
        Map<String, Integer> rank = new HashMap<>();
        for (int i = 0; i < layout.size(); i++) {
            rank.putIfAbsent(layout.get(i), i);
        }
        List<T> lead = new ArrayList<>();
        // Named stacks by rank, each with the unnamed ones that follow it.
        Map<Integer, List<T>> groups = new java.util.TreeMap<>();
        Integer current = null;
        for (T stack : stacks) {
            Integer at = rank.get(keyOf.apply(stack));
            if (at != null && !groups.containsKey(at)) {
                current = at;
                List<T> group = new ArrayList<>();
                group.add(stack);
                groups.put(at, group);
            } else if (current == null) {
                lead.add(stack);
            } else {
                groups.get(current).add(stack);
            }
        }
        List<T> out = new ArrayList<>(lead);
        groups.values().forEach(out::addAll);
        return out;
    }

    /** The same with stacks keyed as {@link #key} does. */
    public static List<ItemStack> apply(List<ItemStack> stacks, List<String> layout) {
        return apply(stacks, TabLayout::key, layout);
    }

    /** Unused keys kept apart from the list (for messages): the keys of the stacks, in order. */
    public static List<String> keys(List<ItemStack> stacks) {
        List<String> out = new ArrayList<>();
        Map<String, Boolean> seen = new LinkedHashMap<>();
        for (ItemStack stack : stacks) {
            String key = key(stack);
            if (seen.putIfAbsent(key, true) == null) {
                out.add(key);
            }
        }
        return out;
    }
}
