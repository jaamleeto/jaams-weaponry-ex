package net.jaams.weaponry_ex.registry;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.loader.TierLoader;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

/**
 * The tiers of Jaam's Weaponry and of its addons (see {@link #NAMESPACES}) made by this mod. When a definition of this
 * mod is one of those tiers ({@code "base_mod": true}), the mod it is from does not register its weapons (see
 * {@code DeferredRegisterMixin}): this mod registers its own under the same ids ("jaams_weaponry:diamond_katana"), so
 * worlds, recipes, tags, textures, the mod's data (Epic Fight capabilities...) and its code keep working, and the items
 * read the definition as any other tier: numbers, effects, looks, names.
 */
public final class BaseTiers {

    /** The mods whose tiers can be taken over: Jaam's Weaponry and its addons. */
    public static final Set<String> NAMESPACES = Set.of(JaamsWeaponryExMod.BASE_NAMESPACE, "jaams_weaponry_cc",
            "jaams_weaponry_ma");

    /** Every item those mods register or meant to (seen while they do, before any item is made). */
    private static final Set<ResourceLocation> REGISTERED = ConcurrentHashMap.newKeySet();
    /** The items made for their ids, and what they are. */
    private static final Map<Item, TieredItems.ItemOwner> OWNERS = new ConcurrentHashMap<>();
    /** Their weapons not registered at all (their tier leaves them out with "left_out": "remove"). */
    private static final Set<ResourceLocation> REMOVED = ConcurrentHashMap.newKeySet();

    private BaseTiers() {
    }

    public static boolean handles(String namespace) {
        return NAMESPACES.contains(namespace);
    }

    /**
     * Called for every item those mods register. Whether this mod takes it over: a weapon of a tier a definition of this
     * mod is. Then that mod does not register it; this mod does (or not at all, when its tier removes it).
     */
    public static boolean take(String namespace, String name) {
        ResourceLocation id = new ResourceLocation(namespace, name);
        REGISTERED.add(id);
        Match match = match(namespace, name);
        if (match == null) {
            return false;
        }
        if ("remove".equalsIgnoreCase(String.valueOf(match.def().tier.left_out).trim()) && hidden(match.def(), match.spec())) {
            REMOVED.add(id);
        }
        return true;
    }

    public static boolean registeredByBase(ResourceLocation id) {
        return REGISTERED.contains(id);
    }

    /** Whether the mod a tier is from registers this weapon of it itself. */
    public static boolean registeredByBase(TierDefinition def, String registryName) {
        return REGISTERED.contains(def.baseId(registryName));
    }

    /** Whether the mod a tier is from registered any item of it (it may need another mod it does not have). */
    public static boolean anyRegistered(TierDefinition def) {
        for (WeaponSpec spec : WeaponSpec.WEAPONS) {
            if (REGISTERED.contains(def.baseId(spec.registryName()))) {
                return true;
            }
        }
        return false;
    }

    /** An item this mod kept from being registered. */
    public static boolean removed(ResourceLocation id) {
        return REMOVED.contains(id);
    }

    public static boolean removed(TierDefinition def, String registryName) {
        return REMOVED.contains(def.baseId(registryName));
    }

    /** Whether an item is left out by its tier: hidden or removed. */
    public static boolean leftOut(ResourceLocation id) {
        if (REMOVED.contains(id)) {
            return true;
        }
        Match match = REGISTERED.contains(id) ? match(id.getNamespace(), id.getPath()) : null;
        return match != null && hidden(match.def(), match.spec());
    }

    /** Every item left out (hidden ones only: removed ones do not exist). */
    public static Set<ResourceLocation> hiddenIds() {
        Set<ResourceLocation> out = new java.util.LinkedHashSet<>();
        for (ResourceLocation id : REGISTERED) {
            if (!REMOVED.contains(id) && leftOut(id)) {
                out.add(id);
            }
        }
        return out;
    }

    @Nullable
    public static TieredItems.ItemOwner owner(Item item) {
        return OWNERS.get(item);
    }

    /** The definition and weapon an id is, when a definition of this mod takes that tier over. */
    public record Match(TierDefinition def, WeaponSpec spec) {
    }

    @Nullable
    public static Match match(String namespace, String name) {
        for (TierDefinition def : TierLoader.load().tiers()) {
            if (!def.base_mod || !def.enabled || def.id == null || !def.baseNamespace().equals(namespace)) {
                continue;
            }
            String prefix = def.basePrefix() + "_";
            if (!name.startsWith(prefix)) {
                continue;
            }
            String weapon = name.substring(prefix.length());
            for (WeaponSpec spec : WeaponSpec.WEAPONS) {
                if (!spec.unique() && !spec.name().endsWith("_bladed") && spec.registryName().equals(weapon)) {
                    return new Match(def, spec);
                }
            }
        }
        return null;
    }

    /** Whether a weapon is left out by its definition (it still exists, hidden: no recipe, not in the tab). */
    public static boolean hidden(TierDefinition def, WeaponSpec spec) {
        return def.base_mod && !def.weapons().contains(spec);
    }

    /** The weapons the base mod and its addons repair with the tier's double or heavy material. */
    private static final Set<String> DOUBLE_REPAIR = Set.of("katana", "butterfly_sword", "hook_sword", "scythe", "twinblade",
            "saw_cleaver", "saw_cleaver_unfolded", "battle_axe", "longsword", "zweihander", "greatsword", "broadsword", "hammer");
    private static final Set<String> HEAVY_REPAIR = Set.of("buster_sword", "greathammer");

    /** "double" or "heavy": that material item of a tier in the mod it is from ("jaams_weaponry:double_gold_ingot"). */
    @Nullable
    public static ResourceLocation materialItem(TierDefinition def, String density) {
        String word = switch (def.id) {
            case "wooden" -> "compressed_wood";
            case "stone" -> "compressed_stone";
            case "golden" -> "gold";
            default -> def.id;
        };
        for (String name : new String[] { density + "_" + word, density + "_" + word + "_ingot", density + "_" + def.id,
                density + "_" + def.id + "_ingot" }) {
            ResourceLocation id = new ResourceLocation(def.baseNamespace(), name);
            if (REGISTERED.contains(id)) {
                return id;
            }
        }
        return null;
    }

    /** What a weapon of the tier is repaired with in the mod it is from: its double or heavy material, if it has one. */
    @Nullable
    public static ResourceLocation repairMaterial(TierDefinition def, WeaponSpec spec) {
        String weapon = spec.registryName();
        return HEAVY_REPAIR.contains(weapon) ? materialItem(def, "heavy")
                : DOUBLE_REPAIR.contains(weapon) ? materialItem(def, "double") : null;
    }

    /** An item this mod made for one of those mods' ids. */
    public static void own(Item item, TieredItems.ItemOwner owner) {
        OWNERS.put(item, owner);
    }
}
