package net.jaams.weaponry_ex.data;

import java.util.ArrayList;
import java.util.List;

/**
 * Loot tables a weapon of the tier is added to, in {@code loot}:
 *
 * <pre>
 * { "tables": ["minecraft:chests/simple_dungeon"], "chance": 0.1, "weapons": ["*"], "damage_min": 0.2, "damage_max": 0.8 }
 * </pre>
 *
 * The weapon comes worn by {@code damage_min} to {@code damage_max} of its durability (0 is new). Used from the next
 * {@code /reload}.
 */
public class LootRule {

    public boolean enabled = true;

    public List<String> tables = new ArrayList<>();

    public float chance = 0.1F;

    public List<String> weapons = new ArrayList<>(List.of("*"));

    public float damage_min = 0.0F;

    public float damage_max = 0.0F;
}
