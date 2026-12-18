package net.jaams.weaponry_ex.screen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;

import java.io.InputStream;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.TextureSection;
import net.jaams.weaponry_ex.pack.CustomTextures;
import net.jaams.weaponry_ex.pack.TextureSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The icon of a weapon (or a material) as the game will draw it, from the mod's base textures: layer 0 (the material)
 * multiplied by its colour, layer 1 (the handle) as it is or, with a handle colour, from a grey copy multiplied by it;
 * or the textures of one's own in their place. Nothing has to be registered or reloaded: the editors show a tier that
 * does not exist yet, with the colour being typed and a PNG just dropped in the textures folder.
 */
@OnlyIn(Dist.CLIENT)
public final class WeaponIcon {

    private static final Map<String, List<ResourceLocation>> LAYERS = new HashMap<>();
    /** Textures made here (grey handles, PNGs of the textures folder), by what they are made from. */
    private static final Map<String, ResourceLocation> MADE = new HashMap<>();
    private static final Map<String, Long> MADE_STAMP = new HashMap<>();
    private static final Map<String, Long> CHECKED = new HashMap<>();

    private WeaponIcon() {
    }

    /** A weapon with the tier's colour and its default textures. */
    public static void weapon(GuiGraphics graphics, String weapon, int argb, int x, int y, int scale) {
        draw(graphics, "base_" + weapon, argb, null, null, null, false, false, x, y, scale);
    }

    /** A weapon with its whole look (colours, handle colour, textures of one's own). */
    public static void weapon(GuiGraphics graphics, String weapon, TextureSection.Look look, int x, int y, int scale) {
        if (look.processed(false) && drawProcessed(graphics, "base_" + weapon, look, false, x, y, 16 * Math.max(1, scale))) {
            return;
        }
        draw(graphics, "base_" + weapon, look.layer0(), look.tintHandle() ? look.layer1() : null, look.material(),
                look.handle(), look.wholeIcon(), look.greyHandle(), x, y, scale);
    }

