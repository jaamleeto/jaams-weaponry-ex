package net.jaams.weaponry_ex.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The recipe of one weapon of its own, in {@code weapon_recipes}, in place of the one the tier's recipe type makes:
 *
 * <pre>
 * "weapon_recipes": {
 *     "katana": {
 *         "type": "shaped",                     shaped, shapeless, smithing or none (no recipe at all)
 *         "grid": ["", "", "@raw",              the crafting grid, row by row: an item, "#a:tag", "" (empty), or
 *                  "", "@raw", "",              "@raw" (the tier's material), "@double" and "@heavy" (its two
 *                  "minecraft:stick", "", ""],  material items; the material for a single weapon file)
 *         "count": 1,
 *         "template": "minecraft:netherite_upgrade_smithing_template",   smithing: the three slots
 *         "base": "jaams_weaponry:diamond_katana",
 *         "addition": "@raw"
 *     }
 * }
 * </pre>
 *
 * A shaped recipe keeps its shape where it was put in the grid, with the empty rows and columns around it cut off
 * (so it can be made anywhere in the grid, as vanilla recipes are).
 */
public class WeaponRecipe {

    public static final List<String> TYPES = List.of("shaped", "shapeless", "smithing", "none");

    public String type = "shaped";

    public List<String> grid = new ArrayList<>();

    public int count = 1;

    public String template;

    public String base;

    public String addition;

    public String kind() {
        String value = type == null ? "shaped" : type.trim().toLowerCase(Locale.ROOT);
        return TYPES.contains(value) ? value : "shaped";
    }

    /** The cell of the grid (0 to 8), "" when empty or missing. */
    public String cell(int index) {
        if (grid == null || index >= grid.size() || grid.get(index) == null) {
            return "";
        }
        return grid.get(index).trim();
    }

    public boolean empty() {
        for (int i = 0; i < 9; i++) {
            if (!cell(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }
}
