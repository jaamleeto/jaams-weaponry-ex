package net.jaams.weaponry_ex.screen;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.TierSection;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.diag.TierIssue;
import net.jaams.weaponry_ex.diag.TierReport;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles.Entry;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles.Kind;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles.Origin;
import net.jaams.weaponry_ex.screen.data.EditorValues;
import net.jaams.weaponry_ex.screen.editor.ProblemsScreen;
import net.jaams.weaponry_ex.screen.editor.TierEditorScreen;
import net.jaams.weaponry_ex.screen.editor.WeaponEditorScreen;
import net.jaams.weaponry_ex.screen.layout.ConfigLayout;
import net.jaams.weaponry_ex.screen.layout.EditorLayout;
import net.jaams.weaponry_ex.screen.layout.Rect;
import net.jaams.weaponry_ex.screen.widget.CategoryButton;
import net.jaams.weaponry_ex.screen.widget.IconButton;
import net.jaams.weaponry_ex.screen.widget.ScrollBar;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.fml.ModLoadingContext;

/**
 * The config screen of Jaam's Weaponry: Extended (Mods > Jaam's Weaponry: Extended > Config), laid out as the one of
 * Jaam's Combat by {@link ConfigLayout}:
 *
 * <pre>
 *                     [ Tiers ] [ Weapons ] [ Tools ]
 *  ┌ [search  ] ┬ Tier name                 ✎ ⧉ + 📁 ┬ Weapon      ┐
 *  │ Amethyst   │ Loaded · 30 weapons, 2 materials   │ numbers, or │
 *  │ Example  2 │ Weapons ▢▢▢▢▢▢▢▢▢▢▢▢▢▢▢▢          │ the issues  │
 *  │ ...      ▮ │ Materials ▢ heavy  ▢ double        │ of the file │
 *  │            │ Durability 1800 ...                │             │
 *  ├────────────┴────────────────────────────────────┴─────────────┤
 *  │ [New tier]       2 saved files are used after a restart [Done] │
 *  └────────────────────────────────────────────────────────────────┘
 * </pre>
 *
 * The sidebar lists the definition files (with the number of errors, red, or of warnings, yellow); the content shows
 * what the selected one makes, in its colour; the panel the numbers of the weapon under the mouse, or the issues of the
 * file. Editing happens in the Tier Editor and the Weapon Editor (the pencil, a weapon clicked, or the Tools tab).
 */
@OnlyIn(Dist.CLIENT)
public final class WeaponryConfigScreen extends Screen {

    private enum Tab {
        TIERS, WEAPONS, TOOLS
    }

    private final Screen parent;
    private ConfigLayout layout;
    private Tab tab = Tab.TIERS;
    private String search = "";
    @Nullable
    private String selectedId;
    private List<Entry> entries = List.of();
    private final Map<String, CategoryButton> entryButtons = new LinkedHashMap<>();
    /** The issues of each file, worked out when the screen is laid out (not on every frame). */
    private final Map<String, TierReport> reports = new LinkedHashMap<>();
    private int entryScroll;
    private final ScrollBar entryBar = new ScrollBar();
    @Nullable
    private String hoveredWeapon;
    private final Map<String, Rect> weaponSlots = new LinkedHashMap<>();
    private int contentScroll;
    private int contentHeight;
    private final ScrollBar contentBar = new ScrollBar();
    @Nullable
    private EditorLayout.Footer footer;

    // Tools tab
    private final List<Button> toolButtons = new ArrayList<>();
    private ConfigLayout.Card[] cards = new ConfigLayout.Card[0];
    private int[] sectionTitles = new int[0];
    private int toolScroll;
    private final ScrollBar toolBar = new ScrollBar();

    private WeaponryConfigScreen(Screen parent) {
        super(Component.translatable("screen.jaams_weaponry_ex.configuration"));
        this.parent = parent;
    }

