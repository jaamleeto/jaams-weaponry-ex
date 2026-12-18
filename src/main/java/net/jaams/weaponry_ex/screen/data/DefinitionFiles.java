package net.jaams.weaponry_ex.screen.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.diag.TierDiagnostics;
import net.jaams.weaponry_ex.diag.TierReport;
import net.jaams.weaponry_ex.diag.TierValidator;
import net.jaams.weaponry_ex.loader.TierLoader;

/**
 * The definition files the screens list and the editors change: the tiers ({@code config/jaams/weaponry_ex/tier}) and
 * the single weapons ({@code config/jaams/weaponry_ex/item}).
 *
 * <p>A file of the config folder is edited in place. A definition shipped inside a jar (another mod, a modpack) is read
 * only: saving it writes a copy with the same id to the config folder, which the loader reads first, so the copy wins
 * (an override); "Reset" deletes the copy and the jar's version is back after a restart.
 *
 * <p>Items are registered once, when the game starts, so whatever is saved here is used from the next start. The
 * screens compare each file with the JSON the game started with to say which ones are waiting for that restart.
 */
public final class DefinitionFiles {

    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** The two kinds of files, each in its own folder. */
    public enum Kind {
        TIER("jaams/weaponry_ex/tier"),
        ITEM("jaams/weaponry_ex/item");

        public final String configFolder;

        Kind(String configFolder) {
            this.configFolder = configFolder;
        }

        public boolean standalone() {
            return this == ITEM;
        }
    }

    /** Where a definition comes from. */
    public enum Origin {
        /** A file of the config folder, edited in place. */
        CONFIG,
        /** Shipped inside a jar, read only: saving writes an override to the config folder. */
        JAR,
        /** A jar's definition with a copy of the same id in the config folder. */
        OVERRIDDEN
    }

    /**
     * A definition as listed: its id, its JSON (a copy, safe to edit), where it comes from, the file in the config
     * folder (null for a jar's definition that has no override yet) and the JSON the game started with (null when it
     * was not read at startup: made after it).
     */
    public record Entry(Kind kind, String id, JsonObject json, Origin origin, @Nullable Path file,
            @Nullable String startupJson, String source) {

        public boolean editableInPlace() {
            return origin != Origin.JAR;
        }

        /**
         * Whether what is saved now differs from what the game started with in something only a restart changes (a new
         * file, its items, their durability...); the rest is applied while the game runs (see {@link LiveApply}).
         */
        public boolean needsRestart() {
            return startupJson == null || !LiveApply.restartChanges(kind, parse(startupJson), json).isEmpty();
        }

        /** The options that need a restart ("durability", "rarity"...); "id" for a file the game did not start with. */
        public List<String> restartChanges() {
            return startupJson == null ? List.of("id") : LiveApply.restartChanges(kind, parse(startupJson), json);
        }

        public String displayName() {
            String name = string(json, "display_name");
            return name.isBlank() ? id : name;
        }
    }

    private DefinitionFiles() {
    }

    /** The folder of a kind in the config folder (made when needed by {@link #save}). */
    public static Path folder(Kind kind) {
        return TierLoader.configCandidates(kind.configFolder).get(0);
    }

    /** Every definition of a kind: the config folder's files and the jars' (by id, a config file first). */
    public static List<Entry> list(Kind kind) {
        Map<String, String> startup = new LinkedHashMap<>();
        Map<String, String> jarJson = new LinkedHashMap<>();
        Map<String, String> jarSource = new LinkedHashMap<>();
        for (TierReport report : TierDiagnostics.reports()) {
            if (kindOf(report.source()) != kind) {
                continue;
            }
            String id = idOf(report);
            if (id.isEmpty() || forMissingMod(report)) {
                continue;
            }
            startup.putIfAbsent(id, report.rawJson());
            if (report.source().contains("!")) {
                jarJson.putIfAbsent(id, report.rawJson());
                jarSource.putIfAbsent(id, report.source().substring(0, report.source().indexOf('!')));
            }
        }

        Map<String, Entry> out = new LinkedHashMap<>();
        Path folder = folder(kind);
        if (Files.isDirectory(folder)) {
            List<Path> files = new ArrayList<>();
            try (var stream = Files.list(folder)) {
                stream.filter(path -> path.getFileName().toString().endsWith(".json")).forEach(files::add);
            } catch (IOException e) {
                JaamsWeaponryExMod.LOGGER.warn("Could not list {}", folder, e);
            }
            files.sort(Comparator.comparing(path -> path.getFileName().toString()));
            for (Path file : files) {
                JsonObject json = read(file);
                if (json == null) {
                    continue;
                }
                String id = string(json, "id");
                if (id.isBlank()) {
                    id = stem(file);
                }
                if (out.containsKey(id)) {
                    continue;
                }
                Origin origin = jarJson.containsKey(id) ? Origin.OVERRIDDEN : Origin.CONFIG;
                out.put(id, new Entry(kind, id, json, origin, file, startup.get(id), file.getFileName().toString()));
            }
        }
        for (Map.Entry<String, String> jar : jarJson.entrySet()) {
            if (out.containsKey(jar.getKey())) {
                continue;
            }
            JsonObject json = parse(jar.getValue());
            if (json != null) {
                out.put(jar.getKey(), new Entry(kind, jar.getKey(), json, Origin.JAR, null, jar.getValue(),
                        jarSource.get(jar.getKey())));
            }
        }
        return new ArrayList<>(out.values());
    }

