package net.jaams.weaponry_ex.screen.widget;

import java.util.Locale;
import java.util.function.DoubleConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

/**
 * A number of a form: its name on the left and a text field on the right where the value is typed, selected, copied
 * and pasted like any text, so the value is exactly the one typed. It must be a number between {@code min} and
 * {@code max}: anything else turns the text red and is not applied (nothing is saved or exported with it) until it is
 * fixed. A valid value is applied with Enter or when the field loses the keyboard; while it has the keyboard, the mouse wheel over it steps it (one {@code step}; Shift, ten; Ctrl,
 * a tenth). Without the keyboard the wheel passes it by, so a form scrolls over its fields. Escape puts back the last
 * applied value.
 */
@OnlyIn(Dist.CLIENT)
public final class NumberField extends EditBox {
    private static final int TEXT = 0xE0E0E0;
    private static final int INVALID = 0xFF5555;

    private final Font font;
    private final Component label;
    private final int labelX;
    private final int labelWidth;
    private final double min;
    private final double max;
    private final double step;
    private final DoubleConsumer onChange;
    /** Shown at the right end of the field while it does not have the keyboard ("s", "t", "x"...). */
    private final String unit;
    private double number;

    public NumberField(int x, int y, int width, int height, Component label, double min, double max, double step, String unit,
            double initial, DoubleConsumer onChange) {
        this(Minecraft.getInstance().font, x, y, width, height, label, min, max, step, unit, initial, onChange);
    }

    private NumberField(Font font, int x, int y, int width, int height, Component label, double min, double max, double step,
            String unit, double initial, DoubleConsumer onChange) {
        super(font, x + labelRoom(font, label, width) + 1, y + 1, width - labelRoom(font, label, width) - 2, height - 2, label);
        this.font = font;
        this.label = label;
        this.labelX = x;
        this.labelWidth = labelRoom(font, label, width) - 4;
        this.min = min;
        this.max = max;
        this.step = step;
        this.onChange = onChange;
        this.number = initial;
        setMaxLength(24);
        setFilter(text -> text.chars().allMatch(c -> "0123456789.-+eE".indexOf(c) >= 0));
        setValue(format(initial, step));
        this.unit = unit.trim();
        setResponder(text -> setTextColor(color(text)));
        setTextColor(color(getValue()));
    }

    /**
     * The room of the name: the same share of every row (so the fields of a form line up in a column), at most what
     * keeps the field 44 pixels wide. A longer name is cut; its whole text is in the tooltip.
     */
    private static int labelRoom(Font font, Component label, int width) {
        return Math.max(0, Math.min(width * 9 / 20, width - 44));
    }

    public double number() {
        return number;
    }

    /** Sets the value without calling back. */
    public void setNumber(double value) {
        number = value;
        setValue(format(value, step));
    }

    public static String format(double number, double step) {
        if (step >= 1.0D && number == Math.rint(number)) {
            return Long.toString(Math.round(number));
        }
        String text = String.format(Locale.ROOT, step >= 0.1D ? "%.2f" : "%.3f", number);
        // 0.350 -> 0.35, 1.000 -> 1
        if (text.contains(".")) {
            text = text.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return text;
    }

    private int color(String text) {
        return valid(text) ? TEXT : INVALID;
    }

    /** Whether the text is a number within the range (whole, when the field counts in whole steps: ticks, levels...). */
    private boolean valid(String text) {
        Double value = parse(text);
        return value != null && value >= min - 1.0E-9D && value <= max + 1.0E-9D && (step < 1.0D || value == Math.rint(value));
    }

    /** Whether what is typed can be applied (else it is red and the last valid value stays). */
    public boolean isValid() {
        return valid(getValue());
    }

    private static Double parse(String text) {
        try {
            double value = Double.parseDouble(text.trim());
            return Double.isFinite(value) ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Applies what is typed when it is a number within the range; else it stays red and is not applied. */
    private void commit() {
        if (!valid(getValue())) {
            return;
        }
        Double value = parse(getValue());
        if (value.doubleValue() != number) {
            number = value;
            onChange.accept(number);
        }
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            commit();
            return true;
        }
        if (isFocused() && key == GLFW.GLFW_KEY_ESCAPE) {
            setValue(format(number, step));
            setFocused(false);
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void setFocused(boolean focused) {
        boolean was = isFocused();
        super.setFocused(focused);
        if (was && !focused) {
            // After the event that moved the keyboard away: the change may lay the editor out again.
            Minecraft.getInstance().tell(this::commit);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (!active || !visible || !isFocused() || !isMouseOver(mouseX, mouseY)) {
            return false;
        }
        double unitStep = step > 0 ? step : 1.0D;
        if (Screen.hasControlDown()) {
            unitStep /= 10.0D;
        } else if (Screen.hasShiftDown()) {
            unitStep *= 10.0D;
        }
        Double typed = parse(getValue());
        double next = (typed != null ? typed : number) + Math.signum(amount) * unitStep;
        next = Math.round(next / unitStep) * unitStep;
        next = Math.round(next * 1.0E4D) / 1.0E4D;
        next = Math.max(min, Math.min(max, next));
        setValue(format(next, Math.min(step, unitStep)));
        commit();
        return true;
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (labelWidth > 8) {
            net.jaams.weaponry_ex.screen.Vanilla.scrolling(graphics, font, label, labelX, getY() + (getHeight() - 8) / 2, labelWidth, active ? 0xE0E0E0 : 0x808080, false);
        }
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        if (!unit.isEmpty() && !isFocused()) {
            int unitX = getX() + getWidth() - 4 - font.width(unit);
            if (unitX > getX() + 4 + font.width(getValue())) {
                graphics.drawString(font, unit, unitX, getY() + (getHeight() - 8) / 2, 0x808080, false);
            }
        }
    }
}
