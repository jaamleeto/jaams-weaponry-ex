package net.jaams.weaponry_ex.screen.widget;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.screen.Vanilla;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * A heading of a form (gold), with what it is about as its tooltip: the place of the notes that used to be grey lines
 * under the options. A small "?" after it says it has one. It takes no clicks.
 */
@OnlyIn(Dist.CLIENT)
public class HeadingWidget extends AbstractWidget {
    private final boolean help;

    public HeadingWidget(int x, int y, int width, int height, Component text, @Nullable Component help) {
        super(x, y, width, height, text);
        this.help = help != null && !help.getString().isEmpty();
        if (this.help) {
            setTooltip(Tooltip.create(text.copy().withStyle(ChatFormatting.YELLOW).append("\n")
                    .append(help.copy().withStyle(ChatFormatting.WHITE))));
        }
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        var font = Minecraft.getInstance().font;
        int textY = getY() + (height - font.lineHeight) / 2 + 1;
        int room = width - (help ? 10 : 0);
        Vanilla.scrolling(graphics, font, getMessage(), getX(), textY, room, 0xFFAA00, false);
        if (help) {
            int x = getX() + Math.min(room, font.width(getMessage())) + 3;
            graphics.drawString(font, "?", x, textY, isHovered() ? 0xFFFFFF : 0x707070, false);
        }
    }

    @Override
    protected boolean clicked(double mouseX, double mouseY) {
        return false;
    }

    @Override
    public void playDownSound(SoundManager sounds) {
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
