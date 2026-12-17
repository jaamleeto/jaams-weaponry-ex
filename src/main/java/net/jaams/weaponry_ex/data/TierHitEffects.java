package net.jaams.weaponry_ex.data;

import java.util.ArrayList;
import java.util.List;

import net.jaams.weaponry_ex.registry.TieredItems;

import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public final class TierHitEffects {

    private TierHitEffects() {
    }

    public static List<HitEffectRef> eligible(TierDefinition tier, ItemStack stack) {
        return tier == null ? new ArrayList<>() : eligible(tier.on_hit, stack);
    }

    /** The effects of one trigger (on_hit, on_kill, on_crit) that are on and apply to the weapon. */
    public static List<HitEffectRef> eligible(OnHit trigger, ItemStack stack) {
        List<HitEffectRef> refs = new ArrayList<>();
        if (trigger == null || (isMaterial(stack) && !trigger.affect_materials)) {
            return refs;
        }
        String weapon = weaponOf(stack);
        for (HitEffectRef ref : trigger.entries()) {
            HitEffect effect = ref.effect();
            if (effect == null || !effect.enabled) {
                continue;
            }
            if (!effect.applies(weapon, stack)) {
                continue;
            }
            refs.add(ref);
        }
        return refs;
    }

    public static boolean isMaterial(ItemStack stack) {
        TieredItems.ItemOwner owner = TieredItems.owner(stack);
        return owner != null && owner.spec() == null;
    }

    public static void apply(TierDefinition tier, LivingEntity target, LivingEntity attacker, ItemStack stack) {
        if (tier == null || target == null || target.isRemoved()) {
            return;
        }
        // A critical hit (marked by TierTriggers when the game decided it): the effects only for one, and the old
        // "on_crit" ones, on top.
        boolean critical = TierTriggers.wasCritical(attacker);
        apply(tier.on_hit, target, attacker, stack, critical);
        if (critical) {
            apply(tier.on_crit, target, attacker, stack);
        }
        // The sound of the hit: a critical hit's own when it has one.
        if (tier.fx != null && attacker != null) {
            SoundSpec sound = critical && tier.fx.crit_sound != null && tier.fx.crit_sound.isSet() ? tier.fx.crit_sound
                    : tier.fx.hit_sound;
            if (sound != null) {
                sound.play(target);
            }
        }
    }

    /** The effects of one trigger, each rolled for its chance. */
    public static void apply(OnHit trigger, LivingEntity target, LivingEntity attacker, ItemStack stack) {
        apply(trigger, target, attacker, stack, true);
    }

    /** The same; the effects only for a critical hit are left out when {@code critical} is false. */
    public static void apply(OnHit trigger, LivingEntity target, LivingEntity attacker, ItemStack stack, boolean critical) {
        if (trigger == null || target == null) {
            return;
        }
        RandomSource random = attacker != null ? attacker.getRandom() : target.getRandom();
        float strength = strengthOf(attacker);
        for (HitEffectRef ref : eligible(trigger, stack)) {
            HitEffect effect = ref.effect();
            if (!effect.allowsStrength(strength) || effect.critical_only && !critical) {
                continue;
            }
            if (effect.rolls(random)) {
                effect.apply(target, attacker, random);
            }
        }
    }

    public static float strengthOf(@Nullable LivingEntity attacker) {
        if (attacker instanceof Player player) {
            return player.getAttackStrengthScale(0.5F);
        }
        return HitEffect.MAX_STRENGTH;
    }

    public static String weaponOf(ItemStack stack) {
        TieredItems.ItemOwner owner = TieredItems.owner(stack);
        WeaponSpec spec = owner == null ? null : owner.spec();
        return spec == null ? null : spec.name();
    }
}
