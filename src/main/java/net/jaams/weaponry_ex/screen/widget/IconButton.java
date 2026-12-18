package net.jaams.weaponry_ex.screen.widget;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * A vanilla button with an icon instead of text, {@link #SLOT} pixels square as the buttons that show an item. The icons are 16 × 16 textures in
 * {@code assets/jaams_weaponry_ex/textures/gui/editor/<name>.png}, so a resource pack (or the mod's own files) can redraw
 * them. The text is still given: it is the tooltip and what narration reads. A switch shows "on" with a gold frame.
 */
@OnlyIn(Dist.CLIENT)
public final class IconButton extends Button {
    private ResourceLocation icon;
    private boolean on;
    /** Drawn instead of the icon when set: the item a hand holds, say. */
    private ItemStack item = ItemStack.EMPTY;
    /** Whether the icon is a switch: its tooltip and narration then say whether it is on. */
    private boolean switchable;
    private Component label;

    private IconButton(int x, int y, int width, int height, String icon, Component label, OnPress press) {
        super(x, y, width, height, label, press, DEFAULT_NARRATION);
        this.icon = texture(icon);
        this.label = label;
        setTooltip(Tooltip.create(label));
    }

    /** The tooltip and the narrated name: the label, and for a switch whether it is on ("Armour: ON"). */
    private void refresh() {
        Component shown = switchable
                ? Component.empty().append(label).append(": ").append(net.minecraft.network.chat.CommonComponents.optionStatus(on))
                : label;
        setMessage(shown);
        setTooltip(Tooltip.create(shown));
    }

    public static IconButton of(String icon, Component label, OnPress press) {
        return new IconButton(0, 0, SLOT, SLOT, icon, label, press);
    }

    /** An icon button of another size (the icon stays 16 x 16 in its middle), as the 20 x 20 resets of the config. */
    public static IconButton of(String icon, Component label, int width, int height, OnPress press) {
        return new IconButton(0, 0, width, height, icon, label, press);
    }

    public static ResourceLocation texture(String icon) {
        return ResourceLocation.fromNamespaceAndPath(JaamsWeaponryExMod.MODID, "textures/gui/editor/" + icon + ".png");
    }

    /** The size of a button that shows an item: a vanilla slot, the item's 16 pixels with the button's edge around. */
    public static final int SLOT = 18;

    /**
     * A button showing an item (its own texture), {@link #SLOT} pixels square so its edge shows around the item; while
     * the item is empty, {@code icon}.
     */
    public static IconButton item(ItemStack stack, String icon, Component label, OnPress press) {
        IconButton button = of(icon, label, SLOT, SLOT, press);
        button.item = stack.copy();
        return button;
    }

    public IconButton setItem(ItemStack stack, Component label) {
        item = stack.copy();
        this.label = label;
        refresh();
        return this;
    }

    /** Changes the icon (and the tooltip), as a play button turning into pause. */
    public IconButton set(String newIcon, Component label) {
        icon = texture(newIcon);
        this.label = label;
        refresh();
        return this;
    }

    /** Lit with a gold frame: for the icons that are switches. */
    public IconButton on(boolean value) {
        on = value;
        switchable = true;
        refresh();
        return this;
    }

    public boolean isOn() {
        return on;
    }

    @Override
    public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The vanilla button behind, without its text.
        Component message = getMessage();
        setMessage(Component.empty());
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        setMessage(message);
        int size = Math.min(16, Math.min(getWidth(), getHeight()));
        int x = getX() + (getWidth() - size) / 2;
        int y = getY() + (getHeight() - size) / 2;
        if (!item.isEmpty()) {
            renderItemIcon(graphics);
        } else {
            float shade = active ? 1.0F : 0.45F;
            graphics.setColor(shade, shade, shade, 1.0F);
            graphics.blit(icon, x, y, size, size, 0.0F, 0.0F, 16, 16, 16, 16);
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
        if (on) {
            // Over the icon or item (items draw in front of the button), so a lit switch always shows its frame.
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 250.0F);
            graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), 0xFFFFD24A);
            graphics.pose().popPose();
        }
    }

    /**
     * The item as the inventory draws it: its 16 pixels at their own size, on whole pixels, in the middle of the button.
     * Scaled to a fraction (12 of 16, say) the texture's pixels land between the screen's and come out uneven and
     * blurred; at 1:1 every item looks as it does in a slot. In a button smaller than 16 the item is clipped to it.
     */
    private void renderItemIcon(GuiGraphics graphics) {
        int x = getX() + (getWidth() - 16) / 2;
        int y = getY() + (getHeight() - 16) / 2;
        boolean clip = getWidth() < 16 || getHeight() < 16;
        if (clip) {
            graphics.enableScissor(getX(), getY(), getX() + getWidth(), getY() + getHeight());
        }
        graphics.renderFakeItem(item, x, y);
        if (clip) {
            graphics.disableScissor();
        }
        if (!active) {
            // Dimmed like a disabled icon: a dark veil over the item, in front of it.
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 200.0F);
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0x80000000);
            graphics.pose().popPose();
        }
    }
}
