package net.jaams.weaponry_ex.data;

import java.util.ArrayList;
import java.util.List;

/**
 * Mobs that may spawn holding a weapon of the tier, in {@code spawn}:
 *
 * <pre>
 * { "entities": ["minecraft:zombie", "#minecraft:skeletons"], "chance": 0.05, "weapons": ["*"], "drop_chance": 0.085 }
 * </pre>
 *
 * A mob that already holds something keeps it. Read while the game runs.
 */
public class SpawnRule {

    public boolean enabled = true;

    public List<String> entities = new ArrayList<>();

    public float chance = 0.05F;

    public List<String> weapons = new ArrayList<>(List.of("*"));

    public float drop_chance = 0.085F;
}
