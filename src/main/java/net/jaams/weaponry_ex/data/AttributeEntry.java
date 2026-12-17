package net.jaams.weaponry_ex.data;

import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * An attribute the weapon gives while it is held, in {@code attributes} (every weapon) or
 * {@code weapon_stats.<weapon>.attributes}:
 *
 * <pre>
 * { "attribute": "forge:entity_reach", "amount": 1.0, "operation": "addition", "slot": "mainhand" }
 * </pre>
 *
 * {@code operation} is {@code addition}, {@code multiply_base} or {@code multiply_total}; {@code slot} is
 * {@code mainhand} or {@code offhand}. Read from the definition while the game runs, so a change is used without a
 * restart.
 */
public class AttributeEntry {

    public String attribute;

    public double amount;

    public String operation = "addition";

    public String slot = "mainhand";

    @Nullable
    public AttributeModifier.Operation operation() {
        String value = operation == null ? "addition" : operation.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "addition", "add" -> AttributeModifier.Operation.ADDITION;
            case "multiply_base" -> AttributeModifier.Operation.MULTIPLY_BASE;
            case "multiply_total" -> AttributeModifier.Operation.MULTIPLY_TOTAL;
            default -> null;
        };
    }

    @Nullable
    public EquipmentSlot slot() {
        String value = slot == null ? "mainhand" : slot.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "mainhand" -> EquipmentSlot.MAINHAND;
            case "offhand" -> EquipmentSlot.OFFHAND;
            default -> null;
        };
    }
}
