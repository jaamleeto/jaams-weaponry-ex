package net.jaams.weaponry_ex.screen.editor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.function.BiConsumer;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import net.jaams.weaponry_ex.data.TextureSection;
import net.jaams.weaponry_ex.screen.Vanilla;
import net.jaams.weaponry_ex.screen.WeaponIcon;
import net.jaams.weaponry_ex.screen.layout.EditorLayout;
import net.jaams.weaponry_ex.screen.layout.Rect;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Painting which pixel of a weapon's default texture is what: material (tinted by the colour, or by the palette),
 * handle (by the handle colour), decoration (drawn as it is, never tinted) or removed. The inventory icon (16 x 16) and
 * the big in-hand texture (32 x 32) have a mask each. Left button paints with the tool, right button puts the pixel back
 * as the default textures have it; the fill tool paints every touching pixel of the same kind. The preview shows the
 * weapon as the game will draw it.
 */
@OnlyIn(Dist.CLIENT)
public class MaskEditorScreen extends Screen {

    /** The tools, as the characters of the mask. */
    private static final char[] TOOLS = { 'm', 'h', 'd', '.' };
    private static final String[] TOOL_KEYS = { "material", "handle", "decoration", "remove" };
    /** What each kind is painted over the pixel with, to tell them apart (material: nothing). */
    private static final int[] OVERLAY = { 0x00000000, 0x70FF8A00, 0x70FF2BD6, 0x00000000 };
    private static final int[] SWATCH = { 0xFFB4B4DC, 0xFFFF8A00, 0xFFFF2BD6, 0xFF3A3A3A };

    private final Screen parent;
    private final String weapon;
    private final TextureSection.Look look;
    private final BiConsumer<List<String>, List<String>> onDone;
    private final Layer icon;
    @Nullable
    private final Layer handheldLayer;
    private boolean handheld;
    private int tool;
    private boolean fill;
    private Rect canvas = Rect.EMPTY;
    private Rect previewBox = Rect.EMPTY;
    private int cell = 1;
    private boolean painting;
    /** The look the preview draws: made again when a stroke ends (each mask makes textures of its own). */
    private TextureSection.Look preview;

    /** One texture's pixels and its mask. */
    private static final class Layer {
        final WeaponIcon.Pixels pixels;
        final char[] auto;
        final char[] mask;

        Layer(WeaponIcon.Pixels pixels, @Nullable List<String> rows) {
            this.pixels = pixels;
            int n = pixels.width() * pixels.height();
            auto = new char[n];
            for (int i = 0; i < n; i++) {
                boolean decoration = pixels.decoration() != null && (pixels.decoration()[i] >>> 24) != 0;
                boolean handle = pixels.handle() != null && (pixels.handle()[i] >>> 24) != 0;
                boolean material = (pixels.material()[i] >>> 24) != 0;
                auto[i] = decoration ? 'd' : handle ? 'h' : material ? 'm' : '.';
            }
            mask = auto.clone();
            if (rows != null && !rows.isEmpty()) {
                for (int i = 0; i < n; i++) {
                    char c = net.jaams.weaponry_ex.pack.TextureRecipe.at(rows, i % pixels.width(), i / pixels.width(),
                            pixels.width(), pixels.height());
                    if (c == 'm' || c == 'h' || c == 'd' || c == '.') {
                        mask[i] = c;
                    }
                }
            }
        }

        /** The pixel as the default textures draw it: the handle over the material. */
        int source(int i) {
            int d = pixels.decoration() == null ? 0 : pixels.decoration()[i];
            if ((d >>> 24) != 0) {
                return d;
            }
            int h = pixels.handle() == null ? 0 : pixels.handle()[i];
            return (h >>> 24) != 0 ? h : pixels.material()[i];
        }

        boolean opaque(int i) {
            return (source(i) >>> 24) != 0;
        }

        /** The mask as rows; null when it is the default (nothing to save). */
        @Nullable
        List<String> rows() {
            if (Arrays.equals(mask, auto)) {
                return null;
            }
            List<String> out = new ArrayList<>();
            for (int y = 0; y < pixels.height(); y++) {
                out.add(new String(mask, y * pixels.width(), pixels.width()));
            }
            return out;
        }
    }

    public MaskEditorScreen(Screen parent, Component weaponName, String weapon, TextureSection.Look look,
            BiConsumer<List<String>, List<String>> onDone) {
        super(Component.translatable("screen.jaams_weaponry_ex.mask.title", weaponName));
        this.parent = parent;
        this.weapon = weapon;
        this.look = look;
        this.onDone = onDone;
        WeaponIcon.Pixels inventory = WeaponIcon.pixels(weapon, false);
        this.icon = inventory == null ? null : new Layer(inventory, look.mask());
        WeaponIcon.Pixels big = WeaponIcon.hasHandheld(weapon) ? WeaponIcon.pixels(weapon, true) : null;
        this.handheldLayer = big == null ? null : new Layer(big, look.handheldMask());
        this.preview = look.withMasks(icon == null ? null : icon.rows(), handheldLayer == null ? null : handheldLayer.rows());
    }

