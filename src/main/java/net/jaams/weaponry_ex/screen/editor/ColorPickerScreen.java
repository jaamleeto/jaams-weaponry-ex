package net.jaams.weaponry_ex.screen.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.blaze3d.platform.NativeImage;

import net.jaams.weaponry_ex.JaamsWeaponryExMod;
import net.jaams.weaponry_ex.screen.ItemColor;
import net.jaams.weaponry_ex.screen.Vanilla;
import net.jaams.weaponry_ex.screen.WeaponIcon;
import net.jaams.weaponry_ex.screen.data.EditorValues;
import net.jaams.weaponry_ex.screen.layout.EditorLayout;
import net.jaams.weaponry_ex.screen.layout.Rect;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Picking a colour as a drawing program does: a square of saturation and brightness for the hue picked on the bar
 * beside it, the colour as hex (typed or pasted), the colours of the dyes, the last colours picked, and the colours of
 * an item's texture (its shades, darkest first; click one). The old colour and the new one are shown side by side.
 */
@OnlyIn(Dist.CLIENT)
public class ColorPickerScreen extends Screen {
    private static final int SQUARE = 64;
    private static final ResourceLocation SV_TEXTURE = new ResourceLocation(JaamsWeaponryExMod.MODID, "picker/square");
    private static final ResourceLocation HUE_TEXTURE = new ResourceLocation(JaamsWeaponryExMod.MODID, "picker/hue");
    /** The colours picked last, newest first (kept while the game runs). */
    private static final List<Integer> RECENT = new ArrayList<>();

    private final Screen parent;
    @Nullable
    private final Integer old;
    private final boolean optional;
    private final Consumer<String> onPick;
    private float hue;
    private float saturation;
    private float value;
    @Nullable
    private DynamicTexture square;
    private float squareHue = -1;
    @Nullable
    private DynamicTexture hueBar;
    private Rect sv = Rect.EMPTY;
    private Rect hueRect = Rect.EMPTY;
    private final List<Swatch> swatches = new ArrayList<>();
    private List<Integer> itemColors = List.of();
    @Nullable
    private ItemStack item;
    @Nullable
    private EditBox hex;
    private int dragging;

    private record Swatch(Rect rect, int color) {
    }

    /** {@code optional}: the colour may be removed ("None" hands back an empty text). */
    public ColorPickerScreen(Screen parent, Component title, @Nullable String current, boolean optional, Consumer<String> onPick) {
        super(title);
        this.parent = parent;
        this.optional = optional;
        this.onPick = onPick;
        this.old = current != null && WeaponIcon.validColor(current) ? WeaponIcon.parseColor(current) & 0xFFFFFF : null;
        setColor(old == null ? 0xB4B4DC : old);
    }

