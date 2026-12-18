package net.jaams.weaponry_ex.screen;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The look of the vanilla options screens for the mod's screens: the dirt behind the header and the footer, the darker
 * dirt of a list with its shadows, and the game's own toasts for feedback.
 */
@OnlyIn(Dist.CLIENT)
public final class Vanilla {
    private Vanilla() {
    }

    /** The darker dirt of a vanilla list between {@code top} and {@code bottom}, with the 4 pixel shadows at its edges. */
    public static void inset(GuiGraphics graphics, int left, int top, int right, int bottom) {
        graphics.setColor(0.125F, 0.125F, 0.125F, 1.0F);
        graphics.blit(Screen.BACKGROUND_LOCATION, left, top, right - left, bottom - top, left, top, right - left, bottom - top,
                32, 32);
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        graphics.fillGradient(left, top, right, top + 4, 0xFF000000, 0x00000000);
        graphics.fillGradient(left, bottom - 4, right, bottom, 0x00000000, 0xFF000000);
    }

    /** A box inside a list: a darker panel with a thin bevel, like the vanilla selection boxes. */
    public static void box(GuiGraphics graphics, int left, int top, int right, int bottom) {
        graphics.fill(left, top, right, bottom, 0x90000000);
        graphics.renderOutline(left, top, right - left, bottom - top, 0xFF000000);
        graphics.fill(left + 1, top + 1, right - 1, top + 2, 0x18FFFFFF);
    }

    /**
     * The text cut to {@code width} pixels, ending in "…" when it is cut: what every line of the screens is drawn
     * through, so a long translation never runs over a button or out of its box.
     */
    public static net.minecraft.util.FormattedCharSequence fit(net.minecraft.client.gui.Font font,
            net.minecraft.network.chat.FormattedText text, int width) {
        if (width <= 0) {
            return net.minecraft.util.FormattedCharSequence.EMPTY;
        }
        if (font.width(text) <= width) {
            return Language.getInstance().getVisualOrder(text);
        }
        int dots = font.width("…");
        net.minecraft.network.chat.FormattedText cut = font.substrByWidth(text, Math.max(0, width - dots));
        return Language.getInstance().getVisualOrder(
                net.minecraft.network.chat.FormattedText.composite(cut, net.minecraft.network.chat.FormattedText.of("…")));
    }

    public static String fit(net.minecraft.client.gui.Font font, String text, int width) {
        if (font.width(text) <= width) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }

    /** A title centred over the screen, cut to the room between {@code left} and {@code right} pixels. */
    public static void title(GuiGraphics graphics, net.minecraft.client.gui.Font font, Component title, int centre, int y,
            int room) {
        net.minecraft.util.FormattedCharSequence shown = fit(font, title, room);
        graphics.drawString(font, shown, centre - font.width(shown) / 2, y, 0xFFFFFF, true);
    }

    /**
     * Ends a model (an entity or a big item) drawn in a box: what it drew is sent now and the depth buffer cleared, so
     * the buttons, icons and texts drawn after it always go over it, never under the model's nearer pixels.
     */
    public static void endModel(GuiGraphics graphics) {
        graphics.flush();
        com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    /**
     * Sets the grey hint of a text field cut to the field's inner width ("…" at the end): the game draws a hint
     * without cutting it, so a long one ran out of the box and over what is beside it.
     */
    public static void hint(net.minecraft.client.gui.components.EditBox box, Component hint) {
        net.minecraft.client.gui.Font font = Minecraft.getInstance().font;
        int room = Math.max(8, box.getInnerWidth());
        String text = hint.getString();
        box.setHint(font.width(text) <= room ? hint : Component.literal(fit(font, text, room)).withStyle(hint.getStyle()));
    }

    /**
     * A line of text in {@code width} pixels: drawn as it is when it fits; when it does not, it slides slowly from its
     * start to its end and back (as the game's buttons do with long names), so all of it can be read.
     */
    public static void scrolling(GuiGraphics graphics, net.minecraft.client.gui.Font font, net.minecraft.network.chat.FormattedText text,
            int x, int y, int width, int color, boolean shadow) {
        net.minecraft.util.FormattedCharSequence line = Language.getInstance().getVisualOrder(text);
        int textWidth = font.width(line);
        if (width <= 0) {
            return;
        }
        if (textWidth <= width) {
            graphics.drawString(font, line, x, y, color, shadow);
            return;
        }
        int overflow = textWidth - width;
        double seconds = net.minecraft.Util.getMillis() / 1000.0D;
        double period = Math.max(overflow * 0.5D, 3.0D);
        double phase = Math.sin(Math.PI / 2.0D * Math.cos(Math.PI * 2.0D * seconds / period)) / 2.0D + 0.5D;
        int offset = (int) Math.round(phase * overflow);
        scissor(graphics, x, y - 1, x + width, y + font.lineHeight + 1);
        graphics.drawString(font, line, x - offset, y, color, shadow);
        graphics.disableScissor();
    }

    /**
     * A scissor over a box given where things are drawn now: the scissor itself is in screen coordinates, so a box in a
     * moved (scrolled) drawing is moved the same way first. Without it, text sliding in a scrolled view vanished.
     */
    public static void scissor(GuiGraphics graphics, int left, int top, int right, int bottom) {
        org.joml.Matrix4f pose = graphics.pose().last().pose();
        org.joml.Vector3f a = pose.transformPosition(new org.joml.Vector3f(left, top, 0.0F));
        org.joml.Vector3f b = pose.transformPosition(new org.joml.Vector3f(right, bottom, 0.0F));
        graphics.enableScissor((int) Math.floor(Math.min(a.x(), b.x())), (int) Math.floor(Math.min(a.y(), b.y())),
                (int) Math.ceil(Math.max(a.x(), b.x())), (int) Math.ceil(Math.max(a.y(), b.y())));
    }

    /**
     * A line centred between {@code left} and {@code right}: as it is when it fits, sliding inside that room when it
     * does not (never over what is beside it).
     */
    public static void centered(GuiGraphics graphics, net.minecraft.client.gui.Font font, net.minecraft.network.chat.FormattedText text,
            int left, int right, int y, int color, boolean shadow) {
        int room = Math.max(0, right - left);
        int textWidth = font.width(text);
        if (textWidth <= room) {
            scrolling(graphics, font, text, left + (room - textWidth) / 2, y, textWidth, color, shadow);
        } else {
            scrolling(graphics, font, text, left, y, room, color, shadow);
        }
    }

    public static void scrolling(GuiGraphics graphics, net.minecraft.client.gui.Font font, String text, int x, int y, int width,
            int color, boolean shadow) {
        scrolling(graphics, font, net.minecraft.network.chat.FormattedText.of(text), x, y, width, color, shadow);
    }

    /** {@link #label} that never grows past {@code width}: a longer text slides inside its plate. */
    public static void labelIn(GuiGraphics graphics, net.minecraft.client.gui.Font font, String text, int x, int y, int color,
            int lead, int width) {
        int shown = Math.min(font.width(text), Math.max(0, width));
        if (text.isEmpty() || shown <= 0) {
            return;
        }
        plate(graphics, x - 4 - lead, y - 4, x + shown + 4, y + 12);
        scrolling(graphics, font, text, x, y, shown, color, true);
    }

    /** The plate behind headings and status lines: a texture, so a resource pack can repaint it (32 x 16, 2 px edges). */
    public static final net.minecraft.resources.ResourceLocation LABEL = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
            "jaams_weaponry_ex", "textures/gui/label.png");

