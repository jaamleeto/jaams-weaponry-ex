package net.jaams.weaponry_ex.data;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;

/**
 * The {@code textures} section of a definition: how its weapons and materials look beyond the tier's colour.
 *
 * <pre>
 * "textures": {
 *     "weapons": {
 *         "*":      { "handle_color": "#2B1D14" },                 every weapon
 *         "katana": { "icon": "custom:amethyst_katana" }          one weapon (on top of "*")
 *     },
 *     "heavy_material": "custom:heavy_amethyst",                  the two material items
 *     "double_material": "custom:double_amethyst"
 * }
 * </pre>
 *
 * See {@link WeaponTextures} for what a weapon takes. {@link #look} works out what a weapon ends up with, for the
 * models, the textures, the item colours and the editors' previews alike.
 */
public class TextureSection {

    /** The prefix of the textures of the config folder: {@code "custom:frost_katana"}. */
    public static final String CUSTOM_PREFIX = "custom:";

    /** Where the textures of the config folder are put in the generated resource pack. */
    public static final String CUSTOM_FOLDER = "item/custom/";

    /** The brown of the default handles, for a grey handle that has no colour of its own yet. */
    public static final int DEFAULT_HANDLE = 0xFF7A5230;

    public Map<String, WeaponTextures> weapons = new LinkedHashMap<>();

    public String heavy_material;

    public String double_material;

    /**
     * What a weapon ends up looking like. A texture that is null keeps the default one. {@code palette} and
     * {@code handlePalette} (ARGB, darkest first) colour the default textures by shade in place of a plain colour;
     * {@code mask} and {@code handheldMask} say which pixel of the default textures is material, handle or decoration.
     */
    public record Look(int color, @Nullable Integer handleColor, @Nullable String material, @Nullable String handle,
            boolean wholeIcon, @Nullable String handheldMaterial, @Nullable String handheldHandle, boolean wholeHandheld,
            boolean tintMaterial, boolean tintHandle, int trailColor, @Nullable int[] palette, @Nullable int[] handlePalette,
            @Nullable List<String> mask, @Nullable List<String> handheldMask) {

        /** The look of the defaults: the colour on the material, the handle as drawn. */
        public static Look plain(int color) {
            return new Look(color, null, null, null, false, null, null, false, true, false, color, null, null, null, null);
        }

        /** The same look with other masks (the mask editor's preview). */
        public Look withMasks(@Nullable List<String> icon, @Nullable List<String> handheld) {
            return new Look(color, handleColor, material, handle, wholeIcon, handheldMaterial, handheldHandle, wholeHandheld,
                    tintMaterial, tintHandle, trailColor, palette, handlePalette, icon, handheld);
        }

        /** Whether the default handle texture is tinted: it is then drawn from a grey copy of it, so the colour shows. */
        public boolean greyHandle() {
            return tintHandle && handle == null && !wholeIcon;
        }

        public boolean greyHandheldHandle() {
            return tintHandle && handheldHandle == null && !wholeHandheld;
        }

        /** The colour of layer 0 (white when it is not tinted). */
        public int layer0() {
            return tintMaterial ? color : 0xFFFFFFFF;
        }

        /** The colour of layer 1 (white when it is not tinted). */
        public int layer1() {
            return tintHandle && handleColor != null ? handleColor : 0xFFFFFFFF;
        }

        /** Whether the inventory icon's default material texture is in use (what palettes and masks work on). */
        public boolean defaultMaterial(boolean handheld) {
            return handheld ? handheldMaterial == null && !wholeHandheld : material == null && !wholeIcon;
        }

        public boolean defaultHandle(boolean handheld) {
            return handheld ? handheldHandle == null && !wholeHandheld : handle == null && !wholeIcon;
        }

        /** The mask of the inventory icon or of the in-hand texture, when both of its textures are the default ones. */
        @Nullable
        public List<String> maskOf(boolean handheld) {
            List<String> rows = handheld ? handheldMask : mask;
            return rows != null && !rows.isEmpty() && defaultMaterial(handheld) && defaultHandle(handheld) ? rows : null;
        }

        @Nullable
        public int[] paletteOf(boolean handheld) {
            return palette != null && defaultMaterial(handheld) ? palette : null;
        }

        @Nullable
        public int[] handlePaletteOf(boolean handheld) {
            return handlePalette != null && defaultHandle(handheld) ? handlePalette : null;
        }

        /** Whether the textures are made over from the default ones (a palette or a mask), not only tinted. */
        public boolean processed(boolean handheld) {
            return maskOf(handheld) != null || paletteOf(handheld) != null || handlePaletteOf(handheld) != null;
        }

        /** Whether the mask puts pixels in a third, untinted layer (decoration). */
        public boolean decorated(boolean handheld) {
            List<String> rows = maskOf(handheld);
            return rows != null && rows.stream().anyMatch(row -> row != null && row.indexOf('d') >= 0);
        }
    }

