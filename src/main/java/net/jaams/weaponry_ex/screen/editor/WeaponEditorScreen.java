package net.jaams.weaponry_ex.screen.editor;

import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.screen.WeaponIcon;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles.Kind;
import net.jaams.weaponry_ex.screen.data.EditorValues;
import net.jaams.weaponry_ex.screen.layout.Rect;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The Weapon Editor: a single weapon with stats of its own (the files of the item folder), without the materials a tier
 * makes. The preview shows the weapon big in its colour with its numbers, and every kind of weapon under it: a click
 * makes the weapon that kind (the same as typing it in "Weapon").
 */
@OnlyIn(Dist.CLIENT)
public final class WeaponEditorScreen extends DefinitionEditorScreen {

    public WeaponEditorScreen(Screen parent) {
        this(parent, null);
    }

    public WeaponEditorScreen(Screen parent, @Nullable String openId) {
        super(Component.translatable("screen.jaams_weaponry_ex.weapon_editor"), parent, Kind.ITEM, openId);
    }

    @Override
    protected List<Section> sections() {
        return List.of(Section.GENERAL, Section.STATS, Section.TEXTURES, Section.RECIPE, Section.EFFECTS, Section.WORLD,
                Section.TEXT);
    }

    @Override
    protected List<Row> ownRows(Section section) {
        List<Row> rows = new ArrayList<>();
        if (section == Section.GENERAL) {
            rows.add(pick("weapon", EditorValues::weapons,
                    (graphics, value, x, y) -> WeaponIcon.weapon(graphics, value, look(value), x, y, 1)));
        }
        return rows;
    }

    @Nullable
    private WeaponSpec weapon() {
        return WeaponSpec.byName(DefinitionFiles.string(json(), "weapon").trim());
    }

    /**
     * The weapon of the file big with its numbers and the balance (or its recipe), then every kind of weapon: a click
     * makes the file that kind. Hovering a kind only shows its name, so nothing moves under the mouse.
     */
    @Override
    protected int renderPreview(GuiGraphics graphics, Rect area, int mouseX, int mouseY) {
        WeaponSpec current = weapon();
        int y = area.y();
        if (current != null) {
            String name = DefinitionFiles.string(json(), "display_name");
            y = renderDetail(graphics, current, Component.literal(name.isBlank() ? selected.id() : name), area.x(), y,
                    area.w(), 64) + 8;
            y = renderExtra(graphics, current, area.x(), y, area.w(), y + 200, mouseX, mouseY) + 6;
        } else {
            label(graphics, Component.translatable("screen.jaams_weaponry_ex.preview.no_weapon").withStyle(ChatFormatting.RED),
                    area.x(), y, area.w());
            y += 20;
        }
        graphics.fill(area.x(), y - 5, area.right(), y - 4, 0x30FFFFFF);
        label(graphics, Component.translatable("screen.jaams_weaponry_ex.preview.kind").withStyle(ChatFormatting.GOLD),
                area.x(), y, area.w());
        List<WeaponSpec> kinds = WeaponSpec.WEAPONS;
        List<Rect> cells = slotGrid(new Rect(area.x(), y + 12, area.w(), 1000), kinds.size());
        for (int i = 0; i < kinds.size(); i++) {
            WeaponSpec spec = kinds.get(i);
            Rect cell = cells.get(i);
            slot(graphics, spec.name(), cell.x(), cell.y(), false, spec == current, mouseX, mouseY);
        }
        return cells.isEmpty() ? y + 12 : cells.get(cells.size() - 1).bottom() + 4;
    }

    @Override
    protected List<Component> slotTooltip(String weapon) {
        WeaponSpec spec = WeaponSpec.byName(weapon);
        if (spec == null) {
            return List.of();
        }
        Component name = EditorValues.weaponName(spec);
        return spec == weapon() ? List.of(name, Component.translatable("screen.jaams_weaponry_ex.slot.current")
                .withStyle(ChatFormatting.GRAY)) : List.of(name, Component.translatable("screen.jaams_weaponry_ex.slot.make",
                        name.getString().toLowerCase(java.util.Locale.ROOT)).withStyle(ChatFormatting.GRAY));
    }

    /** Only a weapon whose texture has a handle layer offers a handle colour. */
    @Override
    protected boolean hasHandle() {
        WeaponSpec spec = weapon();
        if (spec == null) {
            return true;
        }
        net.jaams.weaponry_ex.screen.WeaponIcon.Pixels pixels = net.jaams.weaponry_ex.screen.WeaponIcon.pixels(spec.name(), false);
        if (pixels == null) {
            return true;
        }
        if (pixels.handle() == null) {
            return false;
        }
        for (int pixel : pixels.handle()) {
            if ((pixel >>> 24) != 0) {
                return true;
            }
        }
        return false;
    }

    /** A single weapon: its look is the file's, set under "*" (it stays when the weapon type changes). */
    @Override
    protected boolean texturesPerWeapon() {
        return false;
    }

    @Override
    protected boolean clickWeapon(String weapon) {
        if (weapon.equals(DefinitionFiles.string(json(), "weapon").trim())) {
            return false;
        }
        DefinitionFiles.set(json(), "weapon", new JsonPrimitive(weapon));
        return true;
    }
}
