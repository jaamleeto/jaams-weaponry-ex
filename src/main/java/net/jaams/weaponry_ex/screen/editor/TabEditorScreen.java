package net.jaams.weaponry_ex.screen.editor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import org.lwjgl.glfw.GLFW;

import net.jaams.weaponry_ex.registry.TabLayout;
import net.jaams.weaponry_ex.screen.Vanilla;
import net.jaams.weaponry_ex.screen.layout.EditorLayout;
import net.jaams.weaponry_ex.screen.layout.Rect;
import net.jaams.weaponry_ex.screen.widget.ScrollBar;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The Tab Editor: Jaam's Weaponry's creative tab as the game builds it, nine items a row as in the creative inventory
 * (a line every five rows: one screen of it), and its order changed directly. Click an item to pick it up and click
 * where it goes (or drag it there); the arrow keys move the picked item by one, or by a row with up and down; Home and
 * End send it to the start or the end. The search marks the items whose name has the text. Saved, the order is in
 * "tab_layout.json" and the tab shows it at once.
 */
@OnlyIn(Dist.CLIENT)
public class TabEditorScreen extends Screen {

    private static final int SLOT = 18;
    private static final int COLUMNS = 9;
    /** Rows of the creative inventory at once (a line marks each). */
    private static final int PAGE_ROWS = 5;

    private final Screen parent;
    private final List<ItemStack> items = new ArrayList<>();
    /** The order the screen opened with (what "Revert" goes back to). */
    private final List<ItemStack> opened = new ArrayList<>();
    private final Deque<List<ItemStack>> undo = new ArrayDeque<>();
    private final ScrollBar bar = new ScrollBar();
    private Rect grid = Rect.EMPTY;
    private Rect side = Rect.EMPTY;
    private int selected = -1;
    /** The item held by a drag (it was pressed and the mouse moved). */
    private boolean dragging;
    private double pressX;
    private double pressY;
    private String search = "";
    private boolean dirty;
    @Nullable
    private Component problem;

    public TabEditorScreen(Screen parent) {
        super(Component.translatable("screen.jaams_weaponry_ex.tab_editor"));
        this.parent = parent;
        load();
    }

    /** The tab as the game builds it now (the saved order applied). */
    private void load() {
        items.clear();
        problem = null;
        try {
            CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.get(TabLayout.TAB);
            if (tab == null) {
                problem = Component.translatable("screen.jaams_weaponry_ex.tab_editor.no_tab");
                return;
            }
            rebuild(tab);
            items.addAll(tab.getDisplayItems());
        } catch (RuntimeException e) {
            problem = Component.translatable("screen.jaams_weaponry_ex.tab_editor.failed", e.getMessage());
        }
        opened.clear();
        opened.addAll(items);
    }

