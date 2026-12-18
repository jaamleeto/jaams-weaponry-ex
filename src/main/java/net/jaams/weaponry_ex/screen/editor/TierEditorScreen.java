package net.jaams.weaponry_ex.screen.editor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.data.ItemFilters;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.TierSection;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.screen.Vanilla;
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
 * The Tier Editor: a tier makes a whole set of weapons and two material items. The preview shows every weapon a tier
 * can make, in the colour of the tier; a click leaves one out or adds it back (one ranged weapon at a time, unless the
 * tier names its weapons itself). Under them, the two materials, and the weapon under the mouse big with its numbers.
 */
@OnlyIn(Dist.CLIENT)
public final class TierEditorScreen extends DefinitionEditorScreen {

    public TierEditorScreen(Screen parent) {
        this(parent, null);
    }

    public TierEditorScreen(Screen parent, @Nullable String openId) {
        super(Component.translatable("screen.jaams_weaponry_ex.tier_editor"), parent, Kind.TIER, openId);
    }

    @Override
    protected List<Section> sections() {
        return List.of(Section.GENERAL, Section.STATS, Section.TEXTURES, Section.RECIPE, Section.EFFECTS, Section.WORLD,
                Section.TEXT);
    }

    @Override
    protected List<Row> ownRows(Section section) {
        return new ArrayList<>();
    }

    /** The weapons a tier can make: all but those only a single weapon file can be (the gauntlet). */
    private static List<WeaponSpec> candidates() {
        List<WeaponSpec> out = new ArrayList<>();
        for (String name : WeaponSpec.TAB_ORDER) {
            WeaponSpec spec = WeaponSpec.byName(name);
            if (spec != null && !spec.itemOnly()) {
                out.add(spec);
            }
        }
        return out;
    }

    @Override
    protected int renderPreview(GuiGraphics graphics, Rect area, int mouseX, int mouseY) {
        TierDefinition def = definition();
        List<WeaponSpec> made = def == null ? List.of() : def.weapons();
        List<WeaponSpec> all = candidates();

        Component heading = Component.translatable("screen.jaams_weaponry_ex.preview.weapons", made.size(), all.size())
                .withStyle(ChatFormatting.GOLD);
        label(graphics, heading, area.x(), area.y(), area.w());
        hint(graphics, area, mouseX, mouseY, heading);
        List<Rect> cells = slotGrid(new Rect(area.x(), area.y() + 12, area.w(), area.h()), all.size());
        for (int i = 0; i < all.size(); i++) {
            WeaponSpec spec = all.get(i);
            Rect cell = cells.get(i);
            slot(graphics, spec.name(), cell.x(), cell.y(), !made.contains(spec), spec.name().equals(focusWeapon), mouseX, mouseY);
        }
        int y = cells.isEmpty() ? area.y() + 12 : cells.get(cells.size() - 1).bottom() + 8;

        // The two materials: their item names, as the tier will register them.
        if (def != null && def.hasMaterials()) {
            label(graphics, Component.translatable("screen.jaams_weaponry_ex.preview.materials").withStyle(ChatFormatting.GOLD),
                    area.x(), y, area.w());
            y += 12;
            TierSection.MaterialType type = def.getMaterialType();
            String[] names = { def.naturalHeavyName(), def.naturalDoubleName() };
            TierSection.Density[] densities = { TierSection.Density.HEAVY, TierSection.Density.LIGHT };
            // Side by side when both names have room, else one under the other: a name never runs over the other.
            boolean stacked = area.w() < 2 * 110;
            int half = stacked ? area.w() : area.w() / 2;
            for (int i = 0; i < 2; i++) {
                int x = area.x() + (stacked ? 0 : i * half);
                int sy = y + (stacked ? i * 22 : 0);
                Vanilla.entityBox(graphics, x, sy, x + 18, sy + 18);
                graphics.fill(x + 1, sy + 1, x + 17, sy + 17, 0xFF8B8B8B);
                WeaponIcon.material(graphics, type.baseModelName(densities[i]), color(),
                        def.textures == null ? null : def.textures.material(i == 0), x + 1, sy + 1, 1);
                Vanilla.scrolling(graphics, font, names[i], x + 22, sy + 5, half - 28, 0xC0C0C0, false);
            }
            y += stacked ? 48 : 26;
        }

        // The weapon under the mouse (or the last clicked, or the first made) big, with its numbers.
        WeaponSpec focus = focusWeapon == null ? null : WeaponSpec.byName(focusWeapon);
        if (focus == null && !made.isEmpty()) {
            focus = made.get(0);
        }
        if (focus != null && area.bottom() - y > 30) {
            graphics.fill(area.x(), y - 3, area.right(), y - 2, 0x30FFFFFF);
            // Room is kept under the big view for the balance (or, in Recipe, the recipe).
            int detailMax = Math.max(16, Math.min(64, area.bottom() - y - 96));
            int below = renderDetail(graphics, focus, weaponName(def, focus), area.x(), y + 2, area.w(), detailMax);
            y = renderExtra(graphics, focus, area.x(), below + 6, area.w(), area.bottom(), mouseX, mouseY);
        }
        return y;
    }