    private void setColor(int rgb) {
        float[] hsv = java.awt.Color.RGBtoHSB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, null);
        hue = hsv[0];
        saturation = hsv[1];
        value = hsv[2];
    }

    private int color() {
        return Mth.hsvToRgb(hue, saturation, value) & 0xFFFFFF;
    }

    private String hexText() {
        return String.format("#%06X", color());
    }

    @Override
    protected void init() {
        int top = EditorLayout.BODY_TOP + 6;
        int bottom = EditorLayout.bodyBottom(height) - 4;
        int size = Math.max(60, Math.min(150, Math.min(bottom - top - 30, width / 2 - 40)));
        int left = width / 2 - size - 30;
        sv = new Rect(left, top, size, size);
        hueRect = new Rect(sv.right() + 6, top, 12, size);
        int x = hueRect.right() + 14;
        int w = Math.min(170, width - x - 10);

        hex = new EditBox(font, x + 1, top + 1, w - 2, 16, Component.literal("Hex"));
        hex.setMaxLength(9);
        hex.setValue(hexText());
        hex.setResponder(text -> {
            if (WeaponIcon.validColor(text.trim())) {
                setColor(WeaponIcon.parseColor(text.trim()) & 0xFFFFFF);
            }
        });
        addRenderableWidget(hex);

        // The dyes, the recent colours and an item's colours: rows of swatches.
        swatches.clear();
        int sy = top + 54;
        int per = Math.max(4, w / 14);
        List<Integer> dyes = new ArrayList<>();
        for (DyeColor dye : DyeColor.values()) {
            dyes.add(dye.getTextColor() & 0xFFFFFF);
        }
        sy = swatchRow(dyes, x, sy, per) + 14;
        sy = swatchRow(RECENT, x, sy, per) + 14;
        addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.color.from_item"), b -> pickItem())
                .bounds(x, sy, w, 18).tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.color.from_item.tooltip")))
                .build());
        sy += 22;
        swatchRow(itemColors, x, sy, per);

        List<Component> right = new ArrayList<>();
        if (optional) {
            right.add(Component.translatable("screen.jaams_weaponry_ex.color.none"));
        }
        right.add(CommonComponents.GUI_DONE);
        EditorLayout.Footer footer = EditorLayout.footer(width, height,
                new int[] { EditorLayout.buttonWidth(font.width(CommonComponents.GUI_CANCEL), 70) },
                right.stream().mapToInt(c -> EditorLayout.buttonWidth(font.width(c), 70)).toArray());
        Rect cancel = footer.left()[0];
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(cancel.x(), cancel.y(), cancel.w(), cancel.h()).build());
        int index = 0;
        if (optional) {
            Rect none = footer.right()[index++];
            addRenderableWidget(Button.builder(right.get(0), b -> {
                onPick.accept("");
                minecraft.setScreen(parent);
            }).bounds(none.x(), none.y(), none.w(), none.h()).build());
        }
        Rect done = footer.right()[index];
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> {
            RECENT.remove((Integer) color());
            RECENT.add(0, color());
            while (RECENT.size() > 16) {
                RECENT.remove(RECENT.size() - 1);
            }
            onPick.accept(hexText());
            minecraft.setScreen(parent);
        }).bounds(done.x(), done.y(), done.w(), done.h()).build());
    }

    private int swatchRow(List<Integer> colors, int x, int y, int per) {
        for (int i = 0; i < colors.size(); i++) {
            swatches.add(new Swatch(new Rect(x + (i % per) * 14, y + (i / per) * 14, 12, 12), colors.get(i)));
        }
        return y + Math.max(1, (colors.size() + per - 1) / per) * 14;
    }

    /** An item's shades to pick from (its texture's colours, darkest first), and the item shown beside them. */
    private void pickItem() {
        minecraft.setScreen(new PickerScreen(this, Component.translatable("screen.jaams_weaponry_ex.color.from_item"),
                EditorValues.items(), PickerScreen.Icons.ITEMS, "", picked -> {
                    ResourceLocation id = ResourceLocation.tryParse(picked);
                    if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
                        return;
                    }
                    item = new ItemStack(BuiltInRegistries.ITEM.get(id));
                    List<String> shades = ItemColor.palette(item, 8);
                    List<Integer> out = new ArrayList<>();
                    String average = ItemColor.of(item);
                    if (average != null) {
                        out.add(WeaponIcon.parseColor(average) & 0xFFFFFF);
                    }
                    if (shades != null) {
                        for (String shade : shades) {
                            int rgb = WeaponIcon.parseColor(shade) & 0xFFFFFF;
                            if (!out.contains(rgb)) {
                                out.add(rgb);
                            }
                        }
                    }
                    itemColors = out;
                    if (!out.isEmpty()) {
                        setColor(out.get(0));
                    }
                }));
    }

    // --------------------------------------------------------------------------------------------
    // Rendering
    // --------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderDirtBackground(graphics);
        Vanilla.inset(graphics, 0, EditorLayout.BODY_TOP - 2, width, EditorLayout.footerTop(height) - 2);
        Vanilla.title(graphics, font, title, width / 2, EditorLayout.TITLE_Y, width - 16);
        renderSquare(graphics);
        renderHue(graphics);
        if (hex != null && !hex.isFocused() && !hex.getValue().equalsIgnoreCase(hexText())) {
            hex.setValue(hexText());
        }
        int x = hueRect.right() + 14;
        int w = hex == null ? 100 : hex.getWidth() + 2;
        // Old and new.
        int py = sv.y() + 22;
        Vanilla.entityBox(graphics, x, py, x + w, py + 16);
        int half = w / 2;
        if (old != null) {
            graphics.fill(x + 1, py + 1, x + half, py + 15, 0xFF000000 | old);
        } else {
            graphics.drawString(font, "-", x + half / 2 - 2, py + 4, 0x909090, false);
        }
        graphics.fill(x + half, py + 1, x + w - 1, py + 15, 0xFF000000 | color());
        // The swatches and their headings.
        label(graphics, "screen.jaams_weaponry_ex.color.dyes", x, sv.y() + 54 - 10);
        boolean any = false;
        for (Swatch swatch : swatches) {
            Rect r = swatch.rect();
            graphics.fill(r.x() - 1, r.y() - 1, r.right() + 1, r.bottom() + 1, 0xFF000000);
            graphics.fill(r.x(), r.y(), r.right(), r.bottom(), 0xFF000000 | swatch.color());
            if (r.contains(mouseX, mouseY)) {
                graphics.renderOutline(r.x() - 1, r.y() - 1, r.w() + 2, r.h() + 2, 0xFFFFFFFF);
                setTooltipForNextRenderPass(Component.literal(String.format("#%06X", swatch.color())));
                any = true;
            }
        }
        if (!RECENT.isEmpty()) {
            Swatch first = swatches.stream().filter(s -> RECENT.contains(s.color())).findFirst().orElse(null);
            if (first != null) {
                label(graphics, "screen.jaams_weaponry_ex.color.recent", x, first.rect().y() - 10);
            }
        }
        if (item != null && !itemColors.isEmpty()) {
            Swatch last = swatches.get(swatches.size() - itemColors.size());
            graphics.renderFakeItem(item, x + w - 16, last.rect().y() - 1);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        if (!any && sv.contains(mouseX, mouseY)) {
            setTooltipForNextRenderPass(Component.translatable("screen.jaams_weaponry_ex.color.square"));
        }
    }

    private void label(GuiGraphics graphics, String key, int x, int y) {
        graphics.drawString(font, Component.translatable(key).withStyle(ChatFormatting.GRAY), x, y, 0xA0A0A0, false);
    }

    /** The square: made again (64 x 64, drawn bigger) only when the hue moves. */
    private void renderSquare(GuiGraphics graphics) {
        if (square == null) {
            square = new DynamicTexture(new NativeImage(SQUARE, SQUARE, false));
            minecraft.getTextureManager().register(SV_TEXTURE, square);
        }
        if (squareHue != hue) {
            squareHue = hue;
            NativeImage image = square.getPixels();
            if (image != null) {
                for (int y = 0; y < SQUARE; y++) {
                    for (int x = 0; x < SQUARE; x++) {
                        int rgb = Mth.hsvToRgb(hue, x / (float) (SQUARE - 1), 1.0F - y / (float) (SQUARE - 1));
                        image.setPixelRGBA(x, y, 0xFF000000 | ((rgb & 0xFF) << 16) | (rgb & 0xFF00) | ((rgb >> 16) & 0xFF));
                    }
                }
                square.upload();
            }
        }
        Vanilla.entityBox(graphics, sv.x() - 1, sv.y() - 1, sv.right() + 1, sv.bottom() + 1);
        graphics.blit(SV_TEXTURE, sv.x(), sv.y(), sv.w(), sv.h(), 0.0F, 0.0F, SQUARE, SQUARE, SQUARE, SQUARE);
        int cx = sv.x() + Math.round(saturation * (sv.w() - 1));
        int cy = sv.y() + Math.round((1.0F - value) * (sv.h() - 1));
        graphics.renderOutline(cx - 2, cy - 2, 5, 5, value > 0.5F ? 0xFF000000 : 0xFFFFFFFF);
    }

    private void renderHue(GuiGraphics graphics) {
        if (hueBar == null) {
            NativeImage image = new NativeImage(1, 64, false);
            for (int y = 0; y < 64; y++) {
                int rgb = Mth.hsvToRgb(y / 63.0F, 1.0F, 1.0F);
                image.setPixelRGBA(0, y, 0xFF000000 | ((rgb & 0xFF) << 16) | (rgb & 0xFF00) | ((rgb >> 16) & 0xFF));
            }
            hueBar = new DynamicTexture(image);
            minecraft.getTextureManager().register(HUE_TEXTURE, hueBar);
        }
        Vanilla.entityBox(graphics, hueRect.x() - 1, hueRect.y() - 1, hueRect.right() + 1, hueRect.bottom() + 1);
        graphics.blit(HUE_TEXTURE, hueRect.x(), hueRect.y(), hueRect.w(), hueRect.h(), 0.0F, 0.0F, 1, 64, 1, 64);
        int y = hueRect.y() + Math.round(hue * (hueRect.h() - 1));
        graphics.fill(hueRect.x() - 2, y - 1, hueRect.right() + 2, y + 1, 0xFFFFFFFF);
    }

    // --------------------------------------------------------------------------------------------
    // Input
    // --------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (Swatch swatch : swatches) {
                if (swatch.rect().contains(mouseX, mouseY)) {
                    setColor(swatch.color());
                    return true;
                }
            }
            if (sv.contains(mouseX, mouseY)) {
                dragging = 1;
                pickSquare(mouseX, mouseY);
                return true;
            }
            if (hueRect.inset(-2).contains(mouseX, mouseY)) {
                dragging = 2;
                pickHue(mouseY);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (dragging == 1) {
            pickSquare(mouseX, mouseY);
            return true;
        }
        if (dragging == 2) {
            pickHue(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        dragging = 0;
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void pickSquare(double mouseX, double mouseY) {
        saturation = Mth.clamp((float) (mouseX - sv.x()) / (sv.w() - 1), 0.0F, 1.0F);
        value = 1.0F - Mth.clamp((float) (mouseY - sv.y()) / (sv.h() - 1), 0.0F, 1.0F);
    }

    private void pickHue(double mouseY) {
        hue = Mth.clamp((float) (mouseY - hueRect.y()) / (hueRect.h() - 1), 0.0F, 0.999F);
    }

    @Override
    public void removed() {
        if (square != null) {
            minecraft.getTextureManager().release(SV_TEXTURE);
            square = null;
        }
        if (hueBar != null) {
            minecraft.getTextureManager().release(HUE_TEXTURE);
            hueBar = null;
        }
        super.removed();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
