package net.jaams.weaponry_ex.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import net.minecraft.world.item.Rarity;

public class TierDefinition {

    /** Ids a definition can not have: they are folders or files of the mod's own. */
    public static final java.util.Set<String> RESERVED_IDS = java.util.Set.of("base", "presets", "preview");

    public String id;

    public String display_name;

    public transient boolean standalone;

    public transient String sourceWeapon;

    public String weapon;

    public Map<String, String> translations = new LinkedHashMap<>();

    public TooltipSection tooltip = new TooltipSection();

    public Map<String, Map<String, String>> tooltip_translations = new LinkedHashMap<>();

    public Map<String, Map<String, String>> name_overrides = new LinkedHashMap<>();

    public List<WeaponSpec> weapons() {
        List<WeaponSpec> selected = new ArrayList<>();
        if (standalone) {
            return pinSingleWeapon(selected);
        }
        boolean restricted = !tier.only_items.isEmpty() && !ItemFilters.isWildcarded(tier.only_items);
        String ranged = getRangedTiered();
        for (WeaponSpec spec : WeaponSpec.WEAPONS) {
            if (spec.itemOnly()) {
                continue;
            }
            if (restricted) {
                if (!ItemFilters.matchesName(tier.only_items, spec.name())) {
                    continue;
                }
            } else if (WeaponSpec.RANGED_WEAPONS.contains(spec.name()) && !ranged.equals(spec.name())) {
                continue;
            }
            if (ItemFilters.matchesName(tier.exclude_items, spec.name())) {
                continue;
            }
            selected.add(spec);
        }
        return selected;
    }

    public boolean hasMaterials() {
        return !standalone && !base_mod;
    }

    /**
     * Whether this is one of Jaam's Weaponry's own tiers ("diamond", "iron"...): its weapons keep their ids and the base
     * mod's textures, recipes and names until they are changed here; this mod makes the items with its logic.
     */
    public boolean base_mod = false;

    /**
     * With {@code base_mod}: the mod whose tier this is, Jaam's Weaponry or one of its addons ("jaams_weaponry_cc",
     * "jaams_weaponry_ma"), and how its weapons are named there ("vintage" for "vintage_katana"; the id when empty).
     */
    public String base_namespace = "jaams_weaponry";

    public String base_prefix = "";

    public String baseNamespace() {
        return base_namespace == null || base_namespace.isBlank() ? "jaams_weaponry" : base_namespace.trim();
    }

    public String basePrefix() {
        return base_prefix == null || base_prefix.isBlank() ? id : base_prefix.trim();
    }

    /** The name a weapon of this tier has in the mod the tier is from ("vintage_katana"). */
    public String baseName(String registryName) {
        return basePrefix() + "_" + registryName;
    }

    public net.minecraft.resources.ResourceLocation baseId(String registryName) {
        return net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(baseNamespace(), baseName(registryName));
    }

    /** Whether the tier is from an addon of Jaam's Weaponry, not from the base mod. */
    public boolean fromAddon() {
        return base_mod && !"jaams_weaponry".equals(baseNamespace());
    }

    private List<WeaponSpec> pinSingleWeapon(List<WeaponSpec> selected) {
        WeaponSpec spec = sourceWeapon == null ? null : WeaponSpec.byName(sourceWeapon);
        if (spec == null || ItemFilters.matchesName(tier.exclude_items, spec.name())) {
            return selected;
        }
        selected.add(spec);
        return selected;
    }

    public void pinWeapon(WeaponSpec spec) {
        standalone = true;
        sourceWeapon = spec == null ? null : spec.name();
        if (spec != null) {
            tier.only_items = new ArrayList<>(List.of(spec.name()));
        }
    }

    public String overriddenName(WeaponSpec weapon, String code) {
        if (weapon == null || name_overrides == null || name_overrides.isEmpty()) {
            return null;
        }
        Map<String, String> names = name_overrides.get(weapon.registryName());
        if (names == null) {
            names = name_overrides.get(weapon.name());
        }
        if (names == null || names.isEmpty()) {
            return null;
        }
        String exact = names.get(code);
        if (exact != null && !exact.isBlank()) {
            return exact.trim();
        }
        String fallback = names.get("en_us");
        return fallback == null || fallback.isBlank() ? null : fallback.trim();
    }

    public Set<String> nameOverrideCodes(WeaponSpec weapon) {
        if (weapon == null || name_overrides == null) {
            return Set.of();
        }
        Set<String> codes = new LinkedHashSet<>();
        Map<String, String> names = name_overrides.get(weapon.registryName());
        if (names != null) {
            codes.addAll(names.keySet());
        }
        Map<String, String> alt = name_overrides.get(weapon.name());
        if (alt != null) {
            codes.addAll(alt.keySet());
        }
        return codes;
    }

    public String translatedName(String code) {
        if (code == null || translations == null || translations.isEmpty()) {
            return null;
        }
        String value = translations.get(code);
        if (value == null || value.isBlank()) {
            String normalized = code.toLowerCase(Locale.ROOT);
            value = normalized.equals(code) ? null : translations.get(normalized);
        }
        return value == null || value.isBlank() ? null : value.trim();
    }

    public String displayNameFor(String code) {
        String translated = translatedName(code);
        if (translated != null) {
            return translated;
        }
        return display_name == null || display_name.isBlank() ? id : display_name;
    }

    public TierProperties properties = new TierProperties();

    public TierRecipe recipe = new TierRecipe();

    public TierSection tier = new TierSection();

    public TagSection tags = new TagSection();

    /** Colours of the handles per weapon and textures used instead of the default ones. */
    public TextureSection textures = new TextureSection();

