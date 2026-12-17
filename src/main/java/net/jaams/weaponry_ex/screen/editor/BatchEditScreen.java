package net.jaams.weaponry_ex.screen.editor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import com.google.gson.JsonArray;
import com.google.gson.JsonPrimitive;

import net.jaams.weaponry_ex.screen.Vanilla;
import net.jaams.weaponry_ex.screen.WeaponIcon;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles;
import net.jaams.weaponry_ex.screen.data.EditorValues;
import net.jaams.weaponry_ex.screen.data.Palettes;
import net.jaams.weaponry_ex.screen.layout.EditorLayout;
import net.jaams.weaponry_ex.screen.layout.Rect;
import net.jaams.weaponry_ex.screen.widget.ScrollBar;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * One change to many definitions at once: tick the definitions on the left, turn on the changes wanted on the right
 * (a colour, durability times a number, damage plus a number, a rarity...) and apply them. They are changed like any
 * edit (unsaved, with undo per file) or applied and saved in one go.
 */
@OnlyIn(Dist.CLIENT)
public class BatchEditScreen extends Screen {
    private static final int ROW = 14;

    /** A change: its name, what a value must look like, and what it does to a definition's JSON. */
    private record Change(String key, String fallback, Predicate<String> valid, ChangeAction action) {
    }

    private interface ChangeAction {
        void apply(com.google.gson.JsonObject json, String value);
    }

    private final DefinitionEditorScreen parent;
    private final List<DefinitionEditorScreen.Draft> drafts;
    private final Consumer<List<DefinitionEditorScreen.Draft>> save;
    private final Set<DefinitionEditorScreen.Draft> picked = new LinkedHashSet<>();
    private final List<Change> changes = new ArrayList<>();
    private final boolean[] on;
    private final String[] values;
    private final ScrollBar bar = new ScrollBar();
    private Rect list = Rect.EMPTY;
    private Button applyButton;
    private Button saveButton;

    BatchEditScreen(DefinitionEditorScreen parent, List<DefinitionEditorScreen.Draft> drafts,
            DefinitionEditorScreen.Draft current, Consumer<List<DefinitionEditorScreen.Draft>> save) {
        super(Component.translatable("screen.jaams_weaponry_ex.batch.title"));
        this.parent = parent;
        this.drafts = drafts;
        this.save = save;
        if (current != null) {
            picked.add(current);
        }
        Predicate<String> color = WeaponIcon::validColor;
        Predicate<String> number = text -> text.matches("-?\\d+(\\.\\d+)?");
        changes.add(new Change("color", "#B4B4DC", color, (json, v) -> set(json, "properties.color", new JsonPrimitive(v))));
        changes.add(new Change("handle_color", "#3A2A1E", WeaponIcon::validOptionalColor,
                (json, v) -> set(json, "properties.handle_color", v.isBlank() ? null : new JsonPrimitive(v))));
        changes.add(new Change("palette", "amethyst", text -> text.isBlank() || preset(text) != null || colors(text) != null,
                (json, v) -> {
                    List<String> colors = preset(v) != null ? preset(v) : colors(v);
                    JsonArray array = null;
                    if (colors != null && !v.isBlank()) {
                        array = new JsonArray();
                        colors.forEach(array::add);
                    }
                    set(json, "properties.palette", array);
                }));
        changes.add(new Change("name_color", "#FFAA00", WeaponIcon::validOptionalColor,
                (json, v) -> set(json, "properties.name_color", v.isBlank() ? null : new JsonPrimitive(v))));
        changes.add(new Change("durability_times", "1.25", number, (json, v) -> {
            double now = DefinitionFiles.number(json, "properties.durability", 1461);
            set(json, "properties.durability", new JsonPrimitive(Math.max(1, Math.round(now * Double.parseDouble(v)))));
        }));
        changes.add(new Change("damage_plus", "1", number, (json, v) -> {
            double now = DefinitionFiles.number(json, "properties.attack_damage_bonus", 0);
            set(json, "properties.attack_damage_bonus", new JsonPrimitive(now + Double.parseDouble(v)));
        }));
        changes.add(new Change("enchantability", "14", text -> text.matches("\\d+"),
                (json, v) -> set(json, "properties.enchantability", new JsonPrimitive(Integer.parseInt(v)))));
        changes.add(new Change("rarity", "rare", EditorValues.RARITIES::contains,
                (json, v) -> set(json, "properties.rarity", new JsonPrimitive(v))));
        changes.add(new Change("glint", "always", EditorValues.GLINTS::contains,
                (json, v) -> set(json, "properties.glint", new JsonPrimitive(v))));
        changes.add(new Change("emissive", "material", EditorValues.EMISSIVE::contains,
                (json, v) -> set(json, "properties.emissive", new JsonPrimitive(v))));
        changes.add(new Change("dyeable", "true", text -> text.equals("true") || text.equals("false"),
                (json, v) -> set(json, "properties.dyeable", new JsonPrimitive(Boolean.parseBoolean(v)))));
        changes.add(new Change("enabled", "true", text -> text.equals("true") || text.equals("false"),
                (json, v) -> json.addProperty("enabled", Boolean.parseBoolean(v))));
        on = new boolean[changes.size()];
        values = new String[changes.size()];
        for (int i = 0; i < changes.size(); i++) {
            values[i] = changes.get(i).fallback();
        }
    }

