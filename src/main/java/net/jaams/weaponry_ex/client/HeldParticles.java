package net.jaams.weaponry_ex.client;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.data.HeldParticle;
import net.jaams.weaponry_ex.registry.TieredItems;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The particles of {@code fx.held_particle}: each client draws them around the hands of every player near holding such
 * a weapon (nothing goes over the network).
 */
@Mod.EventBusSubscriber(modid = JaamsWeaponryExMod.MODID, value = Dist.CLIENT)
public final class HeldParticles {

    private static final double RANGE = 32.0D;

    private HeldParticles() {
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (event.phase != TickEvent.Phase.END || level == null || minecraft.player == null || minecraft.isPaused()) {
            return;
        }
        for (Player player : level.players()) {
            if (player.distanceToSqr(minecraft.player) > RANGE * RANGE || player.isInvisible()) {
                continue;
            }
            boolean rightMain = player.getMainArm() == HumanoidArm.RIGHT;
            emit(level, player, player.getMainHandItem(), rightMain);
            emit(level, player, player.getOffhandItem(), !rightMain);
        }
    }

    private static void emit(ClientLevel level, Player player, ItemStack stack, boolean right) {
        if (stack.isEmpty()) {
            return;
        }
        TieredItems.ItemOwner owner = TieredItems.owner(stack);
        if (owner == null || owner.spec() == null || owner.tier().fx == null) {
            return;
        }
        HeldParticle held = owner.tier().fx.held_particle;
        SimpleParticleType type = held == null ? null : held.resolve();
        if (type == null) {
            return;
        }
        RandomSource random = player.getRandom();
        // A rate of 0.15 is a particle on 15 ticks of 100; 2.5 is two or three each tick.
        int count = (int) held.rate + (random.nextFloat() < held.rate - (int) held.rate ? 1 : 0);
        if (count <= 0) {
            return;
        }
        // The hand: beside the body, a little ahead, at the height of the waist.
        float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
        double side = right ? -0.38D : 0.38D;
        double x = player.getX() + Mth.cos(yaw) * side - Mth.sin(yaw) * 0.25D;
        double z = player.getZ() + Mth.sin(yaw) * side + Mth.cos(yaw) * 0.25D;
        double y = player.getY() + player.getBbHeight() * (player.isCrouching() ? 0.45D : 0.55D);
        double spread = Math.max(0.0F, Math.min(2.0F, held.spread));
        for (int i = 0; i < Math.min(count, 8); i++) {
            level.addParticle(type, x + (random.nextDouble() * 2.0D - 1.0D) * spread,
                    y + (random.nextDouble() * 2.0D - 1.0D) * spread, z + (random.nextDouble() * 2.0D - 1.0D) * spread,
                    0.0D, 0.01D, 0.0D);
        }
    }
}
