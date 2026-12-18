package net.jaams.weaponry_ex.data;

import java.util.ArrayList;
import java.util.List;

import net.minecraftforge.fml.ModList;

/**
 * When a definition is loaded. For one of Jaam's Weaponry's own tiers (or its addons') these decide whether the tier
 * exists at all: met, this mod registers it even when Jaam's Weaponry would not (copper without Copper Age Backport);
 * not met, the tier is not registered (not even by Jaam's Weaponry).
 */
public class Conditions {

    /** Each must hold: a mod installed ("required": true) or not installed ("required": false). */
    public List<ModCondition> mods = new ArrayList<>();

    /** At least one of these mods installed (empty: no such need). */
    public List<String> any_mods = new ArrayList<>();

    public boolean isEmpty() {
        return (mods == null || mods.isEmpty()) && (any_mods == null || any_mods.isEmpty());
    }

    public boolean matches() {
        return unmet().isEmpty();
    }

    /** What does not hold, as "modid" (needed), "!modid" (must not be installed) or "modA|modB" (one of them). */
    public List<String> unmet() {
        List<String> out = new ArrayList<>();
        if (mods != null) {
            for (ModCondition mod : mods) {
                if (mod != null && !mod.test()) {
                    out.add((mod.required ? "" : "!") + mod.modId());
                }
            }
        }
        if (any_mods != null && !any_mods.isEmpty()) {
            boolean one = false;
            List<String> named = new ArrayList<>();
            for (String id : any_mods) {
                if (id == null || id.isBlank()) {
                    continue;
                }
                named.add(id.trim());
                one |= ModList.get() != null && ModList.get().isLoaded(id.trim());
            }
            if (!named.isEmpty() && !one) {
                out.add(String.join("|", named));
            }
        }
        return out;
    }
}