    /** The JSON of a jar's definition (what "Reset" goes back to), or null when no jar has it. */
    @Nullable
    public static JsonObject jarVersion(Kind kind, String id) {
        for (TierReport report : TierDiagnostics.reports()) {
            if (kindOf(report.source()) == kind && report.source().contains("!") && id.equals(idOf(report))) {
                return parse(report.rawJson());
            }
        }
        return null;
    }

    /**
     * Writes a definition to the config folder as {@code <id>.json}. When it was renamed, the file under its old id
     * goes. Returns the file written, or null when it could not be written.
     */
    @Nullable
    public static Path save(Kind kind, JsonObject json, @Nullable String oldId) {
        String id = string(json, "id");
        if (!validId(id)) {
            return null;
        }
        Path folder = folder(kind);
        try {
            Files.createDirectories(folder);
            Path file = folder.resolve(id + ".json");
            Files.writeString(file, GSON.toJson(json) + "\n", StandardCharsets.UTF_8);
            if (oldId != null && !oldId.equals(id)) {
                Files.deleteIfExists(folder.resolve(oldId + ".json"));
            }
            return file;
        } catch (IOException e) {
            JaamsWeaponryExMod.LOGGER.error("Could not save {} '{}'", kind, id, e);
            return null;
        }
    }

    /** Deletes the config folder's file of a definition: a file of its own, or the override of a jar's. */
    public static boolean delete(Kind kind, String id) {
        try {
            return Files.deleteIfExists(folder(kind).resolve(id + ".json"));
        } catch (IOException e) {
            JaamsWeaponryExMod.LOGGER.error("Could not delete {} '{}'", kind, id, e);
            return false;
        }
    }

    /** The issues the loader would report for this JSON (the same checks as at startup). */
    public static TierReport validate(Kind kind, JsonObject json) {
        return TierValidator.parse(GSON.toJson(json), string(json, "id") + ".json", kind.standalone());
    }

    /** A new definition with every default of {@link TierDefinition}, enabled, under a free id. */
    public static JsonObject create(Kind kind, String id, String name, @Nullable String weapon) {
        TierDefinition defaults = new TierDefinition();
        defaults.id = id;
        defaults.display_name = name;
        defaults.weapon = weapon;
        JsonObject json = GSON.toJsonTree(defaults).getAsJsonObject();
        json.remove("example");
        // Sounds, particles and the right click: off until set, so a new file does not list their defaults.
        json.remove("fx");
        json.remove("on_use");
        // A cache of TierProperties, not an option of the file.
        if (json.has("properties") && json.get("properties").isJsonObject()) {
            json.getAsJsonObject("properties").remove("parsedColor");
        }
        if (kind.standalone()) {
            json.remove("name_overrides");
        }
        return json;
    }

    /** An id no definition of the kind uses yet: {@code base}, {@code base_2}, ... */
    public static String freeId(Kind kind, String base, List<Entry> entries) {
        String id = base;
        int n = 2;
        while (true) {
            String candidate = id;
            if (entries.stream().noneMatch(entry -> entry.id().equals(candidate))) {
                return id;
            }
            id = base + "_" + n++;
        }
    }

    public static boolean validId(String id) {
        return id != null && id.matches("[a-z0-9_.-]+") && !RESERVED_IDS.contains(id);
    }

    /** Ids this mod's own files already use ("base_katana", "presets/..."): a definition named so would replace them. */
    public static final java.util.Set<String> RESERVED_IDS = TierDefinition.RESERVED_IDS;

    // --------------------------------------------------------------------------------------------

