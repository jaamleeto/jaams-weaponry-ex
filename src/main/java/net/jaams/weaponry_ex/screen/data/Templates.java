package net.jaams.weaponry_ex.screen.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import com.google.gson.JsonObject;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.loader.TierLoader;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles.Kind;

/**
 * Templates: definitions kept to start new ones from, in {@code config/jaams/weaponry_ex/templates/tier} and
 * {@code .../item}. A template is a definition without what makes it one in particular (its id, names and per-weapon
 * names): its numbers, looks, effects, recipe and the rest.
 */
public final class Templates {

    public static final String FOLDER = "jaams/weaponry_ex/templates";

    /** What a template leaves out: what each definition has of its own. */
    private static final List<String> OWN = List.of("id", "display_name", "translations", "name_overrides", "example");

    public record Template(String name, Path file, JsonObject json) {
    }

    private Templates() {
    }

    public static Path folder(Kind kind) {
        return TierLoader.configCandidates(FOLDER + "/" + (kind == Kind.TIER ? "tier" : "item")).get(0);
    }

    /** Keeps a definition as a template named {@code name} (made a file name); returns the file. */
    public static Path save(Kind kind, String name, JsonObject definition) throws IOException {
        JsonObject json = definition.deepCopy();
        OWN.forEach(json::remove);
        Path folder = folder(kind);
        Files.createDirectories(folder);
        Path file = folder.resolve(fileName(name) + ".json");
        Files.writeString(file, DefinitionFiles.GSON.toJson(json) + "\n", StandardCharsets.UTF_8);
        return file;
    }

    public static List<Template> list(Kind kind) {
        List<Template> out = new ArrayList<>();
        Path folder = folder(kind);
        if (!Files.isDirectory(folder)) {
            return out;
        }
        try (var stream = Files.list(folder)) {
            stream.filter(path -> path.getFileName().toString().endsWith(".json")).sorted(Comparator.comparing(Path::toString))
                    .forEach(path -> {
                        JsonObject json = read(path);
                        if (json != null) {
                            String file = path.getFileName().toString();
                            out.add(new Template(file.substring(0, file.length() - 5), path, json));
                        }
                    });
        } catch (IOException e) {
            JaamsWeaponryExMod.LOGGER.warn("Could not list the templates in {}", folder, e);
        }
        return out;
    }

    /** A new definition from a template: its JSON with the id and name given. */
    public static JsonObject make(Template template, String id, String name) {
        JsonObject json = template.json().deepCopy();
        json.addProperty("id", id);
        json.addProperty("display_name", name);
        return json;
    }

    public static boolean delete(Template template) {
        try {
            return Files.deleteIfExists(template.file());
        } catch (IOException e) {
            return false;
        }
    }

    @Nullable
    private static JsonObject read(Path file) {
        try {
            return DefinitionFiles.parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return null;
        }
    }

    /** "Frost Steel!" as "frost_steel". */
    public static String fileName(String name) {
        String out = name.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]+", "_").replaceAll("^_+|_+$", "");
        return out.isEmpty() ? "template" : out;
    }
}
