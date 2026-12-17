package net.jaams.weaponry_ex.data;

/**
 * The sounds and particles of a definition ({@code fx}), beyond the effects of a hit:
 *
 * <pre>
 * "fx": {
 *     "hit_sound":   { "sound": "minecraft:block.amethyst_block.hit", "pitch": 1.4 },     every hit
 *     "crit_sound":  { "sound": "minecraft:block.amethyst_block.chime" },                a critical hit (in place of the hit's)
 *     "kill_sound":  { "sound": "minecraft:block.amethyst_cluster.break" },              a kill with it
 *     "equip_sound": { "sound": "minecraft:item.armor.equip_chain", "volume": 0.6 },     taken in the main hand
 *     "held_particle": { "particle": "minecraft:end_rod", "rate": 0.1, "spread": 0.3 }   around it while held
 * }
 * </pre>
 *
 * Particles on a hit, a critical hit or a kill are the {@code particle} effect of {@code on_hit}, {@code on_crit} and
 * {@code on_kill}.
 */
public class TierFx {

    public SoundSpec hit_sound = new SoundSpec();

    public SoundSpec crit_sound = new SoundSpec();

    public SoundSpec kill_sound = new SoundSpec();

    public SoundSpec equip_sound = new SoundSpec();

    public HeldParticle held_particle = new HeldParticle();
}
