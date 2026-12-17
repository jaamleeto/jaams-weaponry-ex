package net.jaams.weaponry_ex.data;

import java.util.Locale;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.registry.TieredItems;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The right click of a weapon ({@code on_use}, see {@link UseAbility}). The event comes on both sides: the client takes
 * the click (the arm swings, the weapon's own use is skipped) and the server does the ability, puts the item on its
 * cooldown (sent to the client, which shades the item) and wears it.
 */
public final class TierAbilities {

    private TierAbilities() {
    }

    @SubscribeEvent
    public static void onRightClick(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        TieredItems.ItemOwner owner = TieredItems.owner(stack);
        if (owner == null || owner.spec() == null) {
            return;
        }
        UseAbility use = owner.tier().on_use;
        if (use == null || !use.applies(owner.spec().name(), stack) || use.sneak && !player.isShiftKeyDown()
                || player.getCooldowns().isOnCooldown(stack.getItem())) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide()));
        if (player.level().isClientSide()) {
            return;
        }
        perform(use, owner.tier(), player, stack);
        if (use.cooldown > 0) {
            player.getCooldowns().addCooldown(stack.getItem(), use.cooldown);
        }
        player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
        InteractionHand hand = event.getHand();
        if (use.durability_cost > 0 && !player.getAbilities().instabuild && stack.isDamageableItem()) {
            stack.hurtAndBreak(use.durability_cost, player, broken -> broken.broadcastBreakEvent(hand));
        }
    }

    private static void perform(UseAbility use, TierDefinition tier, Player player, ItemStack stack) {
        Vec3 look = player.getLookAngle();
        float power = Math.max(0.0F, Math.min(10.0F, use.power));
        switch (use.kind()) {
            case "leap" -> {
                Vec3 flat = new Vec3(look.x, 0.0D, look.z);
                flat = flat.lengthSqr() < 1.0E-4D ? Vec3.ZERO : flat.normalize().scale(0.7D * power);
                player.setDeltaMovement(flat.x, 0.55D + 0.25D * power, flat.z);
                player.hurtMarked = true;
                player.resetFallDistance();
            }
            case "projectile" -> projectile(use, player, look, power);
            case "shockwave" -> shockwave(use, tier, player, stack, power);
            case "heal" -> player.heal(Math.max(0.0F, use.heal));
            case "effect" -> {
                ResourceLocation id = ResourceLocation.tryParse(use.effect == null ? "" : use.effect.trim());
                MobEffect effect = id == null ? null : ForgeRegistries.MOB_EFFECTS.getValue(id);
                if (effect != null) {
                    player.addEffect(new MobEffectInstance(effect, Math.max(1, use.duration), Math.max(0, use.amplifier)));
                }
            }
            default -> {
                // Dash: along the ground where the player looks; a little up so it does not catch on the ground.
                Vec3 flat = new Vec3(look.x, 0.0D, look.z);
                flat = flat.lengthSqr() < 1.0E-4D ? Vec3.ZERO : flat.normalize().scale(1.2D * power);
                player.setDeltaMovement(flat.x, Math.max(player.getDeltaMovement().y, 0.1D), flat.z);
                player.hurtMarked = true;
                player.resetFallDistance();
            }
        }
        if (use.sound != null) {
            use.sound.play(player);
        }
        particles(use.particle, player);
    }

    private static void projectile(UseAbility use, Player player, Vec3 look, float power) {
        String written = use.projectile == null || use.projectile.isBlank() ? "minecraft:arrow" : use.projectile.trim();
        ResourceLocation id = ResourceLocation.tryParse(written.toLowerCase(Locale.ROOT));
        EntityType<?> type = id == null ? null : ForgeRegistries.ENTITY_TYPES.getValue(id);
        Entity made = type == null ? null : type.create(player.level());
        if (!(made instanceof Projectile projectile)) {
            JaamsWeaponryExMod.LOGGER.warn("on_use: '{}' is not a projectile, nothing is shot", written);
            if (made != null) {
                made.discard();
            }
            return;
        }
        projectile.setOwner(player);
        Vec3 eye = player.getEyePosition();
        projectile.setPos(eye.x + look.x * 0.5D, eye.y - 0.1D + look.y * 0.5D, eye.z + look.z * 0.5D);
        float speed = 1.6F * Math.max(0.1F, power);
        if (projectile instanceof AbstractHurtingProjectile hurting) {
            // Fireballs and skulls speed up by their power every tick.
            double push = 0.1D * Math.max(0.1F, power);
            hurting.xPower = look.x * push;
            hurting.yPower = look.y * push;
            hurting.zPower = look.z * push;
            hurting.setDeltaMovement(look.scale(0.5D * power));
        } else {
            projectile.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, speed, 1.0F);
        }
        if (projectile instanceof AbstractArrow arrow) {
            // It is not an arrow of the inventory: it cannot be picked up (no free arrows).
            arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            // An arrow deals its base damage times its speed: this lands about "damage".
            arrow.setBaseDamage(Math.max(0.0F, use.damage) / speed);
        }
        player.level().addFreshEntity(projectile);
    }

    private static void shockwave(UseAbility use, TierDefinition tier, Player player, ItemStack stack, float power) {
        double radius = Math.max(0.5D, Math.min(16.0D, use.radius));
        for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(radius), entity -> entity != player && entity.isAlive()
                        && !entity.isAlliedTo(player) && entity.distanceToSqr(player) <= radius * radius)) {
            if (use.damage > 0.0F) {
                target.hurt(player.damageSources().playerAttack(player), use.damage);
            }
            target.knockback(0.6D * Math.max(0.1F, power), player.getX() - target.getX(), player.getZ() - target.getZ());
            // What a hit with the weapon does, on each one reached.
            TierHitEffects.apply(tier.on_hit, target, player, stack, false);
        }
    }

    private static void particles(String particle, Player player) {
        if (particle == null || particle.isBlank() || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(particle.trim().toLowerCase(Locale.ROOT));
        ParticleType<?> type = id == null ? null : ForgeRegistries.PARTICLE_TYPES.getValue(id);
        if (type instanceof SimpleParticleType simple) {
            level.sendParticles(simple, player.getX(), player.getY() + player.getBbHeight() * 0.5D, player.getZ(), 16,
                    0.4D, 0.4D, 0.4D, 0.05D);
        }
    }
}
