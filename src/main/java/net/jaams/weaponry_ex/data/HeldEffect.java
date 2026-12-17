package net.jaams.weaponry_ex.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.world.item.ItemStack;

/**
 * An effect the holder has while holding the weapon, in {@code while_held}, kept on as long as it is held:
 *
 * <pre>
 * { "effect": "minecraft:speed", "amplifier": 0, "slot": "mainhand", "particles": false, "icon": true }
 * </pre>
 *
 * {@code slot} is {@code mainhand}, {@code offhand} or {@code either}. {@code only_items} and {@code exclude_items}
 * pick the weapons of the tier, as for the effects on a hit.
 */
public class HeldEffect {

    public boolean enabled = true;

    public String effect = "minecraft:speed";

    public int amplifier = 0;

    public String slot = "mainhand";

    public boolean particles = false;

    public boolean icon = true;

    public boolean show_tooltip = true;

    public List<String> only_items = new ArrayList<>();

    public List<String> exclude_items = new ArrayList<>();

    public boolean applies(String weapon, ItemStack stack) {
        return ItemFilters.included(only_items, exclude_items, weapon, stack);
    }

    /** Whether holding it in that hand counts. */
    public boolean inHand(boolean mainHand) {
        String value = slot == null ? "mainhand" : slot.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "offhand" -> !mainHand;
            case "either", "any" -> true;
            default -> mainHand;
        };
    }
}