    /** The look of {@code weapon} ("katana") for a definition: "*" and then the weapon's own entry. */
    public Look look(TierDefinition def, String weapon) {
        WeaponTextures all = weapons == null ? null : weapons.get("*");
        WeaponTextures own = weapons == null ? null : weapons.get(weapon);
        WeaponTextures merged = (all == null ? new WeaponTextures() : all).merge(own);

        int color = merged.color != null ? TierProperties.parseColor(merged.color) : def.getColor();
        String handleText = merged.handle_color != null ? merged.handle_color : def.properties.handle_color;
        Integer handleColor = handleText == null || handleText.isBlank() ? null : TierProperties.parseColor(handleText);
        if (handleColor == null && def.properties.dyeable && "handle".equalsIgnoreCase(def.properties.dye_layer)) {
            // Dyes colour the handle: it is drawn from its grey copy, in a wood brown until it is dyed.
            handleColor = DEFAULT_HANDLE;
        }

        boolean wholeIcon = merged.icon != null;
        String material = wholeIcon ? merged.icon : merged.material;
        String handle = wholeIcon ? null : merged.handle;
        boolean wholeHandheld = merged.handheld != null;
        String handheldMaterial = wholeHandheld ? merged.handheld : merged.handheld_material;
        String handheldHandle = wholeHandheld ? null : merged.handheld_handle;

        // A default texture is tinted (it is grey for that); a texture of one's own is drawn as it is, unless asked.
        boolean tintMaterial = merged.tint_material != null ? merged.tint_material : material == null;
        boolean tintHandle = merged.tint_handle != null ? merged.tint_handle && handleColor != null
                : handleColor != null && handle == null;
        String trailText = merged.trail_color != null ? merged.trail_color : def.properties.trail_color;
        int trail = trailText == null || trailText.isBlank() ? color : TierProperties.parseColor(trailText);
        // A palette colours the default texture itself: it is then not tinted on top (dyes still are, see the colours).
        int[] palette = palette(merged.palette != null ? merged.palette : def.properties.palette);
        int[] handlePalette = palette(merged.handle_palette != null ? merged.handle_palette : def.properties.handle_palette);
        if (palette != null && material == null && merged.tint_material == null) {
            tintMaterial = false;
        }
        if (handlePalette != null && handle == null && !wholeIcon && merged.tint_handle == null) {
            tintHandle = false;
        }
        return new Look(color, handleColor, material, handle, wholeIcon, handheldMaterial, handheldHandle, wholeHandheld,
                tintMaterial, tintHandle, trail, palette, handlePalette, merged.mask, merged.handheld_mask);
    }

    /** A palette as ARGB colours, darkest first; null when it has fewer than two. */
    @Nullable
    public static int[] palette(@Nullable List<String> colors) {
        if (colors == null) {
            return null;
        }
        int[] out = colors.stream().filter(c -> c != null && !c.isBlank()).mapToInt(TierProperties::parseColor).toArray();
        return out.length < 2 ? null : out;
    }

    /** The texture of a material item, or null for the default one. */
    @Nullable
    public String material(boolean heavy) {
        String value = heavy ? heavy_material : double_material;
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * The id a model uses for a texture written in a file: {@code "custom:frost"} is the config folder's
     * ({@code jaams_weaponry_ex:item/custom/frost}); anything else is a texture id as it is ({@code mymod:item/frost}),
     * {@code minecraft:} when it names no namespace. Null when it cannot be an id.
     */
    @Nullable
    public static String modelId(String texture) {
        if (texture == null) {
            return null;
        }
        String value = texture.trim().toLowerCase(Locale.ROOT);
        if (value.endsWith(".png")) {
            value = value.substring(0, value.length() - 4);
        }
        if (value.startsWith(CUSTOM_PREFIX)) {
            String name = value.substring(CUSTOM_PREFIX.length());
            return name.matches("[a-z0-9_./-]+") ? JaamsWeaponryExMod.MODID + ":" + CUSTOM_FOLDER + name : null;
        }
        if (!value.matches("([a-z0-9_.-]+:)?[a-z0-9_./-]+")) {
            return null;
        }
        return value.contains(":") ? value : "minecraft:" + value;
    }

    /**
     * Whether the game's item atlas has the texture: only textures under {@code textures/item} and
     * {@code textures/block} go into it, so a model cannot use one from anywhere else.
     */
    public static boolean inItemAtlas(String modelId) {
        String path = modelId.substring(modelId.indexOf(':') + 1);
        return path.startsWith("item/") || path.startsWith("block/");
    }
}
