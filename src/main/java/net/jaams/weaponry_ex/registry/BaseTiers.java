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

    /**
     * Every item those mods register (seen while they do, before any item is made): the names of a register count once
     * the register is put on the mod's bus (a register never put there makes nothing).
     */
    private static final Set<ResourceLocation> REGISTERED = ConcurrentHashMap.newKeySet();
    /** The names of the registers not put on a bus yet, by register. */
    private static final Map<Object, Set<ResourceLocation>> PENDING = java.util.Collections.synchronizedMap(
            new java.util.IdentityHashMap<>());
    private static final Set<Object> ATTACHED = java.util.Collections.newSetFromMap(
            java.util.Collections.synchronizedMap(new java.util.IdentityHashMap<>()));
    /** Whether the mixin that takes their weapons over runs (false: this mod was built without its mixins). */
    private static volatile boolean active;
    /** The items made for their ids, and what they are. */
    private static final Map<Item, TieredItems.ItemOwner> OWNERS = new ConcurrentHashMap<>();
    /** Their weapons not registered at all (their tier leaves them out with "left_out": "remove"). */
    private static final Set<ResourceLocation> REMOVED = ConcurrentHashMap.newKeySet();
    /** Their tiers this mod registers although that mod would not (copper without Copper Age Backport), by id. */
    private static final Set<String> FORCED = ConcurrentHashMap.newKeySet();

    private BaseTiers() {
    }

    public static boolean handles(String namespace) {
        return NAMESPACES.contains(namespace);
    }

    /**
     * Called for every item those mods register. Whether this mod takes it over: a weapon of a tier a definition of this
     * mod is. Then that mod does not register it; this mod does (or not at all, when its tier removes it).
     */
    public static boolean take(Object register, String namespace, String name) {
        active = true;
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(namespace, name);
        synchronized (ATTACHED) {
            if (ATTACHED.contains(register)) {
                REGISTERED.add(id);
            } else {
                PENDING.computeIfAbsent(register, r -> ConcurrentHashMap.newKeySet()).add(id);
            }
        }
        // A tier turned off (its file says "enabled": false, or its conditions are not met): its weapons and its
        // double and heavy materials are not registered at all, by that mod or by this one.
        TierDefinition off = turnedOff(namespace, name);
        if (off != null) {
            if (!removesWhenOff(off)) {
                // Hidden: that mod registers it (old worlds and its own code keep it), but nothing shows it.
                return false;
            }
            REMOVED.add(id);
            return true;
        }
        Match match = match(namespace, name);
        if (match == null) {
            return false;
        }
        if ("remove".equalsIgnoreCase(String.valueOf(match.def().tier.left_out).trim()) && hidden(match.def(), match.spec())) {
            REMOVED.add(id);
        }
        return true;
    }

    /** A register of those mods put on its bus: what it was given is made. */
    public static void attached(Object register) {
        active = true;
        synchronized (ATTACHED) {
            ATTACHED.add(register);
            Set<ResourceLocation> names = PENDING.remove(register);
            if (names != null) {
                REGISTERED.addAll(names);
            }
        }
    }

    /** Whether a register of those mods is on a bus already. */
    public static boolean alreadyAttached(Object register) {
        synchronized (ATTACHED) {
            return ATTACHED.contains(register);
        }
    }

    /** Whether the weapons of those mods are taken over (the mixin runs). */
    public static boolean active() {
        return active;
    }

    /**
     * Whether a definition's items can be made: one of this mod always; a tier of the base mod or of an addon only when
     * the takeover runs and that mod made the tier (it may need another mod: Rosegold, Caves and Depths...).
     */
    public static boolean usable(TierDefinition def) {
        return !def.base_mod || active && anyRegistered(def);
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
        if (REGISTERED.contains(id) && turnedOff(id.getNamespace(), id.getPath()) != null) {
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
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(def.baseNamespace(), name);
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

    // --------------------------------------------------------------------------------------------
    // Tiers turned off, and tiers registered without the mod their mod waits for
    // --------------------------------------------------------------------------------------------

    /** The tiers of those mods that are turned off: "enabled": false, or their conditions not met. */
    public static java.util.List<TierDefinition> turnedOff() {
        java.util.List<TierDefinition> out = new java.util.ArrayList<>(TierLoader.load().blocked());
        for (TierDefinition def : TierLoader.load().tiers()) {
            if (def.base_mod && !def.standalone && !def.enabled) {
                out.add(def);
            }
        }
        return out;
    }

    /** The turned off tier an item of those mods belongs to (a weapon or its double / heavy material), or null. */
    @Nullable
    public static TierDefinition turnedOff(String namespace, String name) {
        for (TierDefinition def : turnedOff()) {
            if (belongsTo(def, namespace, name)) {
                return def;
            }
        }
        return null;
    }

    /** Whether an item of those mods is a weapon of the tier, or its double or heavy material. */
    public static boolean belongsTo(TierDefinition def, String namespace, String name) {
        if (def.id == null || !def.baseNamespace().equals(namespace)) {
            return false;
        }
        String prefix = def.basePrefix() + "_";
        if (name.startsWith(prefix)) {
            String weapon = name.substring(prefix.length());
            for (WeaponSpec spec : WeaponSpec.WEAPONS) {
                if (!spec.unique() && (weapon.equals(spec.registryName()) || weapon.equals(spec.registryName() + "_reverse"))) {
                    return true;
                }
            }
        }
        return materialNames(def).contains(name);
    }

    /** "remove" when a turned off tier's items are not registered at all; otherwise they exist hidden. */
    private static boolean removesWhenOff(TierDefinition def) {
        return "remove".equalsIgnoreCase(String.valueOf(def.tier.left_out).trim());
    }

    /** The names the double and heavy materials of a tier can have in the mod it is from. */
    private static Set<String> materialNames(TierDefinition def) {
        String word = switch (def.id) {
            case "wooden" -> "compressed_wood";
            case "stone" -> "compressed_stone";
            case "golden" -> "gold";
            default -> def.id;
        };
        Set<String> out = new java.util.HashSet<>();
        for (String density : new String[] { "double", "heavy" }) {
            for (String stem : new String[] { word, def.id, def.basePrefix() }) {
                out.add(density + "_" + stem);
                out.add(density + "_" + stem + "_ingot");
            }
        }
        return out;
    }

    /** Whether this mod registers a tier its mod would not (it waits for a mod that is not installed). */
    public static boolean forced(TierDefinition def) {
        return def != null && def.id != null && FORCED.contains(def.id);
    }

    /**
     * Called once every mod is constructed, before anything is registered. A tier of those mods whose definition is
     * on and whose conditions hold, but that its mod did not register (Jaam's Weaponry registers copper only with Copper
     * Age Backport): the mod's register of that tier ("CopperItems") is loaded and put on that mod's bus here, so the
     * tier exists with everything it has (weapons, materials, attachments), and this mod makes its weapons as it does for
     * the others.
     */
    public static void registerWithoutTheirConditions(net.minecraftforge.eventbus.api.IEventBus fallback) {
        for (TierDefinition def : TierLoader.load().tiers()) {
            if (!def.base_mod || def.standalone || !def.enabled || def.id == null || anyRegistered(def)
                    || !net.minecraftforge.fml.ModList.get().isLoaded(def.baseNamespace())) {
                continue;
            }
            // On, with nothing it needs missing, and its mod did not register it (this mod is built after that mod, so
            // that mod is done): it is registered here, whatever the mod waited for ("base_requires" only tells
            // which). A tier with no required mods is always there.
            loadRegisterOf(def);
            Object register = pendingRegisterOf(def);
            if (register == null) {
                JaamsWeaponryExMod.LOGGER.warn("The tier '{}' of '{}' can not be registered without the mods it waits for: no "
                        + "register of it was found", def.id, def.baseNamespace());
                continue;
            }
            net.minecraftforge.eventbus.api.IEventBus bus = net.minecraftforge.fml.ModList.get()
                    .getModContainerById(def.baseNamespace())
                    .filter(container -> container instanceof net.minecraftforge.fml.javafmlmod.FMLModContainer)
                    .map(container -> ((net.minecraftforge.fml.javafmlmod.FMLModContainer) container).getEventBus())
                    .orElse(fallback);
            try {
                ((net.minecraftforge.registries.DeferredRegister<?>) register).register(bus);
                FORCED.add(def.id);
                JaamsWeaponryExMod.LOGGER.info("The tier '{}' of '{}' is registered by Jaam's Weaponry: Extended without the "
                        + "mods its mod waits for", def.id, def.baseNamespace());
            } catch (RuntimeException e) {
                JaamsWeaponryExMod.LOGGER.error("Could not register the tier '{}' of '{}'", def.id, def.baseNamespace(), e);
            }
        }
    }

    /** Loads the class of a tier's register ("net.jaams.weaponry.registry.CopperItems"), so it gives its names. */
    private static void loadRegisterOf(TierDefinition def) {
        String root = net.minecraftforge.fml.ModList.get().getModContainerById(def.baseNamespace())
                .map(container -> container.getMod() == null ? null : container.getMod().getClass().getPackageName())
                .orElse(null);
        if (root == null) {
            return;
        }
        Set<String> names = new java.util.LinkedHashSet<>();
        names.add(camel(def.id));
        names.add(camel(def.basePrefix()));
        for (String name : names) {
            try {
                Class.forName(root + ".registry." + name + "Items", true, BaseTiers.class.getClassLoader());
                return;
            } catch (ClassNotFoundException e) {
                // Another name.
            } catch (Throwable e) {
                JaamsWeaponryExMod.LOGGER.warn("The register of the tier '{}' could not be loaded", def.id, e);
                return;
            }
        }
    }

    private static String camel(String id) {
        StringBuilder out = new StringBuilder();
        for (String part : id.split("_")) {
            if (!part.isEmpty()) {
                out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        return out.toString();
    }

    /** The register not put on a bus that was given a weapon of the tier. */
    @Nullable
    private static Object pendingRegisterOf(TierDefinition def) {
        synchronized (ATTACHED) {
            for (Map.Entry<Object, Set<ResourceLocation>> entry : PENDING.entrySet()) {
                for (WeaponSpec spec : WeaponSpec.WEAPONS) {
                    if (entry.getValue().contains(def.baseId(spec.registryName()))) {
                        return entry.getKey();
                    }
                }
            }
        }
        return null;
    }
}
