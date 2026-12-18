package net.jaams.weaponry_ex.pack;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.TextureSection;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.TierSection.Density;
import net.jaams.weaponry_ex.data.TierSection.MaterialType;
import net.jaams.weaponry_ex.data.WeaponSpec;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import javax.imageio.ImageIO;
import java.util.LinkedHashMap;
import java.util.Map;

public final class TextureSource {

    private static final Logger LOGGER = LogManager.getLogger(JaamsWeaponryExMod.MOD_NAME);
    private static final String ITEM_FOLDER = "assets/jaams_weaponry_ex/textures/item/";
    private static final String BASE_ITEM = ITEM_FOLDER + "base_";

    private TextureSource() {
    }

    public static Map<String, byte[]> perTier(TierDefinition tier) {
        String tierId = tier.id;
        MaterialType material = tier.getMaterialType();
        Map<String, byte[]> out = new LinkedHashMap<>();
        for (WeaponSpec weapon : tier.weapons()) {
            if (tier.base_mod && tier.properties.original_look
                    && net.jaams.weaponry_ex.registry.BaseTiers.registeredByBase(tier, weapon.registryName())) {
                // A base mod weapon with its own textures: nothing of this mod is drawn for it.
                continue;
            }
            TextureSection.Look look = tier.look(weapon);
            for (String sprite : ModelSource.sprites(weapon.name())) {
                String target = tierId + "_" + sprite.substring("base_".length()) + ".png";
                copy(ITEM_FOLDER + sprite + ".png", target, out);
                // A handle with a colour of its own: a grey copy of it, so the colour multiplies evenly (the brown of
                // the default handle would darken any colour).
                boolean handheld = sprite.contains("_handheld");
                if (sprite.endsWith("_1") && !look.processed(handheld)
                        && (handheld ? look.greyHandheldHandle() : look.greyHandle())) {
                    byte[] grey = grey(out.get("textures/item/" + target));
                    if (grey != null) {
                        out.put("textures/item/" + target, grey);
                    }
                }
            }
            // A palette or a mask: the layers made over from the default ones (the inventory icon and the in-hand one).
            java.util.Set<String> main = new java.util.HashSet<>();
            for (boolean handheld : new boolean[] {false, true}) {
                String stem = "textures/item/" + tierId + "_" + weapon.name() + (handheld ? "_handheld" : "");
                main.add(stem);
                if (look.processed(handheld)) {
                    process(out, stem, look, handheld, true);
                }
            }
            // The other pictures of the weapon (a bow pulled, a crossbow loaded, the spinning nunchaku) take the same
            // palettes, so every frame has the same colours; a mask is drawn on the icon's pixels only.
            for (String sprite : ModelSource.sprites(weapon.name())) {
                if (!sprite.endsWith("_0")) {
                    continue;
                }
                String stem = "textures/item/" + tierId + "_" + sprite.substring("base_".length(), sprite.length() - 2);
                boolean handheld = sprite.contains("_handheld");
                if (!main.contains(stem) && (look.paletteOf(handheld) != null || look.handlePaletteOf(handheld) != null)) {
                    main.add(stem);
                    process(out, stem, look, handheld, false);
                }
            }
        }
        if (!tier.hasMaterials()) {
            return out;
        }
        copy(ITEM_FOLDER + material.baseTextureName(Density.HEAVY) + ".png",
                tier.heavyMaterialName() + ".png", out);
        copy(ITEM_FOLDER + material.baseTextureName(Density.LIGHT) + ".png",
                tier.doubleMaterialName() + ".png", out);
        return out;
    }

