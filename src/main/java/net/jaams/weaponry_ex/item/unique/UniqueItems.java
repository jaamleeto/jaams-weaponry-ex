package net.jaams.weaponry_ex.item.unique;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.WeaponSpec;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;

/** The items of the unique weapons ({@link WeaponSpec#UNIQUE}): each Jaam's Weaponry's own item with a tier's numbers. */
public final class UniqueItems {

    private UniqueItems() {
    }

    @Nullable
    public static Item create(TierDefinition tier, WeaponSpec spec, Ingredient repair) {
        return switch (spec.name()) {
            case "rustic_whip" -> new TieredRusticWhipItem(tier, spec, repair);
            case "nunchaku" -> new TieredNunchakuItem(tier, spec, repair);
            case "bokken" -> new TieredBokkenItem(tier, spec, repair);
            case "tessen" -> new TieredTessenItem(tier, spec, repair);
            case "royal_sword" -> new TieredRoyalSwordItem(tier, spec, repair);
            case "royal_spear" -> new TieredRoyalSpearItem(tier, spec, repair);
            case "royal_rapier" -> new TieredRoyalRapierItem(tier, spec, repair);
            case "royal_axe" -> new TieredRoyalAxeItem(tier, spec, repair);
            case "giant_shuriken" -> new TieredGiantShurikenItem(tier, spec, repair);
            case "pronged_kunai" -> new TieredProngedKunaiItem(tier, spec, repair);
            case "hunters_boomerang" -> new TieredHuntersBoomerangItem(tier, spec, repair);
            case "war_pick" -> new TieredWarPickItem(tier, spec, repair);
            case "flint_hammer" -> new TieredFlintHammerItem(tier, spec, repair);
            case "flint_mallet" -> new TieredFlintMalletItem(tier, spec, repair);
            case "sharp_stone_blade" -> new TieredSharpStoneBladeItem(tier, spec, repair);
            case "short_bow" -> new TieredShortBowItem(tier, spec, repair);
            case "flat_bow" -> new TieredFlatBowItem(tier, spec, repair);
            case "compound_bow" -> new TieredCompoundBowItem(tier, spec, repair);
            case "hunters_bow" -> new TieredHuntersBowItem(tier, spec, repair);
            case "royal_bow" -> new TieredRoyalBowItem(tier, spec, repair);
            case "hunters_crossbow" -> new TieredHuntersCrossbowItem(tier, spec, repair);
            case "royal_crossbow" -> new TieredRoyalCrossbowItem(tier, spec, repair);
            case "great_crossbow" -> new TieredGreatCrossbowItem(tier, spec, repair);
            case "stake_crossbow" -> new TieredStakeCrossbowItem(tier, spec, repair);
            case "broom" -> new TieredBroomItem(tier, spec, repair);
            default -> null;
        };
    }
}
