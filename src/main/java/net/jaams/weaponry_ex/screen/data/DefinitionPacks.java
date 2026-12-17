package net.jaams.weaponry_ex.screen.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import net.jaams.weaponry_ex.data.TextureSection;
import net.jaams.weaponry_ex.loader.TierLoader;
import net.jaams.weaponry_ex.pack.CustomTextures;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles.Kind;

/**
 * A definition to share, as a zip laid out like the config folder: {@code jaams/weaponry_ex/tier/<id>.json} (or
 * {@code item/}) and the PNGs of the textures folder it uses ({@code jaams/weaponry_ex/textures/...}). Unzipped into
 * {@code config/} it is installed; dropped on an editor it is imported.
 */
public final class DefinitionPacks {

    public static final String EXPORT_FOLDER = "jaams/weaponry_ex/exports";

    private DefinitionPacks() {
    }

    public static Path exportFolder() {
        return TierLoader.configCandidates(EXPORT_FOLDER).get(0);
    }

    /** Writes the zip of a definition; returns its file. */
    public static Path export(Kind kind, JsonObject json) throws IOException {
        String id = DefinitionFiles.string(json, "id");
        Path folder = exportFolder();
        Files.createDirectories(folder);
        Path zip = folder.resolve(id + ".zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            put(out, kind.configFolder + "/" + id + ".json", (DefinitionFiles.GSON.toJson(json) + "\n").getBytes(StandardCharsets.UTF_8));
            Map<String, Path> textures = CustomTextures.list();
            for (String name : customTextures(json)) {
                Path file = textures.get(name);
                if (file == null) {
                    continue;
                }
                put(out, CustomTextures.FOLDER + "/" + name + ".png", Files.readAllBytes(file));
                Path meta = file.resolveSibling(file.getFileName() + ".mcmeta");
                if (Files.isRegularFile(meta)) {
                    put(out, CustomTextures.FOLDER + "/" + name + ".png.mcmeta", Files.readAllBytes(meta));
                }
            }
        }
        return zip;
    }

    private static void put(ZipOutputStream out, String name, byte[] bytes) throws IOException {
        out.putNextEntry(new ZipEntry(name));
        out.write(bytes);
        out.closeEntry();
    }

    /** The "custom:" textures a definition uses (every string of it that starts so). */
    public static Set<String> customTextures(JsonElement element) {
        Set<String> out = new LinkedHashSet<>();
        collect(element, out);
        return out;
    }

    private static void collect(JsonElement element, Set<String> out) {
        if (element == null) {
            return;
        }
        if (element.isJsonObject()) {
            element.getAsJsonObject().entrySet().forEach(entry -> collect(entry.getValue(), out));
        } else if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(child -> collect(child, out));
        } else if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            String value = element.getAsString().trim().toLowerCase(Locale.ROOT);
            if (value.startsWith(TextureSection.CUSTOM_PREFIX)) {
                out.add(value.substring(TextureSection.CUSTOM_PREFIX.length()).replaceAll("\\.png$", ""));
            }
        }
    }

    /** What a zip (or a JSON file) holds: its definitions by kind, and the textures copied into the folder. */
    public record Imported(List<JsonObject> tiers, List<JsonObject> items, List<String> textures, List<String> skipped) {
    }

    /**
     * Reads a dropped file. Its textures go into the textures folder; one already there with other content is
     * left as it is (and named in {@code skipped}). The definitions are returned for the editor to open, unsaved.
     */
    public static Imported read(Path file) throws IOException {
        List<JsonObject> tiers = new ArrayList<>();
        List<JsonObject> items = new ArrayList<>();
        List<String> textures = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".json")) {
            JsonObject json = DefinitionFiles.parse(Files.readString(file, StandardCharsets.UTF_8));
            if (json != null) {
                (json.has("weapon") ? items : tiers).add(json);
            }
            return new Imported(tiers, items, textures, skipped);
        }
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(Files.newInputStream(file))) {
            ZipEntry entry;
            long total = 0;
            while ((entry = in.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                byte[] bytes = in.readNBytes(8 * 1024 * 1024);
                total += bytes.length;
                if (total > 64L * 1024 * 1024) {
                    throw new IOException("the zip is too big");
                }
                entries.put(entry.getName().replace('\\', '/'), bytes);
            }
        }
        Path textureFolder = CustomTextures.folder();
        for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
            String name = entry.getKey();
            if (name.contains("..")) {
                continue;
            }
            if (name.endsWith(".json") && name.contains("/tier/")) {
                add(tiers, entry.getValue());
            } else if (name.endsWith(".json") && name.contains("/item/")) {
                add(items, entry.getValue());
            } else if (name.contains("/textures/") && (name.endsWith(".png") || name.endsWith(".png.mcmeta"))) {
                String relative = name.substring(name.indexOf("/textures/") + "/textures/".length());
                Path target = textureFolder.resolve(relative).normalize();
                if (!target.startsWith(textureFolder)) {
                    continue;
                }
                if (Files.exists(target) && !java.util.Arrays.equals(Files.readAllBytes(target), entry.getValue())) {
                    skipped.add(relative);
                    continue;
                }
                Files.createDirectories(target.getParent());
                Files.write(target, entry.getValue());
                textures.add(relative);
            }
        }
        return new Imported(tiers, items, textures, skipped);
    }

    private static void add(List<JsonObject> out, byte[] bytes) {
        JsonObject json = DefinitionFiles.parse(new String(bytes, StandardCharsets.UTF_8));
        if (json != null) {
            out.add(json);
        }
    }
}
