package net.jaams.weaponry_ex.screen.data;

import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import com.google.gson.JsonObject;

import net.jaams.weaponry_ex.screen.ItemColor;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles.Kind;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.Tiers;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.common.TierSortingRegistry;

/**
 * "New from an item": a whole definition from the material picked (an ingot, a gem). Its id and name from the item's,
 * its colour and palette from its texture, it repairs and crafts the weapons, and its numbers come from the tier of the
 * game or of a mod whose tools repair with that item (iron from an iron ingot, a mod's tier from its ingot); for an item
 * no tier uses, numbers between iron and diamond (netherite's for an item that does not burn). What is left is to look
 * it over.
 */
@OnlyIn(Dist.CLIENT)
public final class TierWizard {

    private static final List<String> SUFFIXES = List.of("_ingot", "_gem", "_crystal", "_shard", "_nugget", "_scrap",
            "_dust", "_plate", "_block");

    /** What the wizard found for an item, shown before it is made. */
    public record Guess(String id, String name, @Nullable String color, @Nullable List<String> palette,
            @Nullable Tier tier, boolean gem) {
    }

    private TierWizard() {
    }

    public static Guess guess(Item item) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
        String path = key.getPath();
        String stem = path.startsWith("raw_") ? path.substring(4) : path;
        for (String suffix : SUFFIXES) {
            if (stem.endsWith(suffix) && stem.length() > suffix.length()) {
                stem = stem.substring(0, stem.length() - suffix.length());
                break;
            }
        }
        stem = stem.replaceAll("[^a-z0-9_]", "_");
        ItemStack stack = new ItemStack(item);
        boolean gem = path.contains("gem") || path.contains("crystal") || path.contains("shard") || path.equals("diamond")
                || path.equals("emerald") || path.contains("quartz") || path.contains("amethyst");
        return new Guess(stem, words(stem), ItemColor.of(stack), ItemColor.palette(stack, 4), tierRepairedBy(stack), gem);
    }

    /** The tier (of the game or a mod) whose tools repair with the item; null when none does. */
    @Nullable
    public static Tier tierRepairedBy(ItemStack stack) {
        for (Tier tier : TierSortingRegistry.getSortedTiers()) {
            try {
                if (tier.getRepairIngredient() != null && tier.getRepairIngredient().test(stack)) {
                    return tier;
                }
            } catch (RuntimeException e) {
                // A mod's ingredient that cannot be read yet: not this one.
            }
        }
        return null;
    }

    /** The definition the wizard makes, under {@code id} (free) and the guessed name. */
    public static JsonObject make(Kind kind, Item item, Guess guess, String id) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
        JsonObject json = DefinitionFiles.create(kind, id, guess.name(), kind == Kind.ITEM ? "longsword" : null);
        JsonObject properties = DefinitionFiles.object(json, "properties");
        if (guess.color() != null) {
            properties.addProperty("color", guess.color());
        }
        properties.addProperty("repair_item", key.toString());
        Tier tier = guess.tier();
        ItemStack stack = new ItemStack(item);
        if (tier != null) {
            properties.addProperty("durability", tier.getUses());
            properties.addProperty("speed", tier.getSpeed());
            properties.addProperty("attack_damage_bonus", tier.getAttackDamageBonus());
            properties.addProperty("harvest_level", Math.max(0, tier.getLevel()));
            properties.addProperty("enchantability", tier.getEnchantmentValue());
        } else if (item.isFireResistant()) {
            numbers(properties, Tiers.NETHERITE, Tiers.NETHERITE, 0.0F);
        } else {
            numbers(properties, Tiers.IRON, Tiers.DIAMOND, 0.5F);
        }
        properties.addProperty("fire_resistant", item.isFireResistant());
        properties.addProperty("rarity", stack.getRarity().name().toLowerCase(Locale.ROOT));
        JsonObject recipe = DefinitionFiles.object(json, "recipe");
        recipe.addProperty("recipe_type", "normal");
        recipe.addProperty("base_material", key.toString());
        if (kind == Kind.TIER) {
            DefinitionFiles.object(json, "tier").addProperty("material_type", guess.gem() ? "gem" : "ingot");
        }
        return json;
    }

    private static void numbers(JsonObject properties, Tiers low, Tiers high, float t) {
        properties.addProperty("durability", Math.round(low.getUses() + (high.getUses() - low.getUses()) * t));
        properties.addProperty("speed", round(low.getSpeed() + (high.getSpeed() - low.getSpeed()) * t));
        properties.addProperty("attack_damage_bonus",
                round(low.getAttackDamageBonus() + (high.getAttackDamageBonus() - low.getAttackDamageBonus()) * t));
        properties.addProperty("harvest_level", t >= 0.5F ? high.getLevel() : low.getLevel());
        properties.addProperty("enchantability",
                Math.round(low.getEnchantmentValue() + (high.getEnchantmentValue() - low.getEnchantmentValue()) * t));
    }

    private static float round(float value) {
        return Math.round(value * 2.0F) / 2.0F;
    }

    /** "rose_gold" as "Rose Gold". */
    public static String words(String id) {
        StringBuilder out = new StringBuilder();
        for (String part : id.split("_")) {
            if (part.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.length() == 0 ? id : out.toString();
    }
}
