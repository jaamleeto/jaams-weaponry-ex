package net.jaams.weaponry_ex.screen.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import net.jaams.weaponry_ex.screen.Vanilla;
import net.jaams.weaponry_ex.screen.layout.EditorLayout;
import net.jaams.weaponry_ex.screen.layout.Rect;
import net.jaams.weaponry_ex.screen.widget.ScrollBar;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * A searchable list of values (items, effects, entities, weapons, rarities...) to pick one for a field. The value picked
 * goes in the field; the field still takes any value typed, so ids this list does not know (of other mods, of tags) fit
 * too. A click picks.
 */
@OnlyIn(Dist.CLIENT)
public final class PickerScreen extends Screen {
    private static final int ROW = 20;

    /** What is drawn before a value: its item, the weapon's icon, nothing. */
    @FunctionalInterface
    public interface Icons {
        void draw(GuiGraphics graphics, String value, int x, int y);

        Icons NONE = (graphics, value, x, y) -> {
        };

        /** The item of the id, when there is one. */
        Icons ITEMS = (graphics, value, x, y) -> {
            ResourceLocation id = ResourceLocation.tryParse(value);
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                graphics.renderFakeItem(new ItemStack(BuiltInRegistries.ITEM.get(id)), x, y);
            }
        };
    }

    private final Screen parent;
    private final List<String> values;
    private final Icons icons;
    private final String current;
    private final Consumer<String> onPick;
    private final List<String> shown = new ArrayList<>();
    private final ScrollBar bar = new ScrollBar();
    private String search = "";
    private Rect list = Rect.EMPTY;

    public PickerScreen(Screen parent, Component title, List<String> values, Icons icons, String current,
            Consumer<String> onPick) {
        super(title);
        this.parent = parent;
        this.values = values;
        this.icons = icons;
        this.current = current;
        this.onPick = onPick;
    }

    @Override
    protected void init() {
        int w = Math.min(320, width - 24);
        int left = (width - w) / 2;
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
        list = Rect.of(left, EditorLayout.BODY_TOP + 2, left + w, EditorLayout.bodyBottom(height));
        EditorLayout.Footer footer = EditorLayout.footer(width, height, new int[0],
                new int[] { EditorLayout.buttonWidth(font.width(CommonComponents.GUI_CANCEL), 70) });
        Rect cancel = footer.right()[0];
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(cancel.x(), cancel.y(), cancel.w(), cancel.h()).build());
        filter();
        int index = shown.indexOf(current);
        if (index >= 0) {
            bar.update(list, shown.size() * ROW, list.h() - 4);
            bar.setOffset(index * ROW - list.h() / 2);
        }
    }

    private void filter() {
        shown.clear();
        String needle = search.trim().toLowerCase(Locale.ROOT);
        for (String value : values) {
            if (needle.isEmpty() || value.toLowerCase(Locale.ROOT).contains(needle)) {
                shown.add(value);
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
        int first = bar.offset() / ROW;
        for (int i = first; i < shown.size(); i++) {
            int y = list.y() + 2 + i * ROW - bar.offset();
            if (y > list.bottom()) {
                break;
            }
            String value = shown.get(i);
            boolean over = list.contains(mouseX, mouseY) && mouseX < right && mouseY >= y && mouseY < y + ROW;
            if (value.equals(current)) {
                graphics.fill(list.x() + 1, y, right, y + ROW, 0x8055FF55);
            } else if (over) {
                graphics.fill(list.x() + 1, y, right, y + ROW, 0x30FFFFFF);
            }
            icons.draw(graphics, value, list.x() + 3, y + 2);
            Vanilla.scrolling(graphics, font, value, list.x() + 23, y + 6, right - list.x() - 27, 0xE0E0E0, false);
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
                onPick.accept(shown.get(index));
                minecraft.setScreen(parent);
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
