package net.jaams.weaponry_ex.data;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;

import net.minecraft.world.item.Rarity;

public class TierProperties {

    public String color = "#FFFFFF";

    /** The colour of the handles (layer 1 of every weapon); none keeps them as they are drawn. */
    public String handle_color;

    /** Whether the weapons can be dyed at a crafting table, as the gauntlets of Jaam's Weaponry. */
    public boolean dyeable = true;

    /** What a dye colours: {@code material} (layer 0) or {@code handle} (layer 1). */
    public String dye_layer = "material";

    /** The enchantment glint: {@code default} (when enchanted), {@code always} or {@code never}. */
    public String glint = "default";

    /** What glows in the dark: {@code none}, {@code material}, {@code handle} or {@code both}. */
    public String emissive = "none";

    /** The colour of the Epic Fight trail; none uses the colour of the weapon. */
    public String trail_color;

    /**
     * A palette in place of the plain colour on the default material texture: two to six colours from the darkest to the
     * lightest, each shade of the texture taking the colour at its place, as the trims of armour do
     * ({@code ["#2A1240", "#6B3FA0", "#B48CE8", "#F0E2FF"]}).
     */
    public java.util.List<String> palette;

    /** The same for the default handle texture. */
    public java.util.List<String> handle_palette;

    /** The colour of the name ("#FFAA00"), in place of the colour of its rarity. */
    public String name_color;

    /** How the name is written: "bold", "italic", "underline", several with commas, or nothing. */
    public String name_style;

    /** A tier of the base mod: its weapons keep their own textures (no colour, palette or textures of this mod). */
    public boolean original_look = true;

    public int durability = 1461;

    public float speed = 8.0F;

    public float attack_damage_bonus = 0.0F;

    public int harvest_level = 3;

    public int enchantability = 14;

    public boolean fire_resistant = false;

    public String repair_item;

    public String rarity = "common";

    private transient int parsedColor = Integer.MIN_VALUE;

    /** The rarity is read on every tooltip: an unknown one is reported once. */
    private transient boolean rarityWarned;

    /** Forgets the colour read, after "color" was changed while the game runs. */
    public void resetColor() {
        parsedColor = Integer.MIN_VALUE;
    }

    public int getColor() {
        if (parsedColor == Integer.MIN_VALUE) {
            parsedColor = parseColor();
        }
        return parsedColor;
    }

    private int parseColor() {
        return parseColor(color);
    }

    public static int parseColor(String value) {
        String c = value == null ? "#FFFFFF" : value.trim();
        if (c.isEmpty()) {
            c = "#FFFFFF";
        }
        c = c.startsWith("0x") || c.startsWith("0X") ? c.substring(2) : c;
        c = c.startsWith("#") ? c.substring(1) : c;
        if (c.length() == 6 || c.length() == 8) {
            try {
                int rgb = (int) Long.parseLong(c, 16);
                return 0xFF000000 | (rgb & 0xFFFFFF);
            } catch (NumberFormatException ignored) {
            }
        }
        return 0xFFFFFFFF;
    }

    public boolean hasRepairItem() {
        return repair_item != null && !repair_item.trim().isEmpty();
    }

    public Rarity getRarity() {
        if (rarity == null || rarity.trim().isEmpty()) {
            return Rarity.COMMON;
        }
        String value = rarity.trim().toLowerCase(java.util.Locale.ROOT);
        int colon = value.indexOf(':');
        if (colon >= 0) {
            value = value.substring(colon + 1).trim();
        }
        try {
            return Rarity.valueOf(value.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            if (rarityWarned) {
                return Rarity.COMMON;
            }
            rarityWarned = true;
            JaamsWeaponryExMod.LOGGER.warn("Unknown rarity '{}', expected one of {}. "
                    + "Falling back to 'common'.", rarity,
                    java.util.Arrays.toString(Rarity.values()));
            return Rarity.COMMON;
        }
    }
}
