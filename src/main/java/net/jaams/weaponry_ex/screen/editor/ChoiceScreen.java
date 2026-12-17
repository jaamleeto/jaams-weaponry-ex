package net.jaams.weaponry_ex.screen.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.screen.Vanilla;
import net.jaams.weaponry_ex.screen.layout.EditorLayout;
import net.jaams.weaponry_ex.screen.layout.Rect;
import net.jaams.weaponry_ex.screen.widget.ScrollBar;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * A list of choices, each with a line saying what it does and an icon (an item, or colours): how to start a new
 * definition, which template, where to put the numbers in the balance, which language. Picking one goes back to the
 * screen it came from and runs it (which may open another screen).
 */
@OnlyIn(Dist.CLIENT)
public class ChoiceScreen extends Screen {
    private static final int ROW = 24;

    /** One choice. {@code colors} are drawn as stripes (a palette, a tier's colour) when there is no item. */
    public record Choice(Component label, @Nullable Component detail, ItemStack icon, int[] colors, Runnable action) {

        public static Choice of(Component label, @Nullable Component detail, Runnable action) {
            return new Choice(label, detail, ItemStack.EMPTY, new int[0], action);
        }

        public Choice withIcon(ItemStack stack) {
            return new Choice(label, detail, stack, colors, action);
        }

        public Choice withColors(int... argb) {
            return new Choice(label, detail, icon, argb, action);
        }
    }

    private final Screen parent;
    private final List<Choice> choices;
    private final List<Choice> shown = new ArrayList<>();
    private final ScrollBar bar = new ScrollBar();
    private final boolean searchable;
    private String search = "";
    private Rect list = Rect.EMPTY;

    public ChoiceScreen(Screen parent, Component title, List<Choice> choices) {
        super(title);
        this.parent = parent;
        this.choices = choices;
        this.searchable = choices.size() > 8;
    }

    @Override
    protected void init() {
        int w = Math.min(340, width - 24);
        int left = (width - w) / 2;
        int top = EditorLayout.BODY_TOP + 2;
        if (searchable) {
            EditBox box = new EditBox(font, left + 1, EditorLayout.TOOLBAR_Y + 1, w - 2, 16,
                    Component.translatable("screen.jaams_weaponry_ex.search"));
            Vanilla.hint(box, Component.translatable("screen.jaams_weaponry_ex.search").withStyle(ChatFormatting.DARK_GRAY));
            box.setValue(search);
            box.setResponder(text -> {
                search = text;
                filter();
            });
            addRenderableWidget(box);
            setInitialFocus(box);
        }
        // Short lists sit in the middle; long ones fill the body.
        int want = choices.size() * ROW + 4;
        int bottom = EditorLayout.bodyBottom(height);
        if (!searchable && want < bottom - top) {
            top = Math.max(top, (top + bottom - want) / 2);
            bottom = top + want;
        }
        list = Rect.of(left, top, left + w, bottom);
        EditorLayout.Footer footer = EditorLayout.footer(width, height, new int[0],
                new int[] { EditorLayout.buttonWidth(font.width(CommonComponents.GUI_CANCEL), 70) });
        Rect cancel = footer.right()[0];
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(cancel.x(), cancel.y(), cancel.w(), cancel.h()).build());
        filter();
    }

    private void filter() {
        shown.clear();
        String needle = search.trim().toLowerCase(Locale.ROOT);
        for (Choice choice : choices) {
            String text = choice.label().getString() + " " + (choice.detail() == null ? "" : choice.detail().getString());
            if (needle.isEmpty() || text.toLowerCase(Locale.ROOT).contains(needle)) {
                shown.add(choice);
            }
        }
        bar.setOffset(0);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderDirtBackground(graphics);
        Vanilla.inset(graphics, 0, EditorLayout.BODY_TOP - 2, width, EditorLayout.footerTop(height) - 2);
        Vanilla.title(graphics, font, title, width / 2, EditorLayout.TITLE_Y, width - 16);
        Vanilla.box(graphics, list.x(), list.y(), list.right(), list.bottom());
        bar.update(list, shown.size() * ROW, list.h() - 4);
        int right = bar.contentRight(list, 1);
        graphics.enableScissor(list.x() + 1, list.y() + 1, list.right() - 1, list.bottom() - 1);
        for (int i = bar.offset() / ROW; i < shown.size(); i++) {
            int y = list.y() + 2 + i * ROW - bar.offset();
            if (y > list.bottom()) {
                break;
            }
            Choice choice = shown.get(i);
            boolean over = list.contains(mouseX, mouseY) && mouseX < right && mouseY >= y && mouseY < y + ROW;
            if (over) {
                graphics.fill(list.x() + 1, y, right, y + ROW, 0x30FFFFFF);
            }
            int x = list.x() + 4;
            if (!choice.icon().isEmpty()) {
                graphics.renderFakeItem(choice.icon(), x, y + 4);
                x += 20;
            } else if (choice.colors().length > 0) {
                Vanilla.entityBox(graphics, x, y + 3, x + 18, y + 21);
                int n = choice.colors().length;
                for (int c = 0; c < n; c++) {
                    graphics.fill(x + 2 + c * 14 / n, y + 5, x + 2 + (c + 1) * 14 / n, y + 19, choice.colors()[c]);
                }
                x += 22;
            }
            int room = right - x - 4;
            if (choice.detail() == null) {
                Vanilla.scrolling(graphics, font, choice.label(), x, y + 8, room, 0xFFFFFF, false);
            } else {
                Vanilla.scrolling(graphics, font, choice.label(), x, y + 3, room, 0xFFFFFF, false);
                Vanilla.scrolling(graphics, font, choice.detail(), x, y + 13, room, 0x909090, false);
            }
        }
        graphics.disableScissor();
        bar.render(graphics);
        if (shown.isEmpty()) {
            Vanilla.centered(graphics, font, Component.translatable("screen.jaams_weaponry_ex.no_results"), list.x(),
                    list.right(), list.y() + 12, 0x909090, true);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        bar.update(list, shown.size() * ROW, list.h() - 4);
        if (bar.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && list.contains(mouseX, mouseY) && mouseX < bar.contentRight(list, 1)) {
            int index = (int) ((mouseY - list.y() - 2 + bar.offset()) / ROW);
            if (index >= 0 && index < shown.size()) {
                minecraft.setScreen(parent);
                shown.get(index).action().run();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return bar.mouseDragged(mouseY) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        bar.release();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        bar.scroll((int) (-amount * ROW));
        return true;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