    /** Makes "<stem>_0.png" and "_1.png" over (see {@link TextureRecipe}), and "_2.png" for a decoration. */
    private static void process(Map<String, byte[]> out, String stem, TextureSection.Look look, boolean handheld,
            boolean withMask) {
        byte[] first = out.get(stem + "_0.png");
        if (first == null) {
            return;
        }
        try {
            BufferedImage material = ImageIO.read(new ByteArrayInputStream(first));
            byte[] second = out.get(stem + "_1.png");
            BufferedImage handle = second == null ? null : ImageIO.read(new ByteArrayInputStream(second));
            if (material == null) {
                return;
            }
            int w = material.getWidth();
            int h = material.getHeight();
            int[] handlePixels = handle == null || handle.getWidth() != w || handle.getHeight() != h ? null
                    : handle.getRGB(0, 0, w, h, null, 0, w);
            // A third layer of the default textures (a chain, a string): drawn untinted, kept unless the mask moves it.
            byte[] third = out.get(stem + "_2.png");
            BufferedImage decoration = third == null ? null : ImageIO.read(new ByteArrayInputStream(third));
            int[] decorationPixels = decoration == null || decoration.getWidth() != w || decoration.getHeight() != h ? null
                    : decoration.getRGB(0, 0, w, h, null, 0, w);
            TextureRecipe.Layers layers = TextureRecipe.make(material.getRGB(0, 0, w, h, null, 0, w), handlePixels,
                    decorationPixels, w, h,
                    withMask ? look.maskOf(handheld) : null, look.paletteOf(handheld), look.handlePaletteOf(handheld),
                    handheld ? look.greyHandheldHandle() : look.greyHandle());
            out.put(stem + "_0.png", png(layers.material(), w, h));
            if (second != null) {
                out.put(stem + "_1.png", png(layers.handle(), w, h));
            }
            if (layers.decoration() != null || withMask && look.decorated(handheld) || third != null) {
                // The model names a third layer whenever the mask has decoration: an empty one when no pixel is.
                out.put(stem + "_2.png", png(layers.decoration() != null ? layers.decoration() : new int[w * h], w, h));
            }
        } catch (Exception e) {
            LOGGER.warn("Could not make the textures of {}", stem, e);
        }
    }

    private static byte[] png(int[] argb, int w, int h) throws java.io.IOException {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, w, h, argb, 0, w);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    private static void copy(String basePath, String tierFileName, Map<String, byte[]> out) {
        try (InputStream in = JaamsWeaponryExMod.class.getClassLoader().getResourceAsStream(basePath)) {
            if (in != null) {
                out.put("textures/item/" + tierFileName, in.readAllBytes());
                // An animated texture keeps its animation.
                try (InputStream meta = JaamsWeaponryExMod.class.getClassLoader().getResourceAsStream(basePath + ".mcmeta")) {
                    if (meta != null) {
                        out.put("textures/item/" + tierFileName + ".mcmeta", meta.readAllBytes());
                    }
                }
            } else {
                LOGGER.debug("Base texture {} not found, tier file {} skipped", basePath, tierFileName);
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to copy base texture {} to {}", basePath, tierFileName, e);
        }
    }

    /** A texture as grey shades (its brightest pixel white), for a colour to be multiplied over it. */
    @javax.annotation.Nullable
    public static byte[] grey(byte[] png) {
        if (png == null) {
            return null;
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            if (image == null) {
                return null;
            }
            int w = image.getWidth();
            int h = image.getHeight();
            int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
            greyPixels(pixels);
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            out.setRGB(0, 0, w, h, pixels, 0, w);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(out, "png", bytes);
            return bytes.toByteArray();
        } catch (Exception e) {
            LOGGER.warn("Could not make a grey copy of a handle texture", e);
            return null;
        }
    }

    /** The same on ARGB pixels, in place: each its brightness, stretched so the brightest one is white. */
    public static void greyPixels(int[] argb) {
        int max = 1;
        for (int pixel : argb) {
            if ((pixel >>> 24) != 0) {
                max = Math.max(max, luminance(pixel));
            }
        }
        for (int i = 0; i < argb.length; i++) {
            int pixel = argb[i];
            int value = Math.min(255, luminance(pixel) * 255 / max);
            argb[i] = (pixel & 0xFF000000) | (value << 16) | (value << 8) | value;
        }
    }

    private static int luminance(int pixel) {
        return (299 * ((pixel >> 16) & 0xFF) + 587 * ((pixel >> 8) & 0xFF) + 114 * (pixel & 0xFF)) / 1000;
    }
}