    private static void set(com.google.gson.JsonObject json, String path, com.google.gson.JsonElement value) {
        DefinitionFiles.set(json, path, value);
    }

    private static List<String> preset(String text) {
        for (Palettes.Preset preset : Palettes.PRESETS) {
            if (preset.id().equals(text.trim())) {
                return preset.colors();
            }
        }
        return null;
    }

    /** "#111111, #888888, #FFFFFF" as its colours (two or more), or null. */
    private static List<String> colors(String text) {
        List<String> out = new ArrayList<>();
        for (String part : text.split(",")) {
            if (!WeaponIcon.validColor(part.trim())) {
                return null;
            }
            out.add(part.trim());
        }
        return out.size() >= 2 ? out : null;
    }

    @Override
    protected void init() {
        int top = EditorLayout.BODY_TOP + 2;
        int bottom = EditorLayout.bodyBottom(height);
        int listW = Math.max(110, Math.min(170, width / 3));
        int formW = Math.min(300, width - listW - 3 * EditorLayout.GAP - 8);
        int left = (width - listW - EditorLayout.GAP - formW) / 2;
        list = Rect.of(left, top + 20, left + listW, bottom);
        // "All" and "None" over the list.
        Rect[] pick = EditorLayout.split(new Rect(left, top, listW, 18), 2, -1, -1);
        addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.batch.all"), b -> {
            picked.addAll(drafts);
            refresh();
        }).bounds(pick[0].x(), pick[0].y(), pick[0].w(), 18).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.batch.none"), b -> {
            picked.clear();
            refresh();
        }).bounds(pick[1].x(), pick[1].y(), pick[1].w(), 18).build());

        // The changes: a switch with the change's name, and its value.
        int x = list.right() + EditorLayout.GAP;
        int y = top;
        int switchW = formW * 11 / 20;
        for (int i = 0; i < changes.size() && y + 18 <= bottom; i++) {
            int index = i;
            Change change = changes.get(i);
            addRenderableWidget(CycleButton.onOffBuilder(on[i]).create(x, y, switchW, 18,
                    Component.translatable("screen.jaams_weaponry_ex.batch." + change.key()), (b, value) -> {
                        on[index] = value;
                        refresh();
                    })).setTooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.batch." + change.key()
                            + ".tooltip")));
            EditBox box = new EditBox(font, x + switchW + 3, y + 1, formW - switchW - 4, 16,
                    Component.translatable("screen.jaams_weaponry_ex.batch." + change.key()));
            box.setMaxLength(256);
            box.setValue(values[i]);
            box.setTextColor(change.valid().test(values[i]) ? 0xE0E0E0 : 0xFF5555);
            box.setResponder(text -> {
                values[index] = text.trim();
                box.setTextColor(change.valid().test(values[index]) ? 0xE0E0E0 : 0xFF5555);
                refresh();
            });
            addRenderableWidget(box);
            y += 20;
        }

        EditorLayout.Footer footer = EditorLayout.footer(width, height,
                new int[] { EditorLayout.buttonWidth(font.width(CommonComponents.GUI_CANCEL), 70) },
                new int[] { EditorLayout.buttonWidth(font.width(Component.translatable("screen.jaams_weaponry_ex.batch.apply")), 70),
                        EditorLayout.buttonWidth(font.width(Component.translatable("screen.jaams_weaponry_ex.batch.save")), 70) });
        Rect cancel = footer.left()[0];
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(cancel.x(), cancel.y(), cancel.w(), cancel.h()).build());
        Rect apply = footer.right()[0];
        applyButton = addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.batch.apply"),
                b -> finish(false)).bounds(apply.x(), apply.y(), apply.w(), apply.h())
                .tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.batch.apply.tooltip"))).build());
        Rect saveCell = footer.right()[1];
        saveButton = addRenderableWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.batch.save"),
                b -> finish(true)).bounds(saveCell.x(), saveCell.y(), saveCell.w(), saveCell.h())
                .tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.batch.save.tooltip"))).build());
        refresh();
    }

    /** "Apply" works when definitions are ticked and every change turned on has a value that fits. */
    private void refresh() {
        boolean any = false;
        boolean fits = true;
        for (int i = 0; i < changes.size(); i++) {
            if (on[i]) {
                any = true;
                fits &= changes.get(i).valid().test(values[i]);
            }
        }
        boolean ready = any && fits && !picked.isEmpty();
        if (applyButton != null) {
            applyButton.active = ready;
            saveButton.active = ready;
        }
    }

    private void finish(boolean andSave) {
        List<DefinitionEditorScreen.Draft> changed = new ArrayList<>();
        for (DefinitionEditorScreen.Draft draft : drafts) {
            if (!picked.contains(draft)) {
                continue;
            }
            for (int i = 0; i < changes.size(); i++) {
                if (on[i] && changes.get(i).valid().test(values[i])) {
                    changes.get(i).action().apply(draft.json, values[i]);
                }
            }
            draft.dirty = true;
            changed.add(draft);
        }
        if (andSave) {
            save.accept(changed);
        }
        Vanilla.toast(title, Component.translatable(andSave ? "screen.jaams_weaponry_ex.batch.saved"
                : "screen.jaams_weaponry_ex.batch.applied", changed.size()), false);
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderDirtBackground(graphics);
        Vanilla.inset(graphics, 0, EditorLayout.BODY_TOP - 2, width, EditorLayout.footerTop(height) - 2);
        Vanilla.title(graphics, font, title, width / 2, EditorLayout.TITLE_Y, width - 16);
        Vanilla.box(graphics, list.x(), list.y(), list.right(), list.bottom());
        bar.update(list, drafts.size() * ROW, list.h() - 4);
        int right = bar.contentRight(list, 1);
        graphics.enableScissor(list.x() + 1, list.y() + 1, list.right() - 1, list.bottom() - 1);
        for (int i = bar.offset() / ROW; i < drafts.size(); i++) {
            int y = list.y() + 2 + i * ROW - bar.offset();
            if (y > list.bottom()) {
                break;
            }
            DefinitionEditorScreen.Draft draft = drafts.get(i);
            boolean ticked = picked.contains(draft);
            if (list.contains(mouseX, mouseY) && mouseX < right && mouseY >= y && mouseY < y + ROW) {
                graphics.fill(list.x() + 1, y, right, y + ROW, 0x30FFFFFF);
            }
            // The tick box, the tier's colour, its name.
            Vanilla.entityBox(graphics, list.x() + 3, y + 2, list.x() + 13, y + 12);
            if (ticked) {
                graphics.fill(list.x() + 5, y + 4, list.x() + 11, y + 10, 0xFF55FF55);
            }
            String color = DefinitionFiles.string(draft.json, "properties.color");
            graphics.fill(list.x() + 16, y + 3, list.x() + 24, y + 11, WeaponIcon.validColor(color)
                    ? WeaponIcon.parseColor(color) : 0xFFFFFFFF);
            Component name = Component.literal(draft.name()).withStyle(draft.dirty ? ChatFormatting.YELLOW : ChatFormatting.WHITE);
            Vanilla.scrolling(graphics, font, name, list.x() + 27, y + 3, right - list.x() - 30, 0xFFFFFF, false);
        }
        graphics.disableScissor();
        bar.render(graphics);
        Component count = Component.translatable("screen.jaams_weaponry_ex.batch.count", picked.size(), drafts.size());
        Vanilla.centered(graphics, font, count, list.x(), list.right(), list.bottom() + 3, 0x909090, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        bar.update(list, drafts.size() * ROW, list.h() - 4);
        if (bar.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && list.contains(mouseX, mouseY) && mouseX < bar.contentRight(list, 1)) {
            int index = (int) ((mouseY - list.y() - 2 + bar.offset()) / ROW);
            if (index >= 0 && index < drafts.size()) {
                DefinitionEditorScreen.Draft draft = drafts.get(index);
                if (!picked.remove(draft)) {
                    picked.add(draft);
                }
                refresh();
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
