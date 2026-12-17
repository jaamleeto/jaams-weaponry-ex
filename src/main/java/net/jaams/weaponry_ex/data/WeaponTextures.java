package net.jaams.weaponry_ex.data;

/**
 * How one weapon (or every weapon, under "*") looks, in {@code textures.weapons}: its own colours, and textures used in
 * place of the default ones. Everything is optional; what is left out keeps the default.
 *
 * <pre>
 * "katana": {
 *     "color": "#9FE3FF",                       the blade (layer 0), instead of the tier's colour
 *     "handle_color": "#3A2A1E",                the handle (layer 1), instead of properties.handle_color
 *     "material": "custom:frost_blade",         layer 0 of the inventory icon
 *     "handle": "custom:frost_handle",          layer 1 of the inventory icon
 *     "icon": "custom:frost_katana",            the whole inventory icon (both layers), drawn as it is
 *     "handheld_material": "custom:...",        layer 0 of the big in-hand model (32 x 32), for weapons that have one
 *     "handheld_handle": "custom:...",          layer 1 of it
 *     "handheld": "custom:...",                 the whole in-hand texture, drawn as it is
 *     "tint_material": true,                    whether layer 0 is multiplied by the colour
 *     "tint_handle": true                       whether layer 1 is multiplied by the handle colour
 * }
 * </pre>
 *
 * A texture is {@code "custom:<name>"} (a PNG of {@code config/jaams/weaponry_ex/textures}) or a texture id of any mod
 * or resource pack under {@code textures/item} or {@code textures/block} ({@code "mymod:item/frost_katana"}).
 */
public class WeaponTextures {

    public String color;

    public String handle_color;

    public String trail_color;

    public String material;

    public String handle;

    public String icon;

    public String handheld_material;

    public String handheld_handle;

    public String handheld;

    public Boolean tint_material;

    public Boolean tint_handle;

    /** A palette of its own on the material (see {@code properties.palette}). */
    public java.util.List<String> palette;

    /** A palette of its own on the handle. */
    public java.util.List<String> handle_palette;

    /**
     * Which pixel of the default inventory icon is what, a row of characters per row of pixels: {@code m} material
     * (tinted by the colour), {@code h} handle (by the handle colour), {@code d} decoration (drawn as it is), {@code .}
     * removed, anything else as the default textures have it. Made with the editor's mask editor.
     */
    public java.util.List<String> mask;

    /** The same for the big in-hand texture (32 x 32). */
    public java.util.List<String> handheld_mask;

    /** The fields of {@code over} that are set, on top of this one's. */
    public WeaponTextures merge(WeaponTextures over) {
        WeaponTextures out = new WeaponTextures();
        out.color = pick(over == null ? null : over.color, color);
        out.handle_color = pick(over == null ? null : over.handle_color, handle_color);
        out.trail_color = pick(over == null ? null : over.trail_color, trail_color);
        out.material = pick(over == null ? null : over.material, material);
        out.handle = pick(over == null ? null : over.handle, handle);
        out.icon = pick(over == null ? null : over.icon, icon);
        out.handheld_material = pick(over == null ? null : over.handheld_material, handheld_material);
        out.handheld_handle = pick(over == null ? null : over.handheld_handle, handheld_handle);
        out.handheld = pick(over == null ? null : over.handheld, handheld);
        out.tint_material = over != null && over.tint_material != null ? over.tint_material : tint_material;
        out.tint_handle = over != null && over.tint_handle != null ? over.tint_handle : tint_handle;
        out.palette = list(over == null ? null : over.palette, palette);
        out.handle_palette = list(over == null ? null : over.handle_palette, handle_palette);
        out.mask = list(over == null ? null : over.mask, mask);
        out.handheld_mask = list(over == null ? null : over.handheld_mask, handheld_mask);
        return out;
    }

    private static java.util.List<String> list(java.util.List<String> first, java.util.List<String> second) {
        return first != null && !first.isEmpty() ? first : second;
    }

    private static String pick(String first, String second) {
        return first != null && !first.isBlank() ? first.trim() : second;
    }
}
