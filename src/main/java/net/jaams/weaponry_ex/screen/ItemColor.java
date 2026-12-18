package net.jaams.weaponry_ex.screen;

import com.mojang.blaze3d.platform.NativeImage;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The colour of an item, for a tier's colour: the average of its texture, the colourful and bright pixels counting
 * most (the dark outline and grey shading would pull any colour towards brown), brought up to the brightness of its
 * brighter half. An amethyst shard gives the purple of amethyst.
 */
@OnlyIn(Dist.CLIENT)
public final class ItemColor {

    private ItemColor() {
    }

    /** "#RRGGBB" of the item, or null when its texture cannot be read. */
    @Nullable
    public static String of(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        TextureAtlasSprite sprite = minecraft.getItemRenderer().getModel(stack, null, null, 0).getParticleIcon();
        ResourceLocation name = sprite.contents().name();
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(name.getNamespace(), "textures/" + name.getPath() + ".png");
        Optional<Resource> resource = minecraft.getResourceManager().getResource(file);
        if (resource.isEmpty()) {
            return null;
        }
        try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
            int size = Math.min(image.getWidth(), image.getHeight());
            double r = 0, g = 0, b = 0, weights = 0;
            List<Integer> brightness = new ArrayList<>();
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int abgr = image.getPixelRGBA(x, y);
                    if ((abgr >>> 24) < 128) {
                        continue;
                    }
                    int red = abgr & 0xFF;
                    int green = (abgr >> 8) & 0xFF;
                    int blue = (abgr >> 16) & 0xFF;
                    int max = Math.max(red, Math.max(green, blue));
                    int min = Math.min(red, Math.min(green, blue));
                    double saturation = max == 0 ? 0 : (max - min) / (double) max;
                    double weight = 0.15 + saturation * (max / 255.0);
                    r += red * weight;
                    g += green * weight;
                    b += blue * weight;
                    weights += weight;
                    brightness.add(max);
                }
            }
            if (weights <= 0) {
                return null;
            }
            r /= weights;
            g /= weights;
            b /= weights;
            brightness.sort(null);
            double target = brightness.get(brightness.size() * 3 / 4);
            double max = Math.max(1, Math.max(r, Math.max(g, b)));
            double scale = Math.max(1.0, target / max);
            int out = (clamp(r * scale) << 16) | (clamp(g * scale) << 8) | clamp(b * scale);
            return String.format("#%06X", out);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * A palette of the item, darkest first: its visible pixels in order of brightness, cut in {@code count} groups, each
     * the average of its group (an ingot gives its outline, its body and its shine).
     */
    @Nullable
    public static java.util.List<String> palette(ItemStack stack, int count) {
        if (stack.isEmpty() || count < 2) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        TextureAtlasSprite sprite = minecraft.getItemRenderer().getModel(stack, null, null, 0).getParticleIcon();
        ResourceLocation name = sprite.contents().name();
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(name.getNamespace(), "textures/" + name.getPath() + ".png");
        Optional<Resource> resource = minecraft.getResourceManager().getResource(file);
        if (resource.isEmpty()) {
            return null;
        }
        try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
            int size = Math.min(image.getWidth(), image.getHeight());
            List<int[]> pixels = new ArrayList<>();
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int abgr = image.getPixelRGBA(x, y);
                    if ((abgr >>> 24) >= 128) {
                        pixels.add(new int[] { abgr & 0xFF, (abgr >> 8) & 0xFF, (abgr >> 16) & 0xFF });
                    }
                }
            }
            if (pixels.size() < count) {
                return null;
            }
            pixels.sort(java.util.Comparator.comparingInt(p -> 299 * p[0] + 587 * p[1] + 114 * p[2]));
            List<String> out = new ArrayList<>();
            for (int group = 0; group < count; group++) {
                int from = group * pixels.size() / count;
                int to = Math.max(from + 1, (group + 1) * pixels.size() / count);
                long r = 0, g = 0, b = 0;
                for (int i = from; i < to; i++) {
                    r += pixels.get(i)[0];
                    g += pixels.get(i)[1];
                    b += pixels.get(i)[2];
                }
                int n = to - from;
                out.add(String.format("#%02X%02X%02X", r / n, g / n, b / n));
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static int clamp(double value) {
        return (int) Math.max(0, Math.min(255, Math.round(value)));
    }
}