    public static void register(ModLoadingContext context) {
        context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((minecraft, parent) -> new WeaponryConfigScreen(parent)));
    }

    public static Screen create(Screen parent) {
        return new WeaponryConfigScreen(parent);
    }

    private Kind kind() {
        return tab == Tab.WEAPONS ? Kind.ITEM : Kind.TIER;
    }

    @Override
    protected void init() {
        layout = ConfigLayout.of(width, height, Tab.values().length, tab != Tab.TOOLS);
        entryButtons.clear();
        toolButtons.clear();
        reports.clear();
        restartCount = -1;
        addTabs();
        if (tab == Tab.TOOLS) {
            addTools();
        } else {
            entries = DefinitionFiles.list(kind());
            addEntries();
        }
        addFooter();
    }

    private void addTabs() {
        for (Tab each : Tab.values()) {
            Rect cell = layout.tabs[each.ordinal()];
            String key = "screen.jaams_weaponry_ex.tab." + each.name().toLowerCase(Locale.ROOT);
            Button button = addRenderableWidget(Button.builder(Component.translatable(key), b -> {
                tab = each;
                search = "";
                selectedId = null;
                entryScroll = 0;
                contentScroll = 0;
                rebuildWidgets();
            }).bounds(cell.x(), cell.y(), cell.w(), cell.h()).tooltip(Tooltip.create(Component.translatable(key + ".tooltip")))
                    .build());
            button.active = each != tab;
        }
    }

    // --------------------------------------------------------------------------------------------
    // Tiers and weapons tabs
    // --------------------------------------------------------------------------------------------

    private void addEntries() {
        Rect searchRect = layout.search;
        EditBox searchBox = new EditBox(font, searchRect.x(), searchRect.y(), searchRect.w(), searchRect.h(),
                Component.translatable("screen.jaams_weaponry_ex.search"));
        Vanilla.hint(searchBox, Component.translatable("screen.jaams_weaponry_ex.search").withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setValue(search);
        searchBox.setResponder(text -> {
            // Only the buttons shown change: the field keeps the keyboard.
            search = text;
            entryScroll = 0;
            layoutEntries();
        });
        addRenderableWidget(searchBox);

        for (Entry entry : entries) {
            CategoryButton button = new CategoryButton(entry.id(), Component.literal(entry.displayName()), b -> {
                selectedId = entry.id();
                contentScroll = 0;
                rebuildWidgets();
            });
            TierReport report = report(entry);
            int errors = report.count(TierIssue.Severity.ERROR);
            int warnings = report.count(TierIssue.Severity.WARN);
            button.changes = errors > 0 ? errors : warnings;
            button.countColor = errors > 0 ? 0xFF5555 : 0xFFFF55;
            button.setTooltip(Tooltip.create(Component.literal(entry.id()).withStyle(ChatFormatting.GRAY)));
            addRenderableWidget(button);
            entryButtons.put(entry.id(), button);
        }
        if (selectedId == null || !entryButtons.containsKey(selectedId)) {
            selectedId = entryButtons.isEmpty() ? null : entryButtons.keySet().iterator().next();
        }
        layoutEntries();

        // The icons at the right of the heading: edit, duplicate, new and the folder. Each says what it does.
        String[][] icons = { { "edit", "edit" }, { "duplicate", "duplicate" }, { "add", "new" }, { "folder", "folder" } };
        for (int i = 0; i < icons.length; i++) {
            String what = icons[i][1];
            Component name = Component.translatable("screen.jaams_weaponry_ex.heading." + what + "." + kindKey());
            Button.OnPress press = switch (what) {
                case "edit" -> b -> openEditor(selectedId);
                case "duplicate" -> b -> duplicate();
                case "new" -> b -> openEditor(null);
                default -> b -> openFolder();
            };
            Rect cell = layout.presetIcon(i, icons.length);
            IconButton icon = addRenderableWidget(IconButton.of(icons[i][0], name, press));
            icon.setPosition(cell.x(), cell.y());
            icon.active = selectedId != null || what.equals("new") || what.equals("folder");
        }
    }

    private String kindKey() {
        return kind() == Kind.TIER ? "tier" : "weapon";
    }

    private int visibleEntries() {
        return layout.visibleCategories();
    }

    /** The buttons of the files the search matches (all of them while it is empty). */
    private List<CategoryButton> shownEntries() {
        String needle = search.trim().toLowerCase(Locale.ROOT);
        List<CategoryButton> out = new ArrayList<>();
        for (Entry entry : entries) {
            CategoryButton button = entryButtons.get(entry.id());
            if (button != null && (needle.isEmpty() || entry.displayName().toLowerCase(Locale.ROOT).contains(needle)
                    || entry.id().contains(needle))) {
                out.add(button);
            }
        }
        return out;
    }

    private void layoutEntries() {
        List<CategoryButton> shown = shownEntries();
        entryButtons.values().forEach(button -> button.visible = false);
        int max = Math.max(0, shown.size() - visibleEntries());
        entryScroll = Mth.clamp(entryScroll, 0, max);
        int i = 0;
        for (CategoryButton button : shown) {
            Rect cell = layout.category(i, entryScroll, max > 0);
            button.setX(cell.x());
            button.setY(cell.y());
            button.setWidth(cell.w());
            button.visible = i >= entryScroll && i < entryScroll + visibleEntries();
            button.open = button.name.equals(selectedId);
            i++;
        }
    }

    @Nullable
    private Entry selected() {
        for (Entry entry : entries) {
            if (entry.id().equals(selectedId)) {
                return entry;
            }
        }
        return null;
    }

    private void openEditor(@Nullable String id) {
        minecraft.setScreen(kind() == Kind.TIER ? new TierEditorScreen(this, id) : new WeaponEditorScreen(this, id));
    }

    /** A copy of the selected definition, saved under a free id, opened in its editor. */
    private void duplicate() {
        Entry entry = selected();
        if (entry == null) {
            return;
        }
        var json = entry.json().deepCopy();
        String id = DefinitionFiles.freeId(kind(), entry.id() + "_copy", entries);
        json.addProperty("id", id);
        if (DefinitionFiles.save(kind(), json, null) == null) {
            Vanilla.toast(title, Component.translatable("screen.jaams_weaponry_ex.save.failed"), true);
            return;
        }
        openEditor(id);
    }

    private void openFolder() {
        try {
            java.nio.file.Files.createDirectories(DefinitionFiles.folder(kind()));
            net.minecraft.Util.getPlatform().openFile(DefinitionFiles.folder(kind()).toFile());
        } catch (java.io.IOException | RuntimeException e) {
            // Nothing to open.
        }
    }

    // --------------------------------------------------------------------------------------------
    // Tools tab
    // --------------------------------------------------------------------------------------------

    private enum Section {
        EDITORS, FILES
    }

    private record Tool(Section section, Component name, Component description, Function<Screen, Screen> open) {
    }

    private List<Tool> tools() {
        List<Tool> tools = new ArrayList<>();
        tools.add(new Tool(Section.EDITORS, Component.translatable("screen.jaams_weaponry_ex.tier_editor"),
                Component.translatable("screen.jaams_weaponry_ex.tool.tier_editor"), TierEditorScreen::new));
        tools.add(new Tool(Section.EDITORS, Component.translatable("screen.jaams_weaponry_ex.weapon_editor"),
                Component.translatable("screen.jaams_weaponry_ex.tool.weapon_editor"), WeaponEditorScreen::new));
        tools.add(new Tool(Section.EDITORS, Component.translatable("screen.jaams_weaponry_ex.tab_editor"),
                Component.translatable("screen.jaams_weaponry_ex.tool.tab_editor"),
                net.jaams.weaponry_ex.screen.editor.TabEditorScreen::new));
        tools.add(new Tool(Section.FILES, Component.translatable("screen.jaams_weaponry_ex.problems"),
                Component.translatable("screen.jaams_weaponry_ex.tool.problems"), this::allProblems));
        tools.add(new Tool(Section.FILES, Component.translatable("screen.jaams_weaponry_ex.tool.folder"),
                Component.translatable("screen.jaams_weaponry_ex.tool.folder.tooltip"), screen -> {
                    openFolder();
                    return null;
                }));
        return tools;
    }

    /** The issues of every definition, by file (both kinds). */
    private Screen allProblems(Screen parent) {
        List<ProblemsScreen.Group> groups = new ArrayList<>();
        for (Kind each : Kind.values()) {
            for (Entry entry : DefinitionFiles.list(each)) {
                TierReport report = DefinitionFiles.validate(each, entry.json());
                List<TierIssue> issues = report.issues().stream()
                        .filter(issue -> issue.severity() != TierIssue.Severity.INFO).toList();
                groups.add(new ProblemsScreen.Group(entry.displayName() + " (" + entry.source() + ")", issues));
            }
        }
        return new ProblemsScreen(parent, Component.translatable("screen.jaams_weaponry_ex.problems"), groups);
    }

    private int[] sectionSizes(List<Tool> tools) {
        int[] sizes = new int[Section.values().length];
        tools.forEach(tool -> sizes[tool.section().ordinal()]++);
        return sizes;
    }

    private void addTools() {
        for (Tool tool : tools()) {
            Button button = addRenderableWidget(Button.builder(tool.name(), b -> {
                Screen next = tool.open().apply(this);
                if (next != null) {
                    minecraft.setScreen(next);
                }
            }).bounds(0, 0, 10, 20).build());
            button.setTooltip(Tooltip.create(tool.description()));
            toolButtons.add(button);
        }
        layoutTools();
    }

    private int maxToolScroll() {
        return Math.max(0, layout.cardsHeight(sectionSizes(tools())) - layout.content.h());
    }

    private void layoutTools() {
        int[] sizes = sectionSizes(tools());
        toolScroll = Mth.clamp(toolScroll, 0, maxToolScroll());
        sectionTitles = new int[sizes.length];
        cards = layout.cards(sizes, sectionTitles, toolScroll);
        Rect content = layout.content;
        for (int i = 0; i < toolButtons.size(); i++) {
            Button button = toolButtons.get(i);
            Rect cell = cards[i].button();
            button.setX(cell.x());
            button.setY(cell.y());
            button.setWidth(cell.w());
            button.visible = cell.y() >= content.y() && cell.bottom() <= content.bottom();
        }
    }

    // --------------------------------------------------------------------------------------------
    // Footer
    // --------------------------------------------------------------------------------------------

    private void addFooter() {
        List<Component> left = tab == Tab.TOOLS ? List.of()
                : List.of(Component.translatable("screen.jaams_weaponry_ex.new." + kindKey()));
        footer = layout.footer(left.stream().mapToInt(text -> EditorLayout.buttonWidth(font.width(text), 70)).toArray(),
                new int[] { EditorLayout.buttonWidth(font.width(CommonComponents.GUI_DONE), 90) });
        if (!left.isEmpty()) {
            Rect cell = footer.left()[0];
            addRenderableWidget(Button.builder(left.get(0), b -> openEditor(null))
                    .bounds(cell.x(), cell.y(), cell.w(), cell.h()).build());
        }
        Rect done = footer.right()[0];
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(done.x(), done.y(), done.w(), done.h()).build());
    }

    /** How many saved files differ from what the game started with (of both kinds). */
    private int waitingForRestart() {
        int count = 0;
        for (Kind each : Kind.values()) {
            for (Entry entry : DefinitionFiles.list(each)) {
                if (entry.origin() != Origin.JAR && entry.needsRestart()) {
                    count++;
                }
            }
        }
        return count;
    }

    private int restartCount = -1;

    // --------------------------------------------------------------------------------------------
    // Rendering
    // --------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderDirtBackground(graphics);
        Vanilla.inset(graphics, 0, ConfigLayout.HEADER - 6, width, ConfigLayout.footerTop(height));
        Vanilla.title(graphics, font, title, width / 2, ConfigLayout.TITLE_Y, width - 16);
        hoveredWeapon = null;
        if (tab == Tab.TOOLS) {
            renderTools(graphics);
        } else {
            renderEntriesFrame(graphics);
            renderContent(graphics, mouseX, mouseY);
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        renderFooterText(graphics);
        if (tab != Tab.TOOLS && !layout.panel.isEmpty()) {
            renderPanel(graphics);
        }
    }

    private void renderEntriesFrame(GuiGraphics graphics) {
        Rect side = layout.sidebar;
        graphics.fill(side.right() + 5, ConfigLayout.HEADER - 2, side.right() + 6, side.bottom(), 0x30FFFFFF);
        Rect area = layout.categories;
        int visible = visibleEntries();
        entryBar.update(new Rect(area.right() + 1 - 10, area.y() - 1, 10,
                Math.min(area.h(), visible * ConfigLayout.CATEGORY_STEP) + 1), shownEntries().size(), visible);
        if (!entryBar.dragging()) {
            entryBar.setOffset(entryScroll);
        }
        entryBar.render(graphics);
        if (shownEntries().isEmpty()) {
            Vanilla.centered(graphics, font, Component.translatable(entryButtons.isEmpty()
                    ? "screen.jaams_weaponry_ex.empty." + kindKey() : "screen.jaams_weaponry_ex.no_results"),
                    area.x(), area.right(), area.y() + 6, 0x909090, true);
        }
    }

    /** The heading, the status of the file and what it makes, in its colour. */
    private void renderContent(GuiGraphics graphics, int mouseX, int mouseY) {
        Rect content = layout.content;
        Entry entry = selected();
        weaponSlots.clear();
        if (entry == null) {
            return;
        }
        Vanilla.labelIn(graphics, font, entry.displayName(), content.x() + 4, layout.headingY(), 0xFFFFFF, 0,
                layout.presetIcon(0, 4).x() - content.x() - 8);
        Component note = note(entry);
        Vanilla.scrolling(graphics, font, note, content.x() + 4, layout.noteY() + 2, content.w() - 8, 0xFFFFFF, false);

        Rect body = Rect.of(content.x(), layout.noteY() + 16, content.right(), content.bottom());
        int color = WeaponIcon.parseColor(DefinitionFiles.string(entry.json(), "properties.color"));
        TierDefinition def = definition(entry);
        graphics.enableScissor(body.x() - 4, body.y(), body.right() + 4, body.bottom());
        int y = body.y() + 2 - contentScroll;
        int right = body.right() - 8;

        if (kind() == Kind.TIER) {
            List<WeaponSpec> made = def == null ? List.of() : def.weapons();
            y = section(graphics, Component.translatable("screen.jaams_weaponry_ex.preview.weapons.short", made.size()),
                    body.x() + 4, y, right);
            int perRow = Math.max(1, (right - body.x() - 4 + 2) / 20);
            for (int i = 0; i < made.size(); i++) {
                int x = body.x() + 4 + (i % perRow) * 20;
                int sy = y + (i / perRow) * 20;
                slot(graphics, made.get(i).name(), null, def, color, x, sy, mouseX, mouseY, body);
            }
            y += (made.size() + perRow - 1) / perRow * 20 + 6;
            if (def != null && def.hasMaterials()) {
                y = section(graphics, Component.translatable("screen.jaams_weaponry_ex.preview.materials"), body.x() + 4, y, right);
                TierSection.MaterialType type = def.getMaterialType();
                // Side by side when both names have room, else one under the other: a name never runs over the other.
                int left = body.x() + 4;
                boolean stacked = right - left < 2 * 110;
                int x2 = stacked ? left : left + (right - left) / 2;
                int y2 = stacked ? y + 22 : y;
                slot(graphics, null, type.baseModelName(TierSection.Density.HEAVY), def, color, left, y, mouseX, mouseY, body);
                Vanilla.scrolling(graphics, font, def.naturalHeavyName(), left + 22, y + 5,
                        (stacked ? right : x2 - 6) - (left + 22), 0xC0C0C0, false);
                slot(graphics, null, type.baseModelName(TierSection.Density.LIGHT), def, color, x2, y2, mouseX, mouseY, body);
                Vanilla.scrolling(graphics, font, def.naturalDoubleName(), x2 + 22, y2 + 5, right - x2 - 22, 0xC0C0C0, false);
                y = y2 + 26;
            }
        } else {
            WeaponSpec spec = WeaponSpec.byName(DefinitionFiles.string(entry.json(), "weapon").trim());
            y = section(graphics, Component.translatable("screen.jaams_weaponry_ex.preview.weapon"), body.x() + 4, y, right);
            if (spec != null) {
                Vanilla.entityBox(graphics, body.x() + 4, y, body.x() + 4 + 56, y + 56);
                if (WeaponIcon.original(graphics, def, spec, body.x() + 8, y + 4, 3)) {
                    // A tier of the base mod with its own textures: its item as the game has it.
                } else if (def != null) {
                    WeaponIcon.weapon(graphics, spec.name(), def.look(spec), body.x() + 8, y + 4, 3);
                } else {
                    WeaponIcon.weapon(graphics, spec.name(), color, body.x() + 8, y + 4, 3);
                }
                Vanilla.scrolling(graphics, font, EditorValues.weaponName(spec), body.x() + 68, y + 4, right - body.x() - 68,
                        0xC0C0C0, false);
                EditorValues.Stats stats = EditorValues.stats(entry.json(), spec);
                fact(graphics, "attack_damage", EditorValues.number(stats.damage()), body.x() + 68, y + 18, right);
                fact(graphics, "attack_speed", EditorValues.number(stats.speed()), body.x() + 68, y + 29, right);
                if (Rect.of(body.x() + 4, y, body.x() + 60, y + 56).contains(mouseX, mouseY)) {
                    hoveredWeapon = spec.name();
                }
            }
            y += 64;
        }

        // The numbers of the file, two to a row when there is room.
        y = section(graphics, Component.translatable("screen.jaams_weaponry_ex.preview.stats"), body.x() + 4, y, right);
        String[][] facts = {
                { "durability", DefinitionFiles.string(entry.json(), "properties.durability") },
                { "mining_speed", DefinitionFiles.string(entry.json(), "properties.speed") },
                { "damage_bonus", DefinitionFiles.string(entry.json(), "properties.attack_damage_bonus") },
                { "harvest_level", DefinitionFiles.string(entry.json(), "properties.harvest_level") },
                { "enchantability", DefinitionFiles.string(entry.json(), "properties.enchantability") },
                { "rarity", DefinitionFiles.string(entry.json(), "properties.rarity") },
                { "recipe", DefinitionFiles.string(entry.json(), "recipe.recipe_type") },
                { "repair", DefinitionFiles.string(entry.json(), "properties.repair_item") } };
        int columns = right - body.x() >= 300 ? 2 : 1;
        int colW = (right - body.x() - 4) / columns;
        for (int i = 0; i < facts.length; i++) {
            int x = body.x() + 4 + (i % columns) * colW;
            int fy = y + (i / columns) * 11;
            String value = facts[i][1].isBlank() ? "-" : facts[i][1];
            fact(graphics, facts[i][0], value, x, fy, x + colW - 6);
        }
        y += (facts.length + columns - 1) / columns * 11 + 4;
        graphics.disableScissor();

        contentHeight = y + contentScroll - body.y();
        contentBar.update(new Rect(content.right() + 6 - 10, body.y() - 1, 10, body.h() + 2), contentHeight, body.h());
        if (!contentBar.dragging()) {
            contentBar.setOffset(contentScroll);
        }
        contentBar.render(graphics);
    }

    private TierReport report(Entry entry) {
        return reports.computeIfAbsent(entry.id(), id -> DefinitionFiles.validate(kind(), entry.json()));
    }

    private Component note(Entry entry) {
        TierReport report = report(entry);
        if (!DefinitionFiles.bool(entry.json(), "enabled", true)) {
            return Component.translatable("screen.jaams_weaponry_ex.note.disabled").withStyle(ChatFormatting.GRAY);
        }
        if (report.count(TierIssue.Severity.ERROR) > 0) {
            return Component.translatable("screen.jaams_weaponry_ex.note.errors").withStyle(ChatFormatting.RED);
        }
        // Conditions: not loaded with the mods installed now (a tier of Jaam's Weaponry: turned off).
        TierDefinition def = definition(entry);
        if (def != null && def.conditions != null && !def.conditions.matches()) {
            return Component.translatable("screen.jaams_weaponry_ex.note.needs", String.join(", ", def.conditions.unmet()))
                    .withStyle(ChatFormatting.GOLD);
        }
        if (entry.origin() != Origin.JAR && entry.needsRestart()) {
            return Component.translatable("screen.jaams_weaponry_ex.note.restart").withStyle(ChatFormatting.YELLOW);
        }
        Component where = entry.origin() == Origin.JAR
                ? Component.translatable("screen.jaams_weaponry_ex.note.jar", entry.source())
                : entry.origin() == Origin.OVERRIDDEN ? Component.translatable("screen.jaams_weaponry_ex.note.overridden")
                        : Component.translatable("screen.jaams_weaponry_ex.note.config");
        return Component.translatable("screen.jaams_weaponry_ex.note.loaded").withStyle(ChatFormatting.GREEN)
                .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                .append(where.copy().withStyle(ChatFormatting.GRAY));
    }

    @Nullable
    private static TierDefinition definition(Entry entry) {
        // Read once per file shown (it was read on every frame, and its looks worked out again each time).
        if (entry.json() == parsedJson) {
            return parsed;
        }
        parsedJson = entry.json();
        try {
            parsed = DefinitionFiles.GSON.fromJson(entry.json(), TierDefinition.class);
        } catch (RuntimeException e) {
            parsed = null;
        }
        return parsed;
    }

    @Nullable
    private static com.google.gson.JsonObject parsedJson;
    @Nullable
    private static TierDefinition parsed;

    private int section(GuiGraphics graphics, Component name, int x, int y, int right) {
        Vanilla.scrolling(graphics, font, name.copy().withStyle(ChatFormatting.GOLD), x, y, right - x, 0xFFFFFF, false);
        return y + 12;
    }

    private void slot(GuiGraphics graphics, @Nullable String weapon, @Nullable String material, @Nullable TierDefinition def,
            int color, int x, int y,
            int mouseX, int mouseY, Rect clip) {
        Vanilla.entityBox(graphics, x, y, x + 18, y + 18);
        graphics.fill(x + 1, y + 1, x + 17, y + 17, 0xFF8B8B8B);
        if (weapon != null) {
            WeaponSpec spec = WeaponSpec.byName(weapon);
            if (WeaponIcon.original(graphics, def, spec, x + 1, y + 1, 1)) {
                // A tier of the base mod with its own textures: its item as the game has it.
            } else if (def != null && spec != null) {
                WeaponIcon.weapon(graphics, weapon, def.look(spec), x + 1, y + 1, 1);
            } else {
                WeaponIcon.weapon(graphics, weapon, color, x + 1, y + 1, 1);
            }
        } else if (material != null) {
            String own = def == null || def.textures == null ? null
                    : def.textures.material(material.startsWith(TierSection.Density.HEAVY.prefix()));
            WeaponIcon.material(graphics, material, color, own, x + 1, y + 1, 1);
        }
        boolean over = clip.contains(mouseX, mouseY) && mouseX >= x && mouseX < x + 18 && mouseY >= y && mouseY < y + 18;
        if (over) {
            graphics.fill(x + 1, y + 1, x + 17, y + 17, 0x80FFFFFF);
            if (weapon != null) {
                hoveredWeapon = weapon;
            }
        }
        if (weapon != null) {
            weaponSlots.put(weapon, new Rect(x, y, 18, 18));
        }
    }

    private void fact(GuiGraphics graphics, String key, String value, int x, int y, int right) {
        Component text = Component.translatable("screen.jaams_weaponry_ex.stat." + key).withStyle(ChatFormatting.GRAY)
                .append(Component.literal(" " + value).withStyle(ChatFormatting.WHITE));
        Vanilla.scrolling(graphics, font, text, x, y, right - x, 0xFFFFFF, false);
    }

    /** The numbers of the weapon under the mouse; else the issues of the file. */
    private void renderPanel(GuiGraphics graphics) {
        Rect panel = layout.panel;
        Vanilla.box(graphics, panel.x(), panel.y(), panel.right(), panel.bottom());
        Entry entry = selected();
        if (entry == null) {
            return;
        }
        int x = panel.x() + 6;
        int w = panel.w() - 12;
        int y = panel.y() + 6;
        int bottom = panel.bottom() - 4;
        WeaponSpec spec = hoveredWeapon == null ? null : WeaponSpec.byName(hoveredWeapon);
        if (spec != null) {
            String name = entry.displayName();
            Component title = kind() == Kind.TIER ? Component.literal(name + " ").append(EditorValues.weaponName(spec))
                    : Component.literal(name);
            Integer rarity = EditorValues.rarity(entry.json()).color.getColor();
            y = wrapped(graphics, title, x, y, w, rarity == null ? 0xFFFFFF : rarity, bottom) + 4;
            EditorValues.Stats stats = EditorValues.stats(entry.json(), spec);
            y = panelFact(graphics, "attack_damage", EditorValues.number(stats.damage()), x, y, w, bottom);
            y = panelFact(graphics, "attack_speed", EditorValues.number(stats.speed()), x, y, w, bottom);
            y = panelFact(graphics, "durability", String.valueOf(stats.durability()), x, y, w, bottom);
            y = panelFact(graphics, "enchantability", String.valueOf(stats.enchantability()), x, y, w, bottom);
            y += 6;
            wrapped(graphics, Component.translatable("screen.jaams_weaponry_ex.panel.click").withStyle(ChatFormatting.DARK_GRAY),
                    x, y, w, 0xFFFFFF, bottom);
            return;
        }
        y = wrapped(graphics, Component.translatable("screen.jaams_weaponry_ex.problems"), x, y, w, 0xFFFFFF, bottom) + 4;
        TierReport report = report(entry);
        List<TierIssue> issues = report.issues().stream().filter(issue -> issue.severity() != TierIssue.Severity.INFO)
                .sorted(java.util.Comparator.comparing(TierIssue::severity)).toList();
        if (issues.isEmpty()) {
            graphics.blit(IconButton.texture("ok"), x, y - 1, 10, 10, 0.0F, 0.0F, 16, 16, 16, 16);
            y = wrapped(graphics, Component.translatable("screen.jaams_weaponry_ex.problems.none"), x + 13, y, w - 13,
                    0x55FF55, bottom);
        }
        for (TierIssue issue : issues) {
            boolean error = issue.severity() == TierIssue.Severity.ERROR;
            if (y + 9 > bottom) {
                break;
            }
            graphics.blit(IconButton.texture(error ? "error" : "warning"), x, y - 1, 10, 10, 0.0F, 0.0F, 16, 16, 16, 16);
            y = wrapped(graphics, Component.literal(issue.message()), x + 13, y, w - 13, error ? 0xFF7777 : 0xFFFF77, bottom) + 3;
        }
        y += 6;
        wrapped(graphics, Component.literal(entry.source()).withStyle(ChatFormatting.DARK_GRAY), x, y, w, 0xFFFFFF, bottom);
    }

    private int panelFact(GuiGraphics graphics, String key, String value, int x, int y, int w, int bottom) {
        return wrapped(graphics, Component.translatable("screen.jaams_weaponry_ex.stat." + key).withStyle(ChatFormatting.GRAY)
                .append(Component.literal(" " + value).withStyle(ChatFormatting.WHITE)), x, y, w, 0xFFFFFF, bottom);
    }

    private int wrapped(GuiGraphics graphics, Component text, int x, int y, int width, int color, int bottom) {
        for (FormattedCharSequence line : font.split(text, width)) {
            if (y + font.lineHeight > bottom) {
                break;
            }
            graphics.drawString(font, line, x, y, color, false);
            y += font.lineHeight + 1;
        }
        return y;
    }

    private void renderTools(GuiGraphics graphics) {
        Rect content = layout.content;
        List<Tool> tools = tools();
        graphics.enableScissor(content.x() - 4, content.y(), content.right() + 4, content.bottom());
        for (Section section : Section.values()) {
            int y = sectionTitles[section.ordinal()];
            Component name = Component.translatable("screen.jaams_weaponry_ex.tools.section." + section.name().toLowerCase(Locale.ROOT))
                    .withStyle(ChatFormatting.GOLD);
            int left = cards.length > 0 ? cards[0].frame().x() : content.x();
            Vanilla.scrolling(graphics, font, name, left, y + 4, content.right() - left, 0xFFFFFF, false);
        }
        for (int i = 0; i < cards.length; i++) {
            ConfigLayout.Card card = cards[i];
            Rect frame = card.frame();
            if (frame.bottom() < content.y() || frame.y() > content.bottom()) {
                continue;
            }
            Vanilla.box(graphics, frame.x(), frame.y(), frame.right(), frame.bottom());
            Rect text = card.text();
            wrapped(graphics, tools.get(i).description(), text.x(), text.y(), text.w(), 0xB0B0B0, text.bottom());
        }
        graphics.disableScissor();
        toolBar.update(new Rect(content.right() + 6 - 10, content.y() - 1, 10, content.h() + 2), content.h() + maxToolScroll(),
                content.h());
        if (!toolBar.dragging()) {
            toolBar.setOffset(toolScroll);
        }
        toolBar.render(graphics);
    }

    private void renderFooterText(GuiGraphics graphics) {
        if (footer == null || footer.status().isEmpty()) {
            return;
        }
        if (restartCount < 0) {
            restartCount = waitingForRestart();
        }
        Component text = restartCount == 0
                ? Component.translatable("screen.jaams_weaponry_ex.up_to_date").withStyle(ChatFormatting.GRAY)
                : Component.translatable("screen.jaams_weaponry_ex.restart", restartCount).withStyle(ChatFormatting.YELLOW);
        Rect status = footer.status();
        int textWidth = Math.min(font.width(text), status.w() - 8);
        // On the right of the room, next to "Done", as the unsaved count of the config of Jaam's Combat.
        Vanilla.labelIn(graphics, font, text.getString(), status.right() - 4 - textWidth, status.y(),
                restartCount == 0 ? 0xA0A0A0 : 0xFFFF55, 0, textWidth);
    }

    // --------------------------------------------------------------------------------------------
    // Input
    // --------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (tab == Tab.TOOLS) {
            if (toolBar.mouseClicked(mouseX, mouseY, button)) {
                toolScroll = toolBar.offset();
                layoutTools();
                return true;
            }
        } else {
            if (entryBar.mouseClicked(mouseX, mouseY, button)) {
                entryScroll = entryBar.offset();
                layoutEntries();
                return true;
            }
            if (contentBar.mouseClicked(mouseX, mouseY, button)) {
                contentScroll = contentBar.offset();
                return true;
            }
            if (button == 0 && selectedId != null) {
                for (Map.Entry<String, Rect> slot : weaponSlots.entrySet()) {
                    if (slot.getValue().contains(mouseX, mouseY)) {
                        openEditor(selectedId);
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (toolBar.mouseDragged(mouseY)) {
            toolScroll = toolBar.offset();
            layoutTools();
            return true;
        }
        if (entryBar.mouseDragged(mouseY)) {
            entryScroll = entryBar.offset();
            layoutEntries();
            return true;
        }
        if (contentBar.mouseDragged(mouseY)) {
            contentScroll = contentBar.offset();
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        toolBar.release();
        entryBar.release();
        contentBar.release();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (tab == Tab.TOOLS) {
            toolScroll = Mth.clamp(toolScroll - (int) (amount * 20), 0, maxToolScroll());
            layoutTools();
            return true;
        }
        if (layout.sidebar.contains(mouseX, mouseY)) {
            entryScroll -= (int) Math.signum(amount);
            layoutEntries();
            return true;
        }
        if (layout.content.contains(mouseX, mouseY)) {
            contentScroll = Mth.clamp(contentScroll - (int) (amount * 20), 0,
                    Math.max(0, contentHeight - (layout.content.h() - 30)));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
