package net.jaams.weaponry_ex.pack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.TextureSection;
import net.jaams.weaponry_ex.loader.TierLoader;

/**
 * The textures of one's own, without making a resource pack: every PNG of {@code config/jaams/weaponry_ex/textures}
 * (subfolders too) is put in the generated resource pack, where a definition uses it as {@code "custom:<name>"}
 * ({@code frost/katana.png} is {@code "custom:frost/katana"}).
 */
public final class CustomTextures {

    public static final String FOLDER = "jaams/weaponry_ex/textures";

    private CustomTextures() {
    }

    public static Path folder() {
        return TierLoader.configCandidates(FOLDER).get(0);
    }

    /** The textures of the folder by name ("frost/katana"), in order. */
    public static Map<String, Path> list() {
        Map<String, Path> out = new TreeMap<>();
        Path folder = folder();
        if (!Files.isDirectory(folder)) {
            return out;
        }
        try (var stream = Files.walk(folder, 8)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png"))
                    .forEach(path -> {
                        String name = folder.relativize(path).toString().replace('\\', '/');
                        name = name.substring(0, name.length() - 4).toLowerCase(Locale.ROOT);
                        if (name.matches("[a-z0-9_./-]+")) {
                            out.put(name, path);
                        } else {
                            JaamsWeaponryExMod.LOGGER.warn("Texture '{}' of the textures folder is left out: its name "
                                    + "can only have lowercase letters, numbers and _ . - /", name);
                        }
                    });
        } catch (IOException e) {
            JaamsWeaponryExMod.LOGGER.warn("Could not list the textures folder {}", folder, e);
        }
        return out;
    }

    /** The files to add to the client pack: {@code textures/item/custom/<name>.png} (and their .mcmeta, if any). */
    public static Map<String, byte[]> forPack() {
        Map<String, byte[]> out = new LinkedHashMap<>();
        for (Map.Entry<String, Path> texture : list().entrySet()) {
            String target = "textures/" + TextureSection.CUSTOM_FOLDER + texture.getKey() + ".png";
            try {
                out.put(target, Files.readAllBytes(texture.getValue()));
                // An animated texture keeps its animation.
                Path meta = texture.getValue().resolveSibling(texture.getValue().getFileName() + ".mcmeta");
                if (Files.isRegularFile(meta)) {
                    out.put(target + ".mcmeta", Files.readAllBytes(meta));
                }
            } catch (IOException e) {
                JaamsWeaponryExMod.LOGGER.warn("Could not read the texture {}", texture.getValue(), e);
            }
        }
        return out;
    }

    private static Map<String, Path> cached = Map.of();
    private static long cachedAt;

    /** {@link #list()}, read again at most once a second (the editors ask on every frame). */
    public static synchronized Map<String, Path> listCached() {
        long now = System.currentTimeMillis();
        if (now - cachedAt > 1000L) {
            cached = list();
            cachedAt = now;
        }
        return cached;
    }

    /** Whether {@code "custom:<name>"} names a texture of the folder. */
    public static boolean has(String name) {
        return listCached().containsKey(name.toLowerCase(Locale.ROOT));
    }
}
