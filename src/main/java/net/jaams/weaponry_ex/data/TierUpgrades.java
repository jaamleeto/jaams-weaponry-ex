package net.jaams.weaponry_ex.data;

import java.util.Locale;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.loader.TierLoader;
import net.jaams.weaponry_ex.pack.BaseLang;

/**
 * Upgrades at the smithing table from another tier of this mod: {@code base_tier} names a tier of Jaam's Weaponry
 * ("diamond") or one of the definitions here, as {@code "jaams_weaponry_ex:frost"}, {@code "ex:frost"} or just
 * {@code "frost"} when the base mod has no tier of that name. The weapons of that tier are then the base of the upgrade.
 */
public final class TierUpgrades {

    private TierUpgrades() {
    }

    /** The id of the definition {@code base_tier} names, or null when it names a tier of the base mod. */
    @Nullable
    public static String extendedTier(@Nullable String baseTier) {
        if (baseTier == null || baseTier.isBlank()) {
            return null;
        }
        String value = baseTier.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith(JaamsWeaponryExMod.MODID + ":")) {
            return value.substring(JaamsWeaponryExMod.MODID.length() + 1);
        }
        if (value.startsWith("ex:")) {
            return value.substring(3);
        }
        if (BaseLang.registeredTiers().contains(value)) {
            return null;
        }
        for (TierDefinition def : TierLoader.getTiers()) {
            if (!def.standalone && value.equals(def.id)) {
                return value;
            }
        }
        return null;
    }

    /** The definition named, when it is loaded. */
    @Nullable
    public static TierDefinition definition(@Nullable String baseTier) {
        String id = extendedTier(baseTier);
        if (id == null) {
            return null;
        }
        for (TierDefinition def : TierLoader.getTiers()) {
            if (!def.standalone && id.equals(def.id)) {
                return def;
            }
        }
        return null;
    }
}