    /**
     * A weapon of a base mod (or addon) tier that keeps its original textures, drawn as that mod has it: its item when
     * the game has it, else (the tier needs a mod that is not there, or it is not registered yet) the mod's own texture
     * file. False when it is not such a weapon or that mod has no texture for it (then this mod's look is drawn).
     */
    public static boolean original(GuiGraphics graphics, @Nullable net.jaams.weaponry_ex.data.TierDefinition def,
            @Nullable net.jaams.weaponry_ex.data.WeaponSpec spec, int x, int y, int scale) {
        ResourceLocation id = originalId(def, spec);
        if (id == null) {
            return false;
        }
        if (net.jaams.weaponry_ex.registry.BaseTiers.registeredByBase(id)
                && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)) {
            drawStack(graphics, new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id)),
                    x, y, Math.max(1, scale));
            return true;
        }
        ResourceLocation file = originalTexture(id, "");
        if (file == null) {
            return false;
        }
        blitSized(graphics, file, 0xFFFFFFFF, x, y, 16 * Math.max(1, scale));
        return true;
    }

    /**
     * The id the original mod gives a weapon of a tier that keeps its original textures, or null when the weapon is
     * drawn with this mod's look (not such a tier, or a weapon that mod does not have).
     */
    @Nullable
    public static ResourceLocation originalId(@Nullable net.jaams.weaponry_ex.data.TierDefinition def,
            @Nullable net.jaams.weaponry_ex.data.WeaponSpec spec) {
        if (def == null || spec == null || !def.base_mod || !def.properties.original_look) {
            return null;
        }
        ResourceLocation id = def.baseId(spec.registryName());
        boolean theirs = net.jaams.weaponry_ex.registry.BaseTiers.registeredByBase(id)
                // Not made here (its mod is missing): the weapons the tier lists are still that mod's.
                || !net.jaams.weaponry_ex.registry.BaseTiers.anyRegistered(def) && def.weapons().contains(spec);
        return theirs ? id : null;
    }

    /** The original mod's texture of an item ("" or "_handheld"), when it has one. */
    @Nullable
    private static ResourceLocation originalTexture(ResourceLocation id, String suffix) {
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "textures/item/" + id.getPath() + suffix + ".png");
        String key = file.toString();
        Boolean known = TEXTURE_THERE.get(key);
        if (known == null) {
            known = Minecraft.getInstance().getResourceManager().getResource(file).isPresent();
            TEXTURE_THERE.put(key, known);
        }
        return known ? file : null;
    }

    private static final Map<String, Boolean> TEXTURE_THERE = new HashMap<>();

    /**
     * The original weapon as it is held: the mod's own 32 x 32 in-hand texture when it has one, else its icon; false
     * when it is not such a weapon.
     */
    public static boolean originalHandheld(GuiGraphics graphics, @Nullable net.jaams.weaponry_ex.data.TierDefinition def,
            @Nullable net.jaams.weaponry_ex.data.WeaponSpec spec, int x, int y, int size) {
        ResourceLocation id = originalId(def, spec);
        if (id == null) {
            return false;
        }
        ResourceLocation held = originalTexture(id, "_handheld");
        if (held != null) {
            blitSized(graphics, held, 0xFFFFFFFF, x, y, size);
            return true;
        }
        return original(graphics, def, spec, x, y, Math.max(1, size / 16));
    }

    /** An item stack, {@code scale} times 16 pixels across. */
    public static void drawStack(GuiGraphics graphics, net.minecraft.world.item.ItemStack stack, int x, int y, int scale) {
        if (scale <= 1) {
            graphics.renderFakeItem(stack, x, y);
            return;
        }
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.renderFakeItem(stack, 0, 0);
        graphics.pose().popPose();
    }

    /** Whether the weapon has a big model in the hand (its 32 x 32 textures). */
    public static boolean hasHandheld(String weapon) {
        return !LAYERS.computeIfAbsent("base_" + weapon + "_handheld", WeaponIcon::readLayers).isEmpty();
    }

    /**
     * The weapon as it is held: its big in-hand textures (32 x 32) with its look, {@code size} pixels across; the
     * inventory icon for a weapon that has none.
     */
    public static void handheld(GuiGraphics graphics, String weapon, TextureSection.Look look, int x, int y, int size) {
        if (!hasHandheld(weapon)) {
            weapon(graphics, weapon, look, x, y, Math.max(1, size / 16));
            return;
        }
        if (look.processed(true) && drawProcessed(graphics, "base_" + weapon + "_handheld", look, true, x, y, size)) {
            return;
        }
        drawSized(graphics, "base_" + weapon + "_handheld", look.layer0(), look.tintHandle() ? look.layer1() : null,
                look.handheldMaterial(), look.handheldHandle(), look.wholeHandheld(), look.greyHandheldHandle(), x, y, size);
    }

    /** A material item from its base model ("heavy_base_ingot"), or from a texture of one's own. */
    public static void material(GuiGraphics graphics, String baseModel, int argb, @Nullable String texture, int x, int y,
            int scale) {
        if (texture != null) {
            blit(graphics, texture(texture), 0xFFFFFFFF, x, y, scale);
            return;
        }
        draw(graphics, baseModel, argb, null, null, null, false, false, x, y, scale);
    }

    public static void material(GuiGraphics graphics, String baseModel, int argb, int x, int y, int scale) {
        material(graphics, baseModel, argb, null, x, y, scale);
    }

    /** A texture as written in a file ("custom:frost", "mymod:item/frost"), 16 x 16 (a picker's icon). */
    public static void texture(GuiGraphics graphics, String texture, int x, int y) {
        blit(graphics, texture(texture), 0xFFFFFFFF, x, y, 1);
    }

    /** Drops what was read and made, after a resource reload. */
    public static void clear() {
        LAYERS.clear();
        PIXELS.clear();
        TEXTURE_THERE.clear();
        MADE.values().forEach(id -> Minecraft.getInstance().getTextureManager().release(id));
        MADE.clear();
        MADE_STAMP.clear();
        CHECKED.clear();
    }

    private static void draw(GuiGraphics graphics, String model, int layer0Color, @Nullable Integer handleColor,
            @Nullable String material, @Nullable String handle, boolean whole, boolean greyHandle, int x, int y, int scale) {
        drawSized(graphics, model, layer0Color, handleColor, material, handle, whole, greyHandle, x, y,
                16 * Math.max(1, scale));
    }

    private static void drawSized(GuiGraphics graphics, String model, int layer0Color, @Nullable Integer handleColor,
            @Nullable String material, @Nullable String handle, boolean whole, boolean greyHandle, int x, int y, int size) {
        List<ResourceLocation> layers = LAYERS.computeIfAbsent(model, WeaponIcon::readLayers);
        ResourceLocation first = material != null ? texture(material) : layers.isEmpty() ? null : layers.get(0);
        if (first != null) {
            blitSized(graphics, first, layer0Color, x, y, size);
        }
        if (whole) {
            return;
        }
        ResourceLocation second = handle != null ? texture(handle) : layers.size() > 1 ? layers.get(1) : null;
        if (second != null) {
            if (greyHandle && handle == null) {
                second = grey(second);
            }
            blitSized(graphics, second, handleColor != null ? handleColor : 0xFFFFFFFF, x, y, size);
        }
        // A third layer (a chain, a string, an arrow): never tinted.
        if (layers.size() > 2) {
            blitSized(graphics, layers.get(2), 0xFFFFFFFF, x, y, size);
        }
    }

    private static void blit(GuiGraphics graphics, @Nullable ResourceLocation texture, int argb, int x, int y, int scale) {
        blitSized(graphics, texture, argb, x, y, 16 * Math.max(1, scale));
    }

    private static void blitSized(GuiGraphics graphics, @Nullable ResourceLocation texture, int argb, int x, int y, int size) {
        if (texture == null) {
            return;
        }
        graphics.setColor(((argb >> 16) & 0xFF) / 255.0F, ((argb >> 8) & 0xFF) / 255.0F, (argb & 0xFF) / 255.0F, 1.0F);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        graphics.blit(texture, x, y, size, size, 0.0F, 0.0F, 16, 16, 16, 16);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** The texture to draw for one written in a file; null when it cannot be an id. */
    @Nullable
    private static ResourceLocation texture(String written) {
        String id = TextureSection.modelId(written);
        if (id == null) {
            return null;
        }
        String lower = written.trim().toLowerCase(Locale.ROOT);
        if (lower.startsWith(TextureSection.CUSTOM_PREFIX)) {
            // Read from the folder itself: a PNG dropped there shows before the game is restarted.
            String name = lower.substring(TextureSection.CUSTOM_PREFIX.length()).replaceAll("\\.png$", "");
            Path file = CustomTextures.listCached().get(name);
            if (file != null) {
                return fromFile("custom/" + name, file);
            }
        }
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? null : ResourceLocation.fromNamespaceAndPath(location.getNamespace(), "textures/" + location.getPath() + ".png");
    }

    /** A PNG of the textures folder as a texture of its own, made again when the file changes. */
    @Nullable
    private static ResourceLocation fromFile(String key, Path file) {
        // The file is looked at once a second at most: reading its date on every frame for every slot is slow.
        long now = net.minecraft.Util.getMillis();
        Long checked = CHECKED.get(key);
        if (checked != null && now - checked < 1000L && MADE.containsKey(key)) {
            return MADE.get(key);
        }
        CHECKED.put(key, now);
        long stamp;
        try {
            stamp = Files.getLastModifiedTime(file).toMillis();
        } catch (Exception e) {
            return null;
        }
        if (MADE.containsKey(key) && MADE_STAMP.getOrDefault(key, 0L) == stamp) {
            return MADE.get(key);
        }
        try (InputStream in = Files.newInputStream(file)) {
            return make(key, NativeImage.read(in), stamp);
        } catch (Exception e) {
            JaamsWeaponryExMod.LOGGER.debug("Could not read the texture {}", file, e);
            return null;
        }
    }

    /** A grey copy of a handle texture (as the generated pack makes it when a handle has a colour). */
    @Nullable
    private static ResourceLocation grey(ResourceLocation texture) {
        String key = "grey/" + texture.getNamespace() + "/" + texture.getPath();
        if (MADE.containsKey(key)) {
            return MADE.get(key);
        }
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
        if (resource.isEmpty()) {
            return texture;
        }
        try (InputStream in = resource.get().open()) {
            NativeImage image = NativeImage.read(in);
            int w = image.getWidth();
            int h = image.getHeight();
            int[] argb = new int[w * h];
            for (int py = 0; py < h; py++) {
                for (int px = 0; px < w; px++) {
                    argb[py * w + px] = swapRedBlue(image.getPixelRGBA(px, py));
                }
            }
            TextureSource.greyPixels(argb);
            for (int py = 0; py < h; py++) {
                for (int px = 0; px < w; px++) {
                    image.setPixelRGBA(px, py, swapRedBlue(argb[py * w + px]));
                }
            }
            return make(key, image, 0L);
        } catch (Exception e) {
            return texture;
        }
    }

    /** The pixels of a weapon's two default layers (material, handle), ARGB, for the mask editor and the previews. */
    public record Pixels(int width, int height, int[] material, @Nullable int[] handle, @Nullable int[] decoration) {
    }

    /** The default layers of a weapon's inventory icon, or of its in-hand texture; null when they cannot be read. */
    @Nullable
    public static Pixels pixels(String weapon, boolean handheld) {
        return pixelsOf("base_" + weapon + (handheld ? "_handheld" : ""));
    }

    /** The pixels read, by model (read once: the editors ask for them while laying out). */
    private static final Map<String, Optional<Pixels>> PIXELS = new HashMap<>();

    @Nullable
    private static Pixels pixelsOf(String model) {
        return PIXELS.computeIfAbsent(model, name -> Optional.ofNullable(readPixels(name))).orElse(null);
    }

    @Nullable
    private static Pixels readPixels(String model) {
        List<ResourceLocation> layers = LAYERS.computeIfAbsent(model, WeaponIcon::readLayers);
        if (layers.isEmpty()) {
            return null;
        }
        NativeImage material = read(layers.get(0));
        if (material == null) {
            return null;
        }
        int w = material.getWidth();
        int h = material.getHeight();
        int[] first = argb(material);
        material.close();
        int[] second = null;
        if (layers.size() > 1) {
            NativeImage handle = read(layers.get(1));
            if (handle != null) {
                if (handle.getWidth() == w && handle.getHeight() == h) {
                    second = argb(handle);
                }
                handle.close();
            }
        }
        int[] third = null;
        if (layers.size() > 2) {
            NativeImage decoration = read(layers.get(2));
            if (decoration != null) {
                if (decoration.getWidth() == w && decoration.getHeight() == h) {
                    third = argb(decoration);
                }
                decoration.close();
            }
        }
        return new Pixels(w, h, first, second, third);
    }

    @Nullable
    private static NativeImage read(ResourceLocation texture) {
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
        if (resource.isEmpty()) {
            return null;
        }
        try (InputStream in = resource.get().open()) {
            return NativeImage.read(in);
        } catch (Exception e) {
            return null;
        }
    }

    private static int[] argb(NativeImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        int[] out = new int[w * h];
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                out[py * w + px] = swapRedBlue(image.getPixelRGBA(px, py));
            }
        }
        return out;
    }

    private static NativeImage image(int[] argb, int w, int h) {
        NativeImage image = new NativeImage(w, h, true);
        for (int py = 0; py < h; py++) {
            for (int px = 0; px < w; px++) {
                image.setPixelRGBA(px, py, swapRedBlue(argb[py * w + px]));
            }
        }
        return image;
    }

    /** Pixels as a texture of their own, kept under {@code key} until they change. */
    public static ResourceLocation texture(String key, int[] argb, int w, int h) {
        ResourceLocation made = MADE.get(key);
        if (made != null) {
            return made;
        }
        return make(key, image(argb, w, h), 0L);
    }

    /** The layers made over by a palette or a mask (as the generated pack makes them), drawn as the game will. */
    private static boolean drawProcessed(GuiGraphics graphics, String model, TextureSection.Look look, boolean handheld,
            int x, int y, int size) {
        java.util.List<String> mask = look.maskOf(handheld);
        int[] palette = look.paletteOf(handheld);
        int[] handlePalette = look.handlePaletteOf(handheld);
        boolean grey = handheld ? look.greyHandheldHandle() : look.greyHandle();
        String key = "made/" + model + "/" + java.util.Objects.hash(mask, java.util.Arrays.hashCode(palette),
                java.util.Arrays.hashCode(handlePalette), grey);
        if (!MADE.containsKey(key + "/0")) {
            Pixels pixels = pixelsOf(model);
            if (pixels == null) {
                return false;
            }
            net.jaams.weaponry_ex.pack.TextureRecipe.Layers layers = net.jaams.weaponry_ex.pack.TextureRecipe.make(
                    pixels.material(), pixels.handle(), pixels.decoration(), pixels.width(), pixels.height(), mask, palette,
                    handlePalette, grey);
            texture(key + "/0", layers.material(), pixels.width(), pixels.height());
            texture(key + "/1", layers.handle(), pixels.width(), pixels.height());
            texture(key + "/2", layers.decoration() != null ? layers.decoration()
                    : new int[pixels.width() * pixels.height()], pixels.width(), pixels.height());
        }
        blitSized(graphics, MADE.get(key + "/0"), look.layer0(), x, y, size);
        blitSized(graphics, MADE.get(key + "/1"), look.tintHandle() ? look.layer1() : 0xFFFFFFFF, x, y, size);
        blitSized(graphics, MADE.get(key + "/2"), 0xFFFFFFFF, x, y, size);
        return true;
    }

    /** NativeImage keeps ABGR; the same swap turns ARGB into it and back. */
    private static int swapRedBlue(int pixel) {
        return (pixel & 0xFF00FF00) | ((pixel >> 16) & 0xFF) | ((pixel & 0xFF) << 16);
    }

    private static ResourceLocation make(String key, NativeImage image, long stamp) {
        ResourceLocation old = MADE.get(key);
        if (old != null) {
            Minecraft.getInstance().getTextureManager().release(old);
        }
        String path = "preview/" + key.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9/._-]", "_") + "_"
                + Math.abs(stamp % 100000);
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(JaamsWeaponryExMod.MODID, path);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(image));
        MADE.put(key, id);
        MADE_STAMP.put(key, stamp);
        return id;
    }

    /** The textures of the model's layers: its "_gui" model when it has one (the inventory icon), else the model. */
    private static List<ResourceLocation> readLayers(String model) {
        for (String name : List.of(model + "_gui", model)) {
            ResourceLocation file = ResourceLocation.fromNamespaceAndPath(JaamsWeaponryExMod.MODID, "models/item/" + name + ".json");
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(file);
            if (resource.isEmpty()) {
                continue;
            }
            try (Reader reader = resource.get().openAsReader()) {
                JsonObject textures = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("textures");
                List<ResourceLocation> out = new ArrayList<>();
                for (int i = 0; textures != null && textures.has("layer" + i); i++) {
                    ResourceLocation texture = ResourceLocation.tryParse(textures.get("layer" + i).getAsString());
                    if (texture != null) {
                        out.add(ResourceLocation.fromNamespaceAndPath(texture.getNamespace(), "textures/" + texture.getPath() + ".png"));
                    }
                }
                return out;
            } catch (Exception e) {
                JaamsWeaponryExMod.LOGGER.debug("Could not read the icon model {}", file, e);
            }
        }
        return List.of();
    }

    /** "#B4B4DC" as 0xFFB4B4DC, read as the loader reads it; white for anything else. */
    public static int parseColor(String text) {
        return net.jaams.weaponry_ex.data.TierProperties.parseColor(text);
    }

    public static boolean validColor(String text) {
        return text != null && text.trim().matches("(#|0[xX])?([0-9a-fA-F]{6}|[0-9a-fA-F]{8})");
    }

    /** A colour or nothing (an optional colour field). */
    public static boolean validOptionalColor(String text) {
        return text == null || text.isBlank() || validColor(text);
    }
}
