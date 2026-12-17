package net.jaams.weaponry_ex.screen.widget;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.screen.Vanilla;
import net.jaams.weaponry_ex.screen.layout.ConfigLayout;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * A category of the config screen, a vanilla button. A category under another is a narrower button indented under it
 * (the tree reads from the indentation, without lines). A category with others under it has an arrow before its name,
 * ▶ folded and ▼ open: a click on the arrow folds or unfolds it, and so does a click on the category already open. The
 * number of options changed in it (and under it) is at its right end; the open category is outlined, its name yellow.
 */
@OnlyIn(Dist.CLIENT)
public final class CategoryButton extends Button {
    /** How far a subcategory is indented (once, whatever its depth). */
    public static final int INDENT = 10;
    /** The width of the arrow's part of the button (at its left). */
    private static final int ARROW_W = 14;

    public final String name;
    public int depth;
    @Nullable
    public Boolean folded;
    public boolean open;
    public int changes;
    /** The colour of the number at the right end: yellow for changes, red for errors. */
    public int countColor = 0xFFFF55;
    /** Folds or unfolds what is under the category (its arrow); null for a category without others. */
    @Nullable
    public Runnable onToggle;

    public CategoryButton(String name, Component label, OnPress onPress) {
        super(0, 0, 10, ConfigLayout.CATEGORY_H, label, onPress, DEFAULT_NARRATION);
        this.name = name;
    }

    /** A click on the arrow folds or unfolds; anywhere else opens the category (see the screen). */
    @Override
    public void onClick(double mouseX, double mouseY) {
        if (folded != null && onToggle != null && mouseX < getX() + ARROW_W + 2) {
            onToggle.run();
            return;
        }
        super.onClick(mouseX, mouseY);
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        if (open) {
            graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), 0xFFFFFFFF);
        }
    }

    @Override
    public void renderString(GuiGraphics graphics, Font font, int color) {
        int textY = getY() + (getHeight() - 8) / 2;
        int left = getX() + 6;
        int right = getX() + getWidth() - 5;
        if (folded != null) {
            // The arrow before the name: a triangle drawn with the text's shadow, like vanilla's own.
            int cx = getX() + 3 + ARROW_W / 2;
            int cy = getY() + getHeight() / 2;
            int arrow = 0xFF000000 | (isHoveredOrFocused() && active ? 0xFFFFA0 : 0xE0E0E0);
            drawArrow(graphics, cx + 1, cy + 1, folded, 0xFF3F3F3F);
            drawArrow(graphics, cx, cy, folded, arrow);
            left = getX() + ARROW_W + 4;
        }
        if (changes > 0) {
            String count = String.valueOf(changes);
            right -= font.width(count);
            graphics.drawString(font, count, right, textY, countColor, true);
            right -= 4;
        }
        Vanilla.scrolling(graphics, font, getMessage(), left, textY, Math.max(0, right - left), open ? 0xFFFF55 : color, true);
    }

    /** ▶ (folded) or ▼ (open), 7 pixels across, centered on (cx, cy). */
    private static void drawArrow(GuiGraphics graphics, int cx, int cy, boolean folded, int color) {
        for (int i = 0; i < 4; i++) {
            if (folded) {
                graphics.fill(cx - 2 + i, cy - 3 + i, cx - 1 + i, cy + 4 - i, color);
            } else {
                graphics.fill(cx - 3 + i, cy - 2 + i, cx + 4 - i, cy - 1 + i, color);
            }
        }
    }
}