    /** Numbers of single weapons in place of the tier's ("*" for every weapon). */
    public Map<String, WeaponStats> weapon_stats = new LinkedHashMap<>();

    /** Attributes every weapon gives while held. */
    public List<AttributeEntry> attributes = new ArrayList<>();

    /** Effects when the holder kills with the weapon (the same effects as on a hit). */
    public OnHit on_kill = new OnHit();

    /** Effects on a critical hit, on top of those of every hit. */
    public OnHit on_crit = new OnHit();

    /** Effects the holder has while holding the weapon. */
    public List<HeldEffect> while_held = new ArrayList<>();

    /** Mobs that may spawn holding a weapon of the tier. */
    public List<SpawnRule> spawn = new ArrayList<>();

    /** Loot tables the weapons are added to. */
    public List<LootRule> loot = new ArrayList<>();

    /** Recipes of single weapons in place of the ones the recipe type makes. */
    public Map<String, WeaponRecipe> weapon_recipes = new LinkedHashMap<>();

    /** Sounds and particles: on a hit, a critical hit, a kill, when taken in hand and while held. */
    public TierFx fx = new TierFx();

    /** What a right click with the weapon does. */
    public UseAbility on_use = new UseAbility();

    private transient Map<String, TextureSection.Look> looks;
    private transient Map<String, WeaponStats> stats;

    /** How a weapon of this definition looks (see {@link TextureSection#look}); kept until {@link #changed()}. */
    public TextureSection.Look look(WeaponSpec weapon) {
        if (looks == null) {
            looks = new java.util.concurrent.ConcurrentHashMap<>();
        }
        return looks.computeIfAbsent(weapon.name(),
                name -> (textures == null ? new TextureSection() : textures).look(this, name));
    }

    /** The numbers of a weapon of its own: "*" and then the weapon's entry (fields left null keep the tier's). */
    public WeaponStats stats(WeaponSpec weapon) {
        if (stats == null) {
            stats = new java.util.concurrent.ConcurrentHashMap<>();
        }
        return stats.computeIfAbsent(weapon.name(), name -> {
            WeaponStats all = weapon_stats == null ? null : weapon_stats.get("*");
            WeaponStats own = weapon_stats == null ? null : weapon_stats.get(name);
            return (all == null ? new WeaponStats() : all).merge(own);
        });
    }

    /** Whether a weapon can be dyed: its own "dyeable", else the tier's. */
    public boolean dyeable(WeaponSpec weapon) {
        Boolean own = stats(weapon).dyeable;
        return own != null ? own : properties.dyeable;
    }

    /** Drops what was worked out from the fields, after they were changed while the game runs. */
    public void changed() {
        looks = null;
        stats = null;
        properties.resetColor();
    }

    public OnHit on_hit = new OnHit();

    public boolean enabled = true;

    public boolean example = false;

    public Rarity getRarity() {
        return properties.getRarity();
    }

    public int getColor() {
        return properties.getColor();
    }

    public TierRecipe.RecipeType getRecipeType() {
        return recipe.getRecipeType();
    }

    public TierSection.MaterialType getMaterialType() {
        return tier.getMaterialType();
    }

    public boolean hasBaseMaterial() {
        return recipe.hasBaseMaterial();
    }

    public boolean hasIngotMaterial() {
        return recipe.hasIngotMaterial();
    }

    public boolean hasBaseTier() {
        return tier.hasBaseTier();
    }

    public boolean hasSmithingTemplate() {
        return recipe.hasSmithingTemplate();
    }

    public String smithingTable() {
        return recipe.smithingTable();
    }

    public boolean hasCustomSmithingTable() {
        return recipe.hasCustomSmithingTable();
    }

    public boolean hasRepairItem() {
        return properties.hasRepairItem();
    }

    public String getRangedTiered() {
        return tier.getRangedTiered();
    }

    public String materialWord() {
        String source = hasIngotMaterial() ? recipe.ingot_material : recipe.base_material;
        if (source == null) {
            return id;
        }
        String value = source.trim();
        if (value.isEmpty() || value.startsWith("#")) {
            return id;
        }
        int colon = value.indexOf(':');
        if (colon >= 0) {
            value = value.substring(colon + 1);
        }
        value = value.trim().toLowerCase(Locale.ROOT);

        return value.isEmpty() || !value.matches("[a-z0-9_.-]+") ? id : value;
    }

    public boolean namedAfterMaterial() {
        return getMaterialType() != TierSection.MaterialType.INGOT;
    }

    public String stem() {
        return namedAfterMaterial() ? materialWord() : id;
    }

    public String heavyMaterialName() {
        String pinned = tier.pinnedHeavyName();
        return pinned != null ? pinned : getMaterialType().heavyItemName(stem());
    }

    public String doubleMaterialName() {
        String pinned = tier.pinnedDoubleName();
        return pinned != null ? pinned : getMaterialType().doubleItemName(stem());
    }

    public String naturalHeavyName() {
        return getMaterialType().heavyItemName(stem());
    }

    public String naturalDoubleName() {
        return getMaterialType().doubleItemName(stem());
    }

    public void pinMaterialNames(String heavy, String doubleItem) {
        tier.pinMaterialNames(heavy, doubleItem);
    }

    public boolean collisionFallback() {
        return tier.collisionFallback();
    }

    public Conditions conditions = new Conditions();

    /**
     * For one of Jaam's Weaponry's own tiers: the mods that mod registers it with (information shown in the editor).
     * This mod registers the tier without them whenever "conditions" hold.
     */
    public java.util.List<String> base_requires = new java.util.ArrayList<>();
}