    /** The heading of the weapons tells, on hover, what the clicks do. */
    private void hint(GuiGraphics graphics, Rect area, int mouseX, int mouseY, Component heading) {
        if (mouseX >= area.x() && mouseX < area.x() + font.width(heading) && mouseY >= area.y() - 1 && mouseY < area.y() + 9) {
            setTooltipForNextRenderPass(font.split(Component.translatable("screen.jaams_weaponry_ex.preview.weapons.tooltip"), 220));
        }
    }

    /** The name the weapon gets: its own override, else the tier's name and the weapon's. */
    private Component weaponName(@Nullable TierDefinition def, WeaponSpec spec) {
        String code = net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected();
        String override = def == null ? null : def.overriddenName(spec, code);
        if (override != null) {
            return Component.literal(override);
        }
        String name = DefinitionFiles.string(json(), "display_name");
        return Component.literal(name.isBlank() ? selected.id() : name).append(" ").append(EditorValues.weaponName(spec));
    }

    @Override
    protected List<Component> slotTooltip(String weapon) {
        WeaponSpec spec = WeaponSpec.byName(weapon);
        TierDefinition def = definition();
        if (spec == null) {
            return List.of();
        }
        boolean made = def != null && def.weapons().contains(spec);
        Integer rarity = EditorValues.rarity(json()).color.getColor();
        return List.of(weaponName(def, spec).copy().withStyle(style -> style.withColor(rarity == null ? 0xFFFFFF : rarity)),
                Component.translatable(made ? "screen.jaams_weaponry_ex.slot.made" : "screen.jaams_weaponry_ex.slot.left_out")
                        .withStyle(made ? ChatFormatting.GREEN : ChatFormatting.RED),
                Component.translatable(baseTier() && made && !net.jaams.weaponry_ex.registry.BaseTiers.registeredByBase(
                        baseItemId(spec)) ? "screen.jaams_weaponry_ex.slot.base_added"
                        : "screen.jaams_weaponry_ex.slot.click").withStyle(ChatFormatting.GRAY),
                Component.translatable(made ? "screen.jaams_weaponry_ex.slot.right_out" : "screen.jaams_weaponry_ex.slot.right_in")
                        .withStyle(ChatFormatting.GRAY));
    }

    /** A left click only picks the weapon shown big (see the base screen); the right click makes it or leaves it out. */
    @Override
    protected boolean clickWeapon(String weapon) {
        return false;
    }

    @Override
    protected boolean toggleWeapon(String weapon) {
        TierDefinition def = definition();
        if (def == null) {
            return false;
        }
        boolean made = def.weapons().stream().anyMatch(spec -> spec.name().equals(weapon));
        List<String> only = strings("tier.only_items");
        boolean restricted = !only.isEmpty() && !ItemFilters.isWildcarded(only);
        if (restricted) {
            // The tier names its weapons: the click adds the weapon to that list or takes it out.
            if (made) {
                only.remove(weapon);
            } else {
                only.add(weapon);
                remove("tier.exclude_items", weapon);
            }
            put("tier.only_items", only);
            return true;
        }
        if (!made && WeaponSpec.RANGED_WEAPONS.contains(weapon)) {
            // One ranged weapon per tier: the click makes this the one.
            DefinitionFiles.set(json(), "tier.ranged_tiered", new JsonPrimitive(weapon));
            remove("tier.exclude_items", weapon);
            return true;
        }
        List<String> exclude = strings("tier.exclude_items");
        if (made) {
            exclude.add(weapon);
        } else {
            exclude.removeIf(each -> each.toLowerCase(Locale.ROOT).equals(weapon));
        }
        put("tier.exclude_items", exclude);
        return true;
    }

    private List<String> strings(String path) {
        List<String> out = new ArrayList<>();
        JsonElement value = DefinitionFiles.get(json(), path);
        if (value != null && value.isJsonArray()) {
            value.getAsJsonArray().forEach(each -> out.add(each.getAsString()));
        }
        return out;
    }

    private void put(String path, List<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        DefinitionFiles.set(json(), path, array);
    }

    private void remove(String path, String value) {
        List<String> values = strings(path);
        if (values.remove(value)) {
            put(path, values);
        }
    }
}