    /** A tier of an addon of Jaam's Weaponry that is not installed: nothing to edit. */
    private static boolean forMissingMod(TierReport report) {
        JsonObject json = parse(report.rawJson());
        if (json == null || !json.has("base_mod") || !json.get("base_mod").isJsonPrimitive()
                || !json.get("base_mod").getAsBoolean()) {
            return false;
        }
        String namespace = string(json, "base_namespace").trim();
        return !namespace.isEmpty() && !net.minecraftforge.fml.ModList.get().isLoaded(namespace);
    }

    @Nullable
    private static Kind kindOf(String source) {
        String s = source.replace('\\', '/');
        if (s.contains("/items/") || s.startsWith("item/")) {
            return Kind.ITEM;
        }
        if (s.contains("/tiers/") || s.startsWith("tier/")) {
            return Kind.TIER;
        }
        return null;
    }

    private static String idOf(TierReport report) {
        if (!report.id().isEmpty()) {
            return report.id();
        }
        JsonObject json = parse(report.rawJson());
        return json == null ? "" : string(json, "id");
    }

    private static String stem(Path file) {
        String name = file.getFileName().toString();
        return name.substring(0, name.length() - ".json".length()).toLowerCase(Locale.ROOT);
    }

    @Nullable
    private static JsonObject read(Path file) {
        try {
            return parse(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return null;
        }
    }

    @Nullable
    public static JsonObject parse(String text) {
        try {
            JsonElement element = JsonParser.parseString(text);
            return element.isJsonObject() ? element.getAsJsonObject() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean same(String a, String b) {
        JsonObject x = parse(a);
        JsonObject y = parse(b);
        return x != null && x.equals(y);
    }

    // --------------------------------------------------------------------------------------------
    // Paths in a JSON ("properties.durability")
    // --------------------------------------------------------------------------------------------

    /** The value at a path; a number in it is a position in a list ("on_hit.status.0.effect"). */
    @Nullable
    public static JsonElement get(JsonObject root, String path) {
        JsonElement at = root;
        for (String part : path.split("\\.")) {
            if (at != null && at.isJsonArray() && part.matches("\\d+")) {
                int index = Integer.parseInt(part);
                at = index < at.getAsJsonArray().size() ? at.getAsJsonArray().get(index) : null;
                continue;
            }
            if (at == null || !at.isJsonObject()) {
                return null;
            }
            at = at.getAsJsonObject().get(part);
        }
        return at;
    }

    /** The list at a path, made when missing. */
    public static com.google.gson.JsonArray array(JsonObject root, String path) {
        JsonElement value = get(root, path);
        if (value != null && value.isJsonArray()) {
            return value.getAsJsonArray();
        }
        com.google.gson.JsonArray made = new com.google.gson.JsonArray();
        set(root, path, made);
        return made;
    }

    public static String string(JsonObject root, String path) {
        JsonElement value = get(root, path);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    public static double number(JsonObject root, String path, double fallback) {
        JsonElement value = get(root, path);
        try {
            return value != null && value.isJsonPrimitive() ? value.getAsDouble() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    public static boolean bool(JsonObject root, String path, boolean fallback) {
        JsonElement value = get(root, path);
        return value != null && value.isJsonPrimitive() ? value.getAsBoolean() : fallback;
    }

    /** The object at a path, made (with those above it) when missing. */
    public static JsonObject object(JsonObject root, String path) {
        JsonObject at = root;
        JsonElement cursor = root;
        for (String part : path.split("\\.")) {
            if (cursor.isJsonArray() && part.matches("\\d+") && Integer.parseInt(part) < cursor.getAsJsonArray().size()
                    && cursor.getAsJsonArray().get(Integer.parseInt(part)).isJsonObject()) {
                cursor = cursor.getAsJsonArray().get(Integer.parseInt(part));
                at = cursor.getAsJsonObject();
                continue;
            }
            JsonElement next = at.get(part);
            if (next != null && next.isJsonArray()) {
                // A list: the next part is a position in it.
                cursor = next;
                continue;
            }
            if (next == null || !next.isJsonObject()) {
                JsonObject made = new JsonObject();
                at.add(part, made);
                next = made;
            }
            at = next.getAsJsonObject();
            cursor = at;
        }
        return at;
    }

    public static void set(JsonObject root, String path, @Nullable JsonElement value) {
        int dot = path.lastIndexOf('.');
        JsonObject parent = dot < 0 ? root : object(root, path.substring(0, dot));
        String key = dot < 0 ? path : path.substring(dot + 1);
        if (value == null) {
            parent.remove(key);
        } else {
            parent.add(key, value);
        }
    }
}
