package net.jaams.weaponry_ex.data;

import javax.annotation.Nullable;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Particles around the weapon while it is held ({@code fx.held_particle}), drawn by each client for every player near:
 *
 * <pre>
 * { "particle": "minecraft:end_rod", "rate": 0.15, "spread": 0.25 }
 * </pre>
 *
 * {@code rate} is how many appear each tick (0.15: about three a second); only particles that need nothing more than
 * their name fit ({@code minecraft:end_rod}, {@code minecraft:flame}, {@code minecraft:enchant}...).
 */
public class HeldParticle {

    public String particle;

    public float rate = 0.15F;

    public float spread = 0.25F;

    public boolean isSet() {
        return particle != null && !particle.isBlank() && rate > 0.0F;
    }

    @Nullable
    public SimpleParticleType resolve() {
        if (!isSet()) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(particle.trim().toLowerCase(java.util.Locale.ROOT));
        ParticleType<?> type = id == null ? null : ForgeRegistries.PARTICLE_TYPES.getValue(id);
        return type instanceof SimpleParticleType simple ? simple : null;
    }
}