    /** Builds the tab's contents again, with the world's registries when there is one. */
    private void rebuild(CreativeModeTab tab) {
        FeatureFlagSet flags = minecraft() != null && minecraft().level != null ? minecraft().level.enabledFeatures()
                : FeatureFlags.DEFAULT_FLAGS;
        HolderLookup.Provider lookup = minecraft() != null && minecraft().level != null ? minecraft().level.registryAccess()
                : RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(flags, true, lookup));
    }

    private static net.minecraft.client.Minecraft minecraft() {
        return net.minecraft.client.Minecraft.getInstance();
    }

    @Override
    protected void init() {
        int top = EditorLayout.BODY_TOP + 4;
        int bottom = EditorLayout.bodyBottom(height) - 4;
        int sideW = Math.min(150, Math.max(110, width / 4));
        int gridW = COLUMNS * SLOT + 4 + ScrollBar.WIDTH + 4;
        int total = gridW + EditorLayout.GAP * 2 + sideW;
        int left = Math.max(EditorLayout.MARGIN, (width - total) / 2);
        grid = new Rect(left, top, gridW, bottom - top);
        side = new Rect(grid.right() + EditorLayout.GAP * 2, top, Math.min(sideW, width - grid.right() - EditorLayout.GAP * 2
                - EditorLayout.MARGIN), bottom - top);

        // Toolbar: the search.
        EditBox box = new EditBox(font, grid.x() + 1, EditorLayout.TOOLBAR_Y + 1, grid.w() - 2, 16,
                Component.translatable("screen.jaams_weaponry_ex.search"));
        Vanilla.hint(box, Component.translatable("screen.jaams_weaponry_ex.tab_editor.search").withStyle(ChatFormatting.DARK_GRAY));
        box.setValue(search);
        box.setResponder(text -> search = text);
        addRenderableWidget(box);

        // Side: moving the picked item.
        int x = side.x();
        int y = side.y() + 52;
        int half = (side.w() - 4) / 2;
        y = moveButtons(x, y, half);
        addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.tab_editor.undo"), b -> undo())
                .bounds(x, y, side.w(), 18).build()).active = !undo.isEmpty();
        y += 20;
        addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.tab_editor.revert"), b -> {
            push();
            items.clear();
            items.addAll(opened);
            dirty = false;
            rebuildWidgets();
        }).bounds(x, y, side.w(), 18).tooltip(Tooltip.create(Component.translatable(
                "screen.jaams_weaponry_ex.tab_editor.revert.tooltip"))).build());
        y += 20;
        addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.tab_editor.default"), b -> {
            try {
                TabLayout.save(List.of());
            } catch (java.io.IOException e) {
                Vanilla.toast(title, Component.literal(String.valueOf(e.getMessage())), true);
            }
            load();
            selected = -1;
            dirty = false;
            undo.clear();
            rebuildWidgets();
        }).bounds(x, y, side.w(), 18).tooltip(Tooltip.create(Component.translatable(
                "screen.jaams_weaponry_ex.tab_editor.default.tooltip"))).build());

        EditorLayout.Footer footer = EditorLayout.footer(width, height,
                new int[] { EditorLayout.buttonWidth(font.width(CommonComponents.GUI_CANCEL), 70) },
                new int[] { EditorLayout.buttonWidth(font.width(Component.translatable("screen.jaams_weaponry_ex.save")), 70),
                        EditorLayout.buttonWidth(font.width(CommonComponents.GUI_DONE), 70) });
        Rect cancel = footer.left()[0];
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(cancel.x(), cancel.y(), cancel.w(), cancel.h()).build());
        Rect save = footer.right()[0];
        addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.save"), b -> save())
                .bounds(save.x(), save.y(), save.w(), save.h()).build()).active = dirty;
        Rect done = footer.right()[1];
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> {
            if (dirty) {
                save();
            }
            minecraft.setScreen(parent);
        }).bounds(done.x(), done.y(), done.w(), done.h()).build());
    }

    private int moveButtons(int x, int y, int half) {
        boolean any = selected >= 0 && selected < items.size();
        addRenderableWidget(Button.builder(Component.literal("\u25C0"), b -> move(-1)).bounds(x, y, half, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.tab_editor.left"))).build()).active = any;
        addRenderableWidget(Button.builder(Component.literal("\u25B6"), b -> move(1)).bounds(x + half + 4, y, half, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.tab_editor.right"))).build()).active = any;
        y += 20;
        addRenderableWidget(Button.builder(Component.literal("\u25B2"), b -> move(-COLUMNS)).bounds(x, y, half, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.tab_editor.up"))).build()).active = any;
        addRenderableWidget(Button.builder(Component.literal("\u25BC"), b -> move(COLUMNS)).bounds(x + half + 4, y, half, 18)
                .tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.tab_editor.down"))).build()).active = any;
        y += 20;
        addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.tab_editor.first"),
                b -> moveTo(0)).bounds(x, y, half, 18).build()).active = any;
        addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.tab_editor.last"),
                b -> moveTo(items.size() - 1)).bounds(x + half + 4, y, half, 18).build()).active = any;
        return y + 26;
    }

    // --------------------------------------------------------------------------------------------
    // Moving
    // --------------------------------------------------------------------------------------------

    private void push() {
        undo.push(new ArrayList<>(items));
        while (undo.size() > 50) {
            undo.removeLast();
        }
    }

    private void undo() {
        if (undo.isEmpty()) {
            return;
        }
        items.clear();
        items.addAll(undo.pop());
        dirty = !keys(items).equals(keys(opened));
        selected = Math.min(selected, items.size() - 1);
        rebuildWidgets();
    }

    private void move(int by) {
        if (selected < 0 || selected >= items.size()) {
            return;
        }
        moveTo(Math.max(0, Math.min(items.size() - 1, selected + by)));
    }

    /** Takes the picked item out and puts it at a place of the list. */
    private void moveTo(int to) {
        if (selected < 0 || selected >= items.size() || to == selected) {
            return;
        }
        push();
        ItemStack stack = items.remove(selected);
        to = Math.max(0, Math.min(items.size(), to));
        items.add(to, stack);
        selected = to;
        dirty = !keys(items).equals(keys(opened));
        keepVisible();
        rebuildWidgets();
    }

    private void keepVisible() {
        int row = selected / COLUMNS;
        int y = row * SLOT;
        if (y < bar.offset()) {
            bar.setOffset(y);
        } else if (y + SLOT > bar.offset() + grid.h() - 4) {
            bar.setOffset(y + SLOT - grid.h() + 4);
        }
    }

    private static List<String> keys(List<ItemStack> stacks) {
        List<String> out = new ArrayList<>();
        stacks.forEach(stack -> out.add(TabLayout.key(stack)));
        return out;
    }

    private void save() {
        try {
            TabLayout.save(keys(items));
            dirty = false;
            opened.clear();
            opened.addAll(items);
            // The game's tab in the new order at once.
            CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.get(TabLayout.TAB);
            if (tab != null) {
                rebuild(tab);
            }
            Vanilla.toast(title, Component.translatable("screen.jaams_weaponry_ex.tab_editor.saved"), false);
        } catch (Exception e) {
            Vanilla.toast(title, Component.literal(String.valueOf(e.getMessage())), true);
        }
        rebuildWidgets();
    }

    // --------------------------------------------------------------------------------------------
    // Drawing
    // --------------------------------------------------------------------------------------------

    private int slotAt(double mouseX, double mouseY) {
        int x0 = grid.x() + 2;
        int y0 = grid.y() + 2 - bar.offset();
        if (mouseX < x0 || mouseX >= x0 + COLUMNS * SLOT || mouseY < grid.y() + 2 || mouseY >= grid.bottom() - 2) {
            return -1;
        }
        int column = (int) ((mouseX - x0) / SLOT);
        int row = (int) ((mouseY - y0) / SLOT);
        return row * COLUMNS + column;
    }

    private boolean matches(ItemStack stack) {
        if (search.isBlank()) {
            return true;
        }
        String text = search.toLowerCase(Locale.ROOT).trim();
        return stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(text)
                || TabLayout.key(stack).toLowerCase(Locale.ROOT).contains(text);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderDirtBackground(graphics);
        Vanilla.inset(graphics, 0, EditorLayout.BODY_TOP - 2, width, EditorLayout.footerTop(height) - 2);
        Vanilla.title(graphics, font, title, width / 2, EditorLayout.TITLE_Y, width - 16);
        Vanilla.entityBox(graphics, grid.x(), grid.y(), grid.right(), grid.bottom());
        int rows = (items.size() + COLUMNS - 1) / COLUMNS;
        bar.update(grid, rows * SLOT + 4, grid.h() - 4);
        int hovered = slotAt(mouseX, mouseY);
        int x0 = grid.x() + 2;
        int y0 = grid.y() + 2 - bar.offset();
        Vanilla.scissor(graphics, grid.x() + 1, grid.y() + 1, grid.right() - 1, grid.bottom() - 1);
        for (int row = 0; row < Math.max(rows, 1); row++) {
            int y = y0 + row * SLOT;
            if (y + SLOT < grid.y() || y > grid.bottom()) {
                continue;
            }
            if (row > 0 && row % PAGE_ROWS == 0) {
                // One screen of the creative inventory ends here.
                graphics.fill(x0, y - 1, x0 + COLUMNS * SLOT, y, 0xFFE0B040);
            }
            for (int column = 0; column < COLUMNS; column++) {
                int index = row * COLUMNS + column;
                int x = x0 + column * SLOT;
                graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0xFF8B8B8B);
                if (index >= items.size()) {
                    continue;
                }
                ItemStack stack = items.get(index);
                boolean dragged = dragging && index == selected;
                if (!dragged) {
                    graphics.renderFakeItem(stack, x + 1, y + 1);
                }
                if (!matches(stack)) {
                    graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0xB0303030);
                } else if (!search.isBlank()) {
                    graphics.renderOutline(x, y, SLOT, SLOT, 0xFF55FF55);
                }
                if (index == selected) {
                    graphics.renderOutline(x, y, SLOT, SLOT, 0xFFFFFF55);
                    graphics.renderOutline(x + 1, y + 1, SLOT - 2, SLOT - 2, 0xFFFFFF55);
                }
                if (index == hovered) {
                    graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0x60FFFFFF);
                }
            }
        }
        // Where a dragged item would go.
        if (dragging && hovered >= 0 && selected >= 0) {
            int at = Math.min(hovered, items.size() - 1);
            int x = x0 + (at % COLUMNS) * SLOT;
            int y = y0 + (at / COLUMNS) * SLOT;
            graphics.fill(x - 1, y, x + 1, y + SLOT, 0xFFFFFF55);
        }
        graphics.disableScissor();
        bar.render(graphics);

        // Side: what is picked, and where it is.
        int sx = side.x();
        int sy = side.y();
        if (problem != null) {
            Vanilla.scrolling(graphics, font, problem, sx, sy, side.w(), 0xFF5555, false);
        } else if (selected >= 0 && selected < items.size()) {
            ItemStack stack = items.get(selected);
            graphics.renderFakeItem(stack, sx, sy);
            Vanilla.scrolling(graphics, font, stack.getHoverName(), sx + 20, sy + 4, side.w() - 20, 0xFFFFFF, false);
            Vanilla.scrolling(graphics, font, Component.literal(TabLayout.key(stack)).withStyle(ChatFormatting.DARK_GRAY),
                    sx, sy + 20, side.w(), 0x808080, false);
            int page = selected / (COLUMNS * PAGE_ROWS) + 1;
            int row = selected % (COLUMNS * PAGE_ROWS) / COLUMNS + 1;
            int column = selected % COLUMNS + 1;
            Vanilla.scrolling(graphics, font, Component.translatable("screen.jaams_weaponry_ex.tab_editor.place",
                    selected + 1, items.size(), page, row, column), sx, sy + 32, side.w(), 0xC0C0C0, false);
        } else {
            Vanilla.scrolling(graphics, font, Component.translatable("screen.jaams_weaponry_ex.tab_editor.pick"), sx, sy + 4,
                    side.w(), 0xA0A0A0, false);
            Vanilla.scrolling(graphics, font, Component.translatable("screen.jaams_weaponry_ex.tab_editor.count", items.size()),
                    sx, sy + 20, side.w(), 0x808080, false);
            if (minecraft.level == null) {
                Vanilla.scrolling(graphics, font, Component.translatable("screen.jaams_weaponry_ex.tab_editor.no_world"), sx,
                        sy + 32, side.w(), 0xE0B040, false);
            }
        }
        if (dirty) {
            Vanilla.scrolling(graphics, font, Component.translatable("screen.jaams_weaponry_ex.tab_editor.unsaved"), side.x(),
                    side.bottom() - 10, side.w(), 0xFFE0B040, false);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        // The dragged item under the mouse, and the tooltip of the hovered one.
        if (dragging && selected >= 0 && selected < items.size()) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300);
            graphics.renderFakeItem(items.get(selected), mouseX - 8, mouseY - 8);
            graphics.pose().popPose();
        } else if (hovered >= 0 && hovered < items.size()) {
            graphics.renderTooltip(font, items.get(hovered), mouseX, mouseY);
        }
    }

    // --------------------------------------------------------------------------------------------
    // Input
    // --------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (bar.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        int slot = slotAt(mouseX, mouseY);
        if (slot >= 0) {
            if (button == 1) {
                selected = -1;
                rebuildWidgets();
                return true;
            }
            if (selected >= 0 && selected != slot) {
                // A second click: the picked item goes there.
                moveTo(Math.min(slot, items.size() - 1));
                return true;
            }
            if (slot < items.size()) {
                selected = selected == slot ? -1 : slot;
                pressX = mouseX;
                pressY = mouseY;
                rebuildWidgets();
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (bar.mouseDragged(mouseY)) {
            return true;
        }
        if (button == 0 && selected >= 0 && !dragging && Math.abs(mouseX - pressX) + Math.abs(mouseY - pressY) > 4) {
            dragging = true;
        }
        if (dragging) {
            // Near the edges the grid scrolls.
            if (mouseY < grid.y() + 8) {
                bar.scroll(-4);
            } else if (mouseY > grid.bottom() - 8) {
                bar.scroll(4);
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        bar.release();
        if (dragging) {
            dragging = false;
            int slot = slotAt(mouseX, mouseY);
            if (slot >= 0) {
                moveTo(Math.min(slot, items.size() - 1));
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (grid.contains(mouseX, mouseY)) {
            bar.scroll((int) (-delta * SLOT));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        boolean typing = getFocused() instanceof EditBox;
        if (!typing && selected >= 0) {
            switch (key) {
                case GLFW.GLFW_KEY_LEFT -> {
                    move(-1);
                    return true;
                }
                case GLFW.GLFW_KEY_RIGHT -> {
                    move(1);
                    return true;
                }
                case GLFW.GLFW_KEY_UP -> {
                    move(-COLUMNS);
                    return true;
                }
                case GLFW.GLFW_KEY_DOWN -> {
                    move(COLUMNS);
                    return true;
                }
                case GLFW.GLFW_KEY_HOME -> {
                    moveTo(0);
                    return true;
                }
                case GLFW.GLFW_KEY_END -> {
                    moveTo(items.size() - 1);
                    return true;
                }
                default -> {
                }
            }
        }
        if (Screen.hasControlDown() && key == GLFW.GLFW_KEY_Z) {
            undo();
            return true;
        }
        if (Screen.hasControlDown() && key == GLFW.GLFW_KEY_S) {
            save();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
