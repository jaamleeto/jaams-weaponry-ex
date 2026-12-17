package net.jaams.weaponry_ex.screen.widget;

import java.util.function.IntConsumer;
import java.util.function.Supplier;

import net.jaams.weaponry_ex.screen.Vanilla;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** A slot of a crafting grid in a form: shows what it holds; left click picks, right click empties. */
@OnlyIn(Dist.CLIENT)
public class GridSlot extends AbstractWidget {

    /** How a value is drawn in the slot (16 x 16 at x, y). */
    public interface Drawer {
        void draw(GuiGraphics graphics, String value, int x, int y);
    }

    private final Supplier<String> value;
    private final Drawer drawer;
    private final IntConsumer press;
    private String shown = "";

    public GridSlot(int x, int y, int size, Supplier<String> value, Drawer drawer, IntConsumer press) {
        super(x, y, size, size, Component.empty());
        this.value = value;
        this.drawer = drawer;
        this.press = press;
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        String now = value.get();
        if (!now.equals(shown)) {
            shown = now;
            setTooltip(now.isEmpty() ? Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.grid.empty"))
                    : Tooltip.create(Component.literal(now).append("\n").append(Component.translatable("screen.jaams_weaponry_ex.grid.hint"))));
        }
        Vanilla.entityBox(graphics, getX(), getY(), getX() + width, getY() + height);
        graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1, 0xFF8B8B8B);
        drawer.draw(graphics, now, getX() + 1, getY() + 1);
        if (isHovered()) {
            graphics.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1, 0x60FFFFFF);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (active && visible && (button == 0 || button == 1) && isMouseOver(mouseX, mouseY)) {
            playDownSound(net.minecraft.client.Minecraft.getInstance().getSoundManager());
            press.accept(button);
            return true;
        }
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