    /** A plate of {@link #LABEL} stretched over the box, its 2 pixel edges kept as they are. */
    public static void plate(GuiGraphics graphics, int left, int top, int right, int bottom) {
        int w = right - left, h = bottom - top;
        if (w < 4 || h < 4) {
            return;
        }
        int e = 2;
        int[] xs = { left, left + e, right - e };
        int[] ws = { e, w - 2 * e, e };
        int[] us = { 0, e, 32 - e };
        int[] uws = { e, 32 - 2 * e, e };
        int[] ys = { top, top + e, bottom - e };
        int[] hs = { e, h - 2 * e, e };
        int[] vs = { 0, e, 16 - e };
        int[] vhs = { e, 16 - 2 * e, e };
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                if (ws[i] > 0 && hs[j] > 0) {
                    graphics.blit(LABEL, xs[i], ys[j], ws[i], hs[j], us[i], vs[j], uws[i], vhs[j], 32, 16);
                }
            }
        }
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    /**
     * A line of text on a plate of its own, as the headings of the editors and the status lines of the footers are
     * drawn, so they read over the dirt of the background: the plate texture and the text with the game's shadow.
     */
    public static void label(GuiGraphics graphics, net.minecraft.client.gui.Font font, String text, int x, int y, int color) {
        label(graphics, font, text, x, y, color, 0);
    }

    /** {@link #label}, the plate starting {@code lead} pixels before the text (room for an icon). */
    public static void label(GuiGraphics graphics, net.minecraft.client.gui.Font font, String text, int x, int y, int color,
            int lead) {
        int width = font.width(text);
        plate(graphics, x - 4 - lead, y - 4, x + width + 4, y + 12);
        graphics.drawString(font, text, x, y, color, true);
    }

    /**
     * The black box the inventory (and the back slot settings) draws an entity in: black, with the bevel of a slot
     * (dark at the top and left, white at the bottom and right).
     */
    public static void entityBox(GuiGraphics graphics, int left, int top, int right, int bottom) {
        graphics.fill(left, top, right, bottom, 0xFFFFFFFF);
        graphics.fill(left, top, right - 1, bottom - 1, 0xFF373737);
        graphics.fill(left + 1, top + 1, right - 1, bottom - 1, 0xFF000000);
    }

    /** A toast of the game, as a world backup or a pack load shows: a title and a message under it. */
    public static void toast(Component title, @Nullable Component message, boolean error) {
        Minecraft mc = Minecraft.getInstance();
        SystemToast.SystemToastIds id = error ? SystemToast.SystemToastIds.PACK_LOAD_FAILURE
                : SystemToast.SystemToastIds.PERIODIC_NOTIFICATION;
        if (message == null) {
            SystemToast.addOrUpdate(mc.getToasts(), id, title, null);
        } else {
            mc.getToasts().addToast(SystemToast.multiline(mc, id, title, message));
        }
    }
}
