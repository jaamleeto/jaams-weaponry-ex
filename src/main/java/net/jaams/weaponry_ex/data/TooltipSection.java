package net.jaams.weaponry_ex.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.world.item.ItemStack;

/**
 * Lines added to the tooltip of the weapons: for every weapon of the file, and for one weapon. Each list can be written
 * again in other languages ("translations": {"es_es": [...]}); a language without its own lines shows the default ones.
 * A line may use "&" colour and format codes and %tier%, %id% and %material%; it is drawn in "color" (the tier's colour
 * when empty) until a code changes it.
 */
public class TooltipSection {

    public List<String> lines = new ArrayList<>();

    /** The lines in other languages, by language code ("es_es"). */
    public Map<String, List<String>> translations = new LinkedHashMap<>();

    /** The colour the lines start in ("#RRGGBB"); empty: the tier's colour. */
    public String color = "";

    /** Lines of one weapon, by weapon name ("katana"): after the lines of every weapon, or in their place. */
    public Map<String, WeaponLines> weapons = new LinkedHashMap<>();

    public List<String> exclude_items = new ArrayList<>();

    public List<String> only_items = new ArrayList<>();

    public static class WeaponLines {
        public List<String> lines = new ArrayList<>();

        public Map<String, List<String>> translations = new LinkedHashMap<>();

        /** Whether these lines take the place of the lines of every weapon. */
        public boolean replace = false;
    }

    public boolean appliesTo(String weapon, ItemStack stack) {
        return ItemFilters.included(only_items, exclude_items, weapon, stack);
    }

    /** The lines of one list in a language: its own lines in that language, else the default ones. */
    public static List<String> in(@Nullable List<String> lines, @Nullable Map<String, List<String>> translations,
            @Nullable String language) {
        if (language != null && translations != null) {
            List<String> own = translations.get(language);
            if (own != null && !own.isEmpty()) {
                return own;
            }
        }
        return lines == null ? List.of() : lines;
    }

    /** The lines a weapon shows in a language: those of every weapon (unless its own replace them), then its own. */
    public List<String> linesFor(@Nullable String weapon, @Nullable String language) {
        WeaponLines own = weapon == null || weapons == null ? null : weapons.get(weapon);
        List<String> out = new ArrayList<>();
        if (own == null || !own.replace) {
            out.addAll(in(lines, translations, language));
        }
        if (own != null) {
            out.addAll(in(own.lines, own.translations, language));
        }
        return out;
    }
}