    @Nullable
    private Layer layer() {
        return handheld && handheldLayer != null ? handheldLayer : icon;
    }

    @Override
    protected void init() {
        int top = EditorLayout.BODY_TOP + 4;
        int bottom = EditorLayout.bodyBottom(height) - 4;
        int side = 120;
        int room = Math.min(bottom - top, width - side - 3 * EditorLayout.GAP - 8);
        Layer layer = layer();
        int size = layer == null ? 16 : layer.pixels.width();
        cell = Math.max(2, room / Math.max(1, size));
        int canvasSize = cell * size;
        int total = canvasSize + EditorLayout.GAP * 2 + side;
        int left = Math.max(4, (width - total) / 2);
        canvas = new Rect(left, top + (bottom - top - canvasSize) / 2, canvasSize, canvasSize);
        int x = canvas.right() + EditorLayout.GAP * 2;
        int y = top;

        // The tools.
        for (int i = 0; i < TOOLS.length; i++) {
            int index = i;
            Button button = addRenderableWidget(Button.builder(Component.translatable(
                    "screen.jaams_weaponry_ex.mask.tool." + TOOL_KEYS[i]), b -> {
                        tool = index;
                        rebuildWidgets();
                    }).bounds(x + 14, y, side - 14, 18).build());
            button.active = tool != i;
            button.setTooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.mask.tool." + TOOL_KEYS[i]
                    + ".tooltip")));
            y += 20;
        }
        Button fillButton = addRenderableWidget(Button.builder(Component.translatable(fill
                ? "screen.jaams_weaponry_ex.mask.fill.on" : "screen.jaams_weaponry_ex.mask.fill.off"), b -> {
                    fill = !fill;
                    rebuildWidgets();
                }).bounds(x, y + 4, side, 18).build());
        fillButton.setTooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.mask.fill.tooltip")));
        y += 26;
        if (handheldLayer != null) {
            addRenderableWidget(Button.builder(Component.translatable(handheld ? "screen.jaams_weaponry_ex.mask.view.handheld"
                    : "screen.jaams_weaponry_ex.mask.view.icon"), b -> {
                        handheld = !handheld;
                        rebuildWidgets();
                    }).bounds(x, y, side, 18).build())
                    .setTooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.mask.view.tooltip")));
            y += 20;
        }
        addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.mask.reset"), b -> {
            Layer each = layer();
            if (each != null) {
                System.arraycopy(each.auto, 0, each.mask, 0, each.mask.length);
                refreshPreview();
            }
        }).bounds(x, y, side, 18).build())
                .setTooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.mask.reset.tooltip")));
        y += 24;
        previewBox = new Rect(x, y, side, Math.max(40, Math.min(side, bottom - y)));

        EditorLayout.Footer footer = EditorLayout.footer(width, height,
                new int[] { EditorLayout.buttonWidth(font.width(CommonComponents.GUI_CANCEL), 70) },
                new int[] { EditorLayout.buttonWidth(font.width(CommonComponents.GUI_DONE), 70) });
        Rect cancel = footer.left()[0];
        Rect done = footer.right()[0];
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(cancel.x(), cancel.y(), cancel.w(), cancel.h()).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> {
            onDone.accept(icon == null ? null : icon.rows(), handheldLayer == null ? null : handheldLayer.rows());
            minecraft.setScreen(parent);
        }).bounds(done.x(), done.y(), done.w(), done.h()).build());
    }

    private void refreshPreview() {
        preview = look.withMasks(icon == null ? null : icon.rows(), handheldLayer == null ? null : handheldLayer.rows());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderDirtBackground(graphics);
        Vanilla.inset(graphics, 0, EditorLayout.BODY_TOP - 2, width, EditorLayout.footerTop(height) - 2);
        Vanilla.title(graphics, font, title, width / 2, EditorLayout.TITLE_Y, width - 16);
        Layer layer = layer();
        if (layer == null) {
            Vanilla.centered(graphics, font, Component.translatable("screen.jaams_weaponry_ex.mask.none"), 0, width,
                    height / 2, 0xFF5555, true);
            super.render(graphics, mouseX, mouseY, partialTick);
            return;
        }
        int w = layer.pixels.width();
        int h = layer.pixels.height();
        Vanilla.entityBox(graphics, canvas.x() - 2, canvas.y() - 2, canvas.right() + 2, canvas.bottom() + 2);
        int hovered = pixelAt(mouseX, mouseY);
        for (int i = 0; i < w * h; i++) {
            int px = canvas.x() + (i % w) * cell;
            int py = canvas.y() + (i / w) * cell;
            // A checkerboard under every pixel, so transparent and removed ones read as empty.
            boolean dark = ((i % w) + (i / w)) % 2 == 0;
            graphics.fill(px, py, px + cell, py + cell, dark ? 0xFF2B2B2B : 0xFF353535);
            if (!layer.opaque(i)) {
                continue;
            }
            char c = layer.mask[i];
            int kind = indexOf(c);
            if (c == '.') {
                // Removed: faint, crossed.
                graphics.fill(px, py, px + cell, py + cell, (layer.source(i) & 0x00FFFFFF) | 0x40000000);
                if (cell >= 6) {
                    graphics.fill(px + 1, py + cell / 2, px + cell - 1, py + cell / 2 + 1, 0xC0FF5555);
                }
                continue;
            }
            graphics.fill(px, py, px + cell, py + cell, layer.source(i) | 0xFF000000);
            if (kind > 0 && OVERLAY[kind] != 0) {
                graphics.fill(px, py, px + cell, py + cell, OVERLAY[kind]);
            }
        }
        // The grid, when the pixels are big enough to see it.
        if (cell >= 6) {
            for (int x = 0; x <= w; x++) {
                graphics.fill(canvas.x() + x * cell, canvas.y(), canvas.x() + x * cell + 1, canvas.bottom(), 0x30000000);
            }
            for (int y = 0; y <= h; y++) {
                graphics.fill(canvas.x(), canvas.y() + y * cell, canvas.right(), canvas.y() + y * cell + 1, 0x30000000);
            }
        }
        if (hovered >= 0) {
            int px = canvas.x() + (hovered % w) * cell;
            int py = canvas.y() + (hovered / w) * cell;
            graphics.renderOutline(px, py, cell, cell, 0xFFFFFFFF);
        }

        // The swatches beside the tools.
        int x = canvas.right() + EditorLayout.GAP * 2;
        int y = EditorLayout.BODY_TOP + 4;
        for (int i = 0; i < TOOLS.length; i++) {
            Vanilla.entityBox(graphics, x, y + 3, x + 12, y + 15);
            graphics.fill(x + 2, y + 5, x + 10, y + 13, SWATCH[i]);
            y += 20;
        }

        // The weapon as the game will draw it.
        Vanilla.box(graphics, previewBox.x(), previewBox.y(), previewBox.right(), previewBox.bottom());
        int size = Math.min(previewBox.w(), previewBox.h()) - 8;
        int scale = Math.max(1, size / 16);
        int drawn = handheld ? Math.max(16, size / 32 * 32) : 16 * scale;
        int dx = previewBox.x() + (previewBox.w() - drawn) / 2;
        int dy = previewBox.y() + (previewBox.h() - drawn) / 2;
        if (handheld) {
            WeaponIcon.handheld(graphics, weapon, preview, dx, dy, drawn);
        } else {
            WeaponIcon.weapon(graphics, weapon, preview, dx, dy, scale);
        }
        Component hint = Component.translatable("screen.jaams_weaponry_ex.mask.hint").withStyle(ChatFormatting.GRAY);
        Vanilla.centered(graphics, font, hint, canvas.x(), canvas.right(), canvas.bottom() + 6, 0x909090, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private static int indexOf(char c) {
        for (int i = 0; i < TOOLS.length; i++) {
            if (TOOLS[i] == c) {
                return i;
            }
        }
        return -1;
    }

    /** The pixel under the mouse, or -1. */
    private int pixelAt(double mouseX, double mouseY) {
        Layer layer = layer();
        if (layer == null || !canvas.contains(mouseX, mouseY)) {
            return -1;
        }
        int x = (int) ((mouseX - canvas.x()) / cell);
        int y = (int) ((mouseY - canvas.y()) / cell);
        if (x < 0 || y < 0 || x >= layer.pixels.width() || y >= layer.pixels.height()) {
            return -1;
        }
        return y * layer.pixels.width() + x;
    }

    private void paint(int index, boolean reset) {
        Layer layer = layer();
        if (layer == null || index < 0 || !layer.opaque(index)) {
            return;
        }
        char to = reset ? layer.auto[index] : TOOLS[tool];
        if (fill && !reset) {
            flood(layer, index, to);
        } else {
            layer.mask[index] = to;
        }
    }

    /** Every touching visible pixel of the same kind as the one clicked, painted. */
    private static void flood(Layer layer, int start, char to) {
        char from = layer.mask[start];
        if (from == to) {
            return;
        }
        int w = layer.pixels.width();
        int h = layer.pixels.height();
        Deque<Integer> pending = new ArrayDeque<>();
        pending.add(start);
        while (!pending.isEmpty()) {
            int i = pending.pop();
            if (layer.mask[i] != from || !layer.opaque(i)) {
                continue;
            }
            layer.mask[i] = to;
            int x = i % w;
            int y = i / w;
            if (x > 0) {
                pending.add(i - 1);
            }
            if (x < w - 1) {
                pending.add(i + 1);
            }
            if (y > 0) {
                pending.add(i - w);
            }
            if (y < h - 1) {
                pending.add(i + w);
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int index = pixelAt(mouseX, mouseY);
        if (index >= 0 && (button == 0 || button == 1)) {
            paint(index, button == 1);
            painting = !fill;
            if (fill) {
                refreshPreview();
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (painting) {
            paint(pixelAt(mouseX, mouseY), button == 1);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (painting) {
            painting = false;
            refreshPreview();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_4) {
            tool = key - GLFW.GLFW_KEY_1;
            rebuildWidgets();
            return true;
        }
        if (key == GLFW.GLFW_KEY_F) {
            fill = !fill;
            rebuildWidgets();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
