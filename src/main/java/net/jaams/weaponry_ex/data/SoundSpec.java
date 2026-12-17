package net.jaams.weaponry_ex.data;

import javax.annotation.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * A sound of a definition (in {@code fx} and {@code on_use}), heard by everyone near:
 *
 * <pre>
 * { "sound": "minecraft:block.amethyst_block.chime", "volume": 1.0, "pitch": 1.2, "pitch_variation": 0.1 }
 * </pre>
 */
public class SoundSpec {

    public String sound;

    public float volume = 1.0F;

    public float pitch = 1.0F;

    /** How far the pitch may go up or down each time, so a sound heard often does not grate. */
    public float pitch_variation = 0.1F;

    public boolean isSet() {
        return sound != null && !sound.isBlank();
    }

    @Nullable
    public SoundEvent resolve() {
        if (!isSet()) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(sound.trim().toLowerCase(java.util.Locale.ROOT));
        return id == null ? null : ForgeRegistries.SOUND_EVENTS.getValue(id);
    }

    /** Plays it at an entity, on the server (everyone near hears it). */
    public void play(Entity at) {
        if (at.level().isClientSide()) {
            return;
        }
        SoundEvent event = resolve();
        if (event == null) {
            return;
        }
        float variation = Math.max(0.0F, pitch_variation);
        float played = Math.max(0.5F, Math.min(2.0F, pitch + (at.level().getRandom().nextFloat() * 2.0F - 1.0F) * variation));
        at.level().playSound(null, at.getX(), at.getY(), at.getZ(), event, SoundSource.PLAYERS,
                Math.max(0.0F, Math.min(4.0F, volume)), played);
    }
}
