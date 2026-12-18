package net.jaams.weaponry_ex.pack;

import java.util.List;

import javax.annotation.Nullable;

/**
 * Makes a weapon's layers over from its default textures, on ARGB pixels, the same way for the generated resource pack
 * and for the editors' previews:
 * <ol>
 * <li>a mask moves pixels between the material (layer 0), the handle (layer 1) and the decoration (layer 2, drawn
 * untinted), or takes them out; a weapon whose default textures have a third layer of their own (a chain, a string)
 * starts with those pixels as decoration;</li>
 * <li>a handle with a colour is made grey (so the colour multiplies evenly), or coloured by its palette;</li>
 * <li>the material is coloured by its palette: each pixel the colour at the place of its shade, from the darkest
 * pixel (the first colour) to the lightest (the last).</li>
 * </ol>
 */
public final class TextureRecipe {

    /** The layers made; {@code decoration} is null when no pixel is decoration. */
    public record Layers(int[] material, int[] handle, @Nullable int[] decoration) {
    }

    private TextureRecipe() {
    }

    /** What a pixel of a mask is: m, h, d or . (and anything else: as the default textures have it). */
    public static char at(@Nullable List<String> mask, int x, int y, int width, int height) {
        if (mask == null || mask.isEmpty()) {
            return '-';
        }
        // A mask drawn at another size is stretched over the texture.
        int row = (int) ((long) y * mask.size() / Math.max(1, height));
        String line = row < mask.size() ? mask.get(row) : null;
        if (line == null || line.isEmpty()) {
            return '-';
        }
        int columns = mask.stream().mapToInt(each -> each == null ? 0 : each.length()).max().orElse(width);
        int column = (int) ((long) x * columns / Math.max(1, width));
        return column < line.length() ? Character.toLowerCase(line.charAt(column)) : '-';
    }

    /**
     * The layers of a weapon. {@code material} and {@code handle} are the default textures' pixels (the same size;
     * {@code handle} may be null for a texture with one layer).
     */
    public static Layers make(int[] material, @Nullable int[] handle, int width, int height, @Nullable List<String> mask,
            @Nullable int[] palette, @Nullable int[] handlePalette, boolean greyHandle) {
        return make(material, handle, null, width, height, mask, palette, handlePalette, greyHandle);
    }

    /** The same, with the default textures' third layer (never tinted; null when there is none). */
    public static Layers make(int[] material, @Nullable int[] handle, @Nullable int[] decoration, int width, int height,
            @Nullable List<String> mask, @Nullable int[] palette, @Nullable int[] handlePalette, boolean greyHandle) {
        int n = width * height;
        int[] layer0 = new int[n];
        int[] layer1 = new int[n];
        int[] layer2 = null;
        for (int i = 0; i < n; i++) {
            int m = i < material.length ? material[i] : 0;
            int h = handle != null && i < handle.length ? handle[i] : 0;
            int d = decoration != null && i < decoration.length ? decoration[i] : 0;
            boolean decorationOnTop = alpha(d) != 0;
            boolean handleOnTop = decorationOnTop || alpha(h) != 0;
            int top = decorationOnTop ? d : alpha(h) != 0 ? h : m;
            char kind = at(mask, i % width, i / width, width, height);
            if (decorationOnTop && kind != 'm' && kind != 'h' && kind != '.') {
                // The default decoration stays decoration (a mask can move it to the material or the handle).
                if (layer2 == null) {
                    layer2 = new int[n];
                }
                layer2[i] = d;
                if (kind == 'd') {
                    continue;
                }
                layer0[i] = m;
                layer1[i] = h;
                continue;
            }
            switch (kind) {
                case 'm' -> layer0[i] = handleOnTop ? grey(top) : top;
                case 'h' -> layer1[i] = top;
                case 'd' -> {
                    if (alpha(top) != 0) {
                        if (layer2 == null) {
                            layer2 = new int[n];
                        }
                        layer2[i] = top;
                    }
                }
                case '.' -> {
                }
                default -> {
                    layer0[i] = m;
                    layer1[i] = h;
                }
            }
        }
        if (handlePalette != null) {
            paint(layer1, handlePalette);
        } else if (greyHandle) {
            TextureSource.greyPixels(layer1);
        }
        if (palette != null) {
            paint(layer0, palette);
        }
        return new Layers(layer0, layer1, layer2);
    }

    /** Each pixel the palette's colour at the place of its shade (from the darkest to the lightest pixel). */
    public static void paint(int[] argb, int[] palette) {
        int low = 255;
        int high = 0;
        for (int pixel : argb) {
            if (alpha(pixel) != 0) {
                int l = luminance(pixel);
                low = Math.min(low, l);
                high = Math.max(high, l);
            }
        }
        for (int i = 0; i < argb.length; i++) {
            int pixel = argb[i];
            if (alpha(pixel) == 0) {
                continue;
            }
            float t = high > low ? (luminance(pixel) - low) / (float) (high - low) : 1.0F;
            argb[i] = (pixel & 0xFF000000) | (gradient(palette, t) & 0xFFFFFF);
        }
    }

    /** The colour at {@code t} (0 to 1) of colours spread evenly. */
    public static int gradient(int[] palette, float t) {
        if (palette.length == 1) {
            return palette[0];
        }
        float place = Math.max(0.0F, Math.min(1.0F, t)) * (palette.length - 1);
        int index = Math.min(palette.length - 2, (int) place);
        float f = place - index;
        int a = palette[index];
        int b = palette[index + 1];
        int r = Math.round(((a >> 16) & 0xFF) * (1 - f) + ((b >> 16) & 0xFF) * f);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - f) + ((b >> 8) & 0xFF) * f);
        int bl = Math.round((a & 0xFF) * (1 - f) + (b & 0xFF) * f);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    private static int grey(int pixel) {
        int l = luminance(pixel);
        return (pixel & 0xFF000000) | (l << 16) | (l << 8) | l;
    }

    private static int alpha(int pixel) {
        return pixel >>> 24;
    }

    static int luminance(int pixel) {
        return (299 * ((pixel >> 16) & 0xFF) + 587 * ((pixel >> 8) & 0xFF) + 114 * (pixel & 0xFF)) / 1000;
    }
}
