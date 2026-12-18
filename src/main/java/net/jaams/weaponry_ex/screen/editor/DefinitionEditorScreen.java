package net.jaams.weaponry_ex.screen.editor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.data.TextureSection;
import net.jaams.weaponry_ex.data.TierDefinition;
import net.jaams.weaponry_ex.data.WeaponSpec;
import net.jaams.weaponry_ex.diag.TierIssue;
import net.jaams.weaponry_ex.diag.TierReport;
import net.jaams.weaponry_ex.screen.Vanilla;
import net.jaams.weaponry_ex.screen.WeaponIcon;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles.Entry;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles.Kind;
import net.jaams.weaponry_ex.screen.data.DefinitionFiles.Origin;
import net.jaams.weaponry_ex.screen.data.EditorValues;
import net.jaams.weaponry_ex.screen.data.LiveApply;
import net.jaams.weaponry_ex.screen.layout.EditorLayout;
import net.jaams.weaponry_ex.screen.layout.Rect;
import net.jaams.weaponry_ex.screen.widget.IconButton;
import net.jaams.weaponry_ex.screen.widget.ScrollBar;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The Tier Editor and the Weapon Editor: the definition files listed on the left, a live preview of what they make in
 * the middle (with the colour being typed), and the form of one section on the right (or the JSON, with its switch).
 *
 * <pre>
 *  [General] [Stats] [Recipe] [Weapons] [On hit] [Text]       ⟲ ⟳ 📋 [{ } JSON]
 *  ┌ [search] [+ New]┐ ┌ preview                        ┐ ┌ id of the file   ┐
 *  │ 3 files         │ │  the weapons of the tier, a    │ │ fields of the    │
 *  │ Amethyst      • │ │  click leaves one out or adds  │ │ section        ▮ │
 *  │ Example         │ │  it; the materials; the stats  │ │                  │
 *  └─────────────────┘ └────────────────────────────────┘ └──────────────────┘
 *  [Back] [Duplicate]  [2 errors] Unsaved changes                 [Delete] [Save]
 * </pre>
 *
 * Changes are kept for each file until "Save" (they are never saved on their own); leaving with any unsaved asks
 * first. Saving writes the file to the config folder; a definition of a jar is saved as an override, which "Reset"
 * removes. Items are registered when the game starts, so the status says when a saved file is waiting for a restart.
 */
@OnlyIn(Dist.CLIENT)
public abstract class DefinitionEditorScreen extends EditorScreen {
    private static final EditorLayout.Spec SPEC = new EditorLayout.Spec(130, 96, 200, 160, 150);
    private static final int ROW = 12;
    private static final int SLOT = 18;

    protected enum Section {
        GENERAL, STATS, TEXTURES, RECIPE, EFFECTS, WORLD, TEXT
    }

    /** A definition being edited: its JSON, the id it has on disk (null when new) and whether it changed. */
    protected static final class Draft {
        JsonObject json;
        @Nullable
        String savedId;
        Origin origin;
        @Nullable
        String startupJson;
        String source;
        boolean dirty;
        /** Goes up on every change of the JSON: what is worked out from it is kept until it moves. */
        int revision;
        private int parsedRevision = -1;
        @Nullable
        private TierDefinition parsed;
        private int checkedRevision = -1;
        @Nullable
        private TierReport report;
        private int textRevision = -1;
        @Nullable
        private String text;

        /** The JSON as the panel and the history keep it. */
        String text() {
            if (text == null || textRevision != revision) {
                text = DefinitionFiles.GSON.toJson(json);
                textRevision = revision;
            }
            return text;
        }

        String id() {
            return DefinitionFiles.string(json, "id");
        }

        String name() {
            String name = DefinitionFiles.string(json, "display_name");
            return name.isBlank() ? id() : name;
        }

        TierReport report(Kind kind) {
            // Checked again at most a few times a second while typing (a check reads the whole file).
            long now = net.minecraft.Util.getMillis();
            if (report == null || checkedRevision != revision && now - checkedAt >= RECHECK_MS) {
                report = DefinitionFiles.validate(kind, json);
                checkedRevision = revision;
                checkedAt = now;
            }
            return report;
        }

        private long checkedAt;

        /** The definition as the loader reads it, parsed again only when the JSON changed; null when it does not fit. */
        @Nullable
        TierDefinition definition() {
            if (parsedRevision != revision) {
                parsedRevision = revision;
                try {
                    parsed = DefinitionFiles.GSON.fromJson(json, TierDefinition.class);
                    if (parsed != null && (parsed.tier == null || parsed.properties == null)) {
                        parsed = null;
                    }
                } catch (RuntimeException e) {
                    parsed = null;
                }
            }
            return parsed;
        }

        private int statusRevision = -1;
        private long statusAt;
        private List<String> restart = List.of();
        private boolean liveDiffers;
        private boolean loaded;

        /** What a restart is needed for, and whether "Apply now" has something to do: worked out once per change. */
        private void status(Kind kind) {
            long now = net.minecraft.Util.getMillis();
            if (statusRevision == revision || statusRevision != -1 && now - statusAt < RECHECK_MS) {
                return;
            }
            statusRevision = revision;
            statusAt = now;
            loaded = LiveApply.live(json) != null && startupJson != null;
            restart = startupJson == null ? List.of("id")
                    : LiveApply.restartChanges(kind, DefinitionFiles.parse(startupJson), json);
            liveDiffers = loaded && LiveApply.differsFromLive(kind, json);
        }

        /** The status has to be worked out again (after an apply, the game's definition changed). */
        void restatus() {
            statusRevision = -1;
        }

        List<String> restart(Kind kind) {
            status(kind);
            return restart;
        }

        boolean canApply(Kind kind) {
            status(kind);
            return savedId != null && !dirty && loaded && liveDiffers;
        }

        boolean loaded(Kind kind) {
            status(kind);
            return loaded;
        }
    }

    /** How often what is worked out from a file (its check, what needs a restart) is worked out again while it changes. */
    private static final long RECHECK_MS = 250L;

    protected final Kind kind;
    private final List<Draft> drafts = new ArrayList<>();
    @Nullable
    protected Draft selected;
    private Section section = Section.GENERAL;
    private String fileSearch = "";
    private final List<Draft> shown = new ArrayList<>();
    private Rect list = Rect.EMPTY;
    private final ScrollBar listBar = new ScrollBar();
    /** The weapon shown big in the preview: the last one clicked or under the mouse. */
    @Nullable
    protected String focusWeapon;
    private Rect preview = Rect.EMPTY;
    @Nullable
    private Button problemsButton;
    @Nullable
    private Button saveButton;
    private final Map<String, Rect> slots = new LinkedHashMap<>();
    /** The weapon of the preview under the mouse on this frame, for its tooltip. */
    @Nullable
    private String hoveredSlot;
    /** Which weapon the Stats and Textures sections edit: "*" (every weapon) or a weapon's name. */
    protected String weaponTarget = "*";

    protected DefinitionEditorScreen(Component title, Screen parent, Kind kind, @Nullable String openId) {
        super(title, parent);
        this.kind = kind;
        for (Entry entry : DefinitionFiles.list(kind)) {
            drafts.add(draft(entry));
        }
        for (Draft draft : drafts) {
            if (draft.id().equals(openId)) {
                selected = draft;
            }
        }
    }

    private static Draft draft(Entry entry) {
        Draft draft = new Draft();
        draft.json = entry.json().deepCopy();
        draft.savedId = entry.id();
        draft.origin = entry.origin();
        draft.startupJson = entry.startupJson();
        draft.source = entry.source();
        return draft;
    }

    /** The sections this editor has. */
    protected abstract List<Section> sections();

    /** Draws what the definition makes, in the center column; fills {@link #slots} with the weapons clicked there. */
    protected abstract int renderPreview(GuiGraphics graphics, Rect area, int mouseX, int mouseY);

    /** A weapon of the preview clicked. */
    protected abstract boolean clickWeapon(String weapon);

    /** What the tooltip of a weapon of the preview says: its name and what a click does. */
    protected abstract List<Component> slotTooltip(String weapon);

    /** The rows of the sections both editors have, and of their own. */
    protected abstract List<Row> ownRows(Section section);

    @Override
    protected EditorLayout.Spec spec() {
        return SPEC;
    }

    // --------------------------------------------------------------------------------------------
    // Layout
    // --------------------------------------------------------------------------------------------

    @Override
    protected void initEditor() {
        if (selected != null) {
            selected.revision++;
        }
        filter();
        if (selected == null && !shown.isEmpty()) {
            select(shown.get(0));
        }
        if (!sections().contains(section)) {
            section = Section.GENERAL;
        }

        // The sections, as tabs over the side and the center.
        Rect toolbar = layout.toolbar();
        List<Section> sections = sections();
        int[] specs = new int[sections.size()];
        java.util.Arrays.fill(specs, -1);
        Rect[] tabs = EditorLayout.split(toolbar.withWidth(Math.min(toolbar.w(), 64 * sections.size())), 2, specs);
        for (int i = 0; i < sections.size(); i++) {
            Section each = sections.get(i);
            Button tab = button(Component.translatable("screen.jaams_weaponry_ex.section." + each.name().toLowerCase(Locale.ROOT)),
                    b -> {
                        section = each;
                        formScroll = 0;
                        rebuildWidgets();
                    }, tabs[i]);
            tab.active = each != section && selected != null;
        }

        // The side: search, "+ New" and the files.
        Rect side = layout.side;
        Rect[] top = EditorLayout.split(side.top(SMALL_H), 2, -1, 48, 18);
        EditBox searchBox = new EditBox(font, top[0].x() + 1, top[0].y() + 1, top[0].w() - 2, SMALL_H - 2,
                Component.translatable("screen.jaams_weaponry_ex.search"));
        Vanilla.hint(searchBox, Component.translatable("screen.jaams_weaponry_ex.search").withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setValue(fileSearch);
        searchBox.setResponder(text -> {
            fileSearch = text;
            filter();
        });
        addRenderableWidget(searchBox);
        button(Component.translatable("screen.jaams_weaponry_ex.new"), b -> openNew(), top[1])
                .setTooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.new." + kindKey() + ".tooltip")));
        IconButton batch = IconButton.of("edit", Component.translatable("screen.jaams_weaponry_ex.batch.open"), 18, 18,
                b -> minecraft.setScreen(new BatchEditScreen(this, drafts, selected, this::saveAll)));
        batch.setPosition(top[2].x(), top[2].y());
        addRenderableWidget(batch);
        list = side.below(SMALL_H + 14, 0);

        preview = layout.center;
        if (selected != null) {
            layoutForm(rows(), layout.form);
        }

        List<Action> right = new ArrayList<>();
        boolean fromJar = selected != null && selected.origin != Origin.CONFIG;
        right.add(new Action(Component.translatable(fromJar ? "screen.jaams_weaponry_ex.reset" : "screen.jaams_weaponry_ex.delete"),
                b -> removeSelected(), Component.translatable(fromJar ? "screen.jaams_weaponry_ex.reset.tooltip"
                        : "screen.jaams_weaponry_ex.delete.tooltip")));
        right.add(new Action(Component.translatable("screen.jaams_weaponry_ex.apply"), b -> applySelected(),
                Component.translatable("screen.jaams_weaponry_ex.apply.tooltip")));
        right.add(new Action(Component.translatable("screen.jaams_weaponry_ex.save"), b -> saveSelected(),
                Component.translatable("screen.jaams_weaponry_ex.save.tooltip")));
        List<Button> buttons = addFooter(List.of(new Action(Component.translatable("screen.jaams_weaponry_ex.duplicate"), b -> {
            if (selected != null) {
                create(selected);
                rebuildWidgets();
            }
        }), new Action(Component.translatable("screen.jaams_weaponry_ex.export"), b -> exportSelected(),
                Component.translatable("screen.jaams_weaponry_ex.export.tooltip")),
                new Action(Component.translatable("screen.jaams_weaponry_ex.template"), b -> saveTemplate(),
                        Component.translatable("screen.jaams_weaponry_ex.template.tooltip"))), right);
        buttons.get(1).active = selected != null;
        buttons.get(2).active = selected != null;
        buttons.get(3).active = selected != null;
        Button remove = buttons.get(4);
        remove.active = selected != null && (selected.savedId != null || selected.origin == Origin.CONFIG)
                && !(selected.origin == Origin.JAR && !selected.dirty);
        applyButton = buttons.get(5);
        saveButton = buttons.get(6);
        refreshSave();

        // The problems, as a button at the start of the status (shown only when there are some).
        Rect status = footer == null ? Rect.EMPTY : footer.status();
        problemsButton = addRenderableWidget(Button.builder(Component.empty(), b -> openProblems())
                .bounds(status.x(), status.y() - 6, 70, 20).build());
        problemsButton.visible = false;
    }

    private String kindKey() {
        return kind == Kind.TIER ? "tier" : "weapon";
    }

    private void refreshSave() {
        if (saveButton != null) {
            saveButton.active = selected != null && (selected.dirty || selected.savedId == null);
        }
        if (applyButton != null) {
            applyButton.active = selected != null && selected.canApply(kind);
        }
    }

    @Nullable
    private Button applyButton;
    /** What a restart is still needed for after the last apply, for the status (empty: nothing). */
    @Nullable
    private List<String> appliedRestart;

    /** Uses the saved file now: everything but what makes the items (see {@link LiveApply}). */
    private void applySelected() {
        if (selected == null || !selected.canApply(kind)) {
            return;
        }
        // On another game's server the definitions hold the server's values (and the server decides the effects):
        // the saved file is used once the player leaves, so both sides never disagree while playing.
        if (minecraft.getConnection() != null && !minecraft.isLocalServer()) {
            Vanilla.toast(title, Component.translatable("screen.jaams_weaponry_ex.apply.remote"), true);
            return;
        }
        LiveApply.Result result = LiveApply.apply(kind, selected.json, DefinitionFiles.parse(selected.startupJson));
        if (!result.applied()) {
            Vanilla.toast(title, Component.translatable("screen.jaams_weaponry_ex.apply.failed"), true);
            return;
        }
        appliedRestart = result.restart();
        drafts.forEach(Draft::restatus);
        // The icons drawn from the textures are read again (a handle made grey, a texture of one's own...).
        WeaponIcon.clear();
        rebuildWidgets();
    }

    // --------------------------------------------------------------------------------------------
    // New: empty, from an item, from a template; templates; many at once
    // --------------------------------------------------------------------------------------------

    /** How to start a new definition: empty, from an item (the wizard) or from one of the templates. */
    private void openNew() {
        List<ChoiceScreen.Choice> choices = new ArrayList<>();
        choices.add(ChoiceScreen.Choice.of(Component.translatable("screen.jaams_weaponry_ex.new.empty"),
                Component.translatable("screen.jaams_weaponry_ex.new.empty.detail." + kindKey()), () -> {
                    create(null);
                    rebuildWidgets();
                }).withIcon(new ItemStack(net.minecraft.world.item.Items.PAPER)));
        choices.add(ChoiceScreen.Choice.of(Component.translatable("screen.jaams_weaponry_ex.new.from_item"),
                Component.translatable("screen.jaams_weaponry_ex.new.from_item.detail"), this::openWizard)
                .withIcon(new ItemStack(net.minecraft.world.item.Items.AMETHYST_SHARD)));
        for (net.jaams.weaponry_ex.screen.data.Templates.Template template : net.jaams.weaponry_ex.screen.data.Templates.list(kind)) {
            String color = DefinitionFiles.string(template.json(), "properties.color");
            choices.add(ChoiceScreen.Choice.of(Component.translatable("screen.jaams_weaponry_ex.new.template", template.name()),
                    Component.translatable("screen.jaams_weaponry_ex.new.template.detail"), () -> {
                        importDraft(net.jaams.weaponry_ex.screen.data.Templates.make(template, template.name(),
                                net.jaams.weaponry_ex.screen.data.TierWizard.words(template.name())));
                        rebuildWidgets();
                    }).withColors(WeaponIcon.validColor(color) ? WeaponIcon.parseColor(color) : 0xFFFFFFFF));
        }
        minecraft.setScreen(new ChoiceScreen(this, Component.translatable("screen.jaams_weaponry_ex.new.title." + kindKey()),
                choices));
    }

    /** "From an item": pick the material, and the whole definition is made from it (see TierWizard). */
    private void openWizard() {
        minecraft.setScreen(new PickerScreen(this, Component.translatable("screen.jaams_weaponry_ex.new.from_item"),
                EditorValues.items(), PickerScreen.Icons.ITEMS, "", picked -> {
                    ResourceLocation id = ResourceLocation.tryParse(picked);
                    if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
                        return;
                    }
                    net.minecraft.world.item.Item item = BuiltInRegistries.ITEM.get(id);
                    net.jaams.weaponry_ex.screen.data.TierWizard.Guess guess = net.jaams.weaponry_ex.screen.data.TierWizard.guess(item);
                    importDraft(net.jaams.weaponry_ex.screen.data.TierWizard.make(kind, item, guess, guess.id()));
                    wizardPalette = guess.palette();
                    // Where the numbers came from: a tier whose tools repair with the item, or a guess.
                    Vanilla.toast(title, guess.tier() != null
                            ? Component.translatable("screen.jaams_weaponry_ex.wizard.tier", new ItemStack(item).getHoverName())
                            : Component.translatable("screen.jaams_weaponry_ex.wizard.guess"), false);
                }));
    }

    /** The palette of the item the last wizard was given, offered in the Textures section. */
    @Nullable
    private List<String> wizardPalette;

    private void saveTemplate() {
        if (selected == null) {
            return;
        }
        try {
            java.nio.file.Path file = net.jaams.weaponry_ex.screen.data.Templates.save(kind, selected.id(), selected.json);
            Vanilla.toast(title, Component.translatable("screen.jaams_weaponry_ex.template.saved",
                    file.getFileName().toString()), false);
        } catch (java.io.IOException | RuntimeException e) {
            Vanilla.toast(title, Component.translatable("screen.jaams_weaponry_ex.template.failed"), true);
        }
    }

    /** Saves definitions changed together (the batch edit's "Apply and save"). */
    void saveAll(List<Draft> changed) {
        for (Draft draft : changed) {
            write(draft);
        }
    }

    /** A zip with the file and its textures of the folder, in the exports folder (which opens). */
    private void exportSelected() {
        if (selected == null) {
            return;
        }
        try {
            java.nio.file.Path zip = net.jaams.weaponry_ex.screen.data.DefinitionPacks.export(kind, selected.json);
            net.minecraft.Util.getPlatform().openFile(zip.getParent().toFile());
            // The file is not on the screen: a toast says where it went.
            Vanilla.toast(title, Component.translatable("screen.jaams_weaponry_ex.export.done", zip.getFileName().toString()), false);
        } catch (java.io.IOException | RuntimeException e) {
            Vanilla.toast(title, Component.translatable("screen.jaams_weaponry_ex.export.failed"), true);
        }
    }

    /**
     * A zip (or a JSON file) dropped on the window: its definitions of this editor's kind open as new files (to look at
     * and save), its textures go into the textures folder.
     */
    @Override
    public void onFilesDrop(List<java.nio.file.Path> paths) {
        int opened = 0;
        int other = 0;
        int textures = 0;
        List<String> skipped = new ArrayList<>();
        for (java.nio.file.Path path : paths) {
            try {
                net.jaams.weaponry_ex.screen.data.DefinitionPacks.Imported imported =
                        net.jaams.weaponry_ex.screen.data.DefinitionPacks.read(path);
                List<JsonObject> mine = kind == Kind.TIER ? imported.tiers() : imported.items();
                other += (kind == Kind.TIER ? imported.items() : imported.tiers()).size();
                textures += imported.textures().size();
                skipped.addAll(imported.skipped());
                for (JsonObject json : mine) {
                    importDraft(json);
                    opened++;
                }
            } catch (java.io.IOException | RuntimeException e) {
                Vanilla.toast(title, Component.translatable("screen.jaams_weaponry_ex.import.failed"), true);
                return;
            }
        }
        Component message = Component.translatable("screen.jaams_weaponry_ex.import.done", opened, textures);
        if (other > 0) {
            message = message.copy().append(" ").append(Component.translatable("screen.jaams_weaponry_ex.import.other." + kindKey(), other));
        }
        if (!skipped.isEmpty()) {
            message = message.copy().append(" ").append(Component.translatable("screen.jaams_weaponry_ex.import.skipped",
                    String.join(", ", skipped)));
        }
        Vanilla.toast(title, message, opened == 0);
        rebuildWidgets();
    }

    /** An imported definition, unsaved, under its id (or a free one when that is taken). */
    private void importDraft(JsonObject json) {
        List<Entry> taken = new ArrayList<>();
        for (Draft draft : drafts) {
            taken.add(new Entry(kind, draft.id(), draft.json, draft.origin, null, null, ""));
        }
        String id = DefinitionFiles.string(json, "id");
        if (!DefinitionFiles.validId(id)) {
            id = kind == Kind.TIER ? "imported_tier" : "imported_weapon";
        }
        json.addProperty("id", DefinitionFiles.freeId(kind, id, taken));
        Draft draft = new Draft();
        draft.json = json;
        draft.origin = Origin.CONFIG;
        draft.source = draft.id() + ".json";
        draft.dirty = true;
        drafts.add(draft);
        fileSearch = "";
        filter();
        select(draft);
    }

    private void filter() {
        shown.clear();
        String needle = fileSearch.trim().toLowerCase(Locale.ROOT);
        for (Draft draft : drafts) {
            if (needle.isEmpty() || draft.name().toLowerCase(Locale.ROOT).contains(needle) || draft.id().contains(needle)) {
                shown.add(draft);
            }
        }
    }

    private void select(Draft draft) {
        selected = draft;
        formScroll = 0;
        focusWeapon = null;
        weaponTarget = "*";
        resetHistory();
    }

    // --------------------------------------------------------------------------------------------
    // Files
    // --------------------------------------------------------------------------------------------

    /** A new definition, or a copy of {@code from}, under a free id. */
    private void create(@Nullable Draft from) {
        List<Entry> taken = new ArrayList<>();
        for (Draft draft : drafts) {
            taken.add(new Entry(kind, draft.id(), draft.json, draft.origin, null, null, ""));
        }
        Draft draft = new Draft();
        if (from != null) {
            draft.json = from.json.deepCopy();
            String id = DefinitionFiles.freeId(kind, from.id() + "_copy", taken);
            draft.json.addProperty("id", id);
        } else {
            String id = DefinitionFiles.freeId(kind, kind == Kind.TIER ? "new_tier" : "new_weapon", taken);
            draft.json = DefinitionFiles.create(kind, id, kind == Kind.TIER ? "New Tier" : "New Weapon",
                    kind == Kind.ITEM ? "longsword" : null);
        }
        draft.origin = Origin.CONFIG;
        draft.source = draft.id() + ".json";
        draft.dirty = true;
        drafts.add(draft);
        fileSearch = "";
        filter();
        select(draft);
    }

    private void saveSelected() {
        if (selected == null) {
            return;
        }
        Draft draft = selected;
        // Checked now (the shown check may be a moment behind the typing).
        if (DefinitionFiles.validate(kind, draft.json).count(TierIssue.Severity.ERROR) > 0) {
            minecraft.setScreen(new ConfirmScreen(yes -> {
                if (yes) {
                    write(draft);
                }
                minecraft.setScreen(this);
            }, Component.translatable("screen.jaams_weaponry_ex.save.errors.title"),
                    Component.translatable("screen.jaams_weaponry_ex.save.errors")));
            return;
        }
        write(draft);
        rebuildWidgets();
    }

    private void write(Draft draft) {
        writeFile(draft);
        // What the game reads while it runs (colours, textures, names, effects...) is used right away: saving is
        // enough to see it; what needs a restart is said in the status.
        if (draft == selected && draft.canApply(kind)) {
            applySelected();
        }
    }

    private void writeFile(Draft draft) {
        String oldId = draft.origin == Origin.CONFIG ? draft.savedId : null;
        if (DefinitionFiles.save(kind, draft.json, oldId) == null) {
            // The result does not show on the screen: a toast.
            Vanilla.toast(title, Component.translatable("screen.jaams_weaponry_ex.save.failed"), true);
            return;
        }
        draft.savedId = draft.id();
        if (draft.origin == Origin.JAR) {
            draft.origin = Origin.OVERRIDDEN;
        }
        draft.dirty = false;
        draft.source = draft.id() + ".json";
        draft.restatus();
    }

    /** Deletes a file of the config folder, or the override of a jar's definition (back to the jar's version). */
    private void removeSelected() {
        if (selected == null) {
            return;
        }
        Draft draft = selected;
        boolean fromJar = draft.origin != Origin.CONFIG;
        if (draft.savedId == null) {
            // Never saved: nothing on disk.
            drafts.remove(draft);
            selected = null;
            filter();
            rebuildWidgets();
            return;
        }
        minecraft.setScreen(new ConfirmScreen(yes -> {
            if (yes) {
                if (fromJar) {
                    DefinitionFiles.delete(kind, draft.savedId);
                    JsonObject jar = DefinitionFiles.jarVersion(kind, draft.savedId);
                    if (jar != null) {
                        draft.json = jar;
                    }
                    draft.origin = Origin.JAR;
                    draft.dirty = false;
                } else {
                    DefinitionFiles.delete(kind, draft.savedId);
                    drafts.remove(draft);
                    selected = null;
                    filter();
                }
            }
            minecraft.setScreen(this);
        }, Component.translatable(fromJar ? "screen.jaams_weaponry_ex.reset.confirm" : "screen.jaams_weaponry_ex.delete.confirm",
                draft.name()), Component.translatable(fromJar ? "screen.jaams_weaponry_ex.reset.tooltip"
                        : "screen.jaams_weaponry_ex.delete.tooltip")));
    }

    private void openProblems() {
        if (selected != null) {
            minecraft.setScreen(new ProblemsScreen(this, Component.translatable("screen.jaams_weaponry_ex.problems"),
                    List.of(new ProblemsScreen.Group(selected.name(), selected.report(kind).issues()))));
        }
    }

    private long unsaved() {
        return drafts.stream().filter(draft -> draft.dirty).count();
    }

    @Override
    public void onClose() {
        if (unsaved() == 0) {
            minecraft.setScreen(parent);
            return;
        }
        minecraft.setScreen(new ConfirmScreen(yes -> minecraft.setScreen(yes ? parent : this),
                Component.translatable("screen.jaams_weaponry_ex.discard.title"),
                Component.translatable("screen.jaams_weaponry_ex.discard", unsaved())));
    }

    // --------------------------------------------------------------------------------------------
    // JSON
    // --------------------------------------------------------------------------------------------

    @Override
    @Nullable
    protected String jsonText() {
        return selected == null ? null : selected.text();
    }

    @Override
    protected String jsonTitle() {
        return selected == null ? "JSON" : kind.configFolder.substring(kind.configFolder.lastIndexOf('/') + 1) + "/" + selected.id() + ".json";
    }

    @Override
    protected boolean applyJson(String text) {
        JsonObject json = DefinitionFiles.parse(text);
        if (selected == null || json == null) {
            return false;
        }
        if (!json.equals(selected.json)) {
            selected.json = json;
            selected.revision++;
            selected.dirty = true;
            refreshSave();
        }
        return true;
    }

    @Override
    protected void changed() {
        if (selected != null) {
            selected.dirty = true;
            selected.revision++;
        }
        refreshSave();
        super.changed();
    }

    // --------------------------------------------------------------------------------------------
    // Form
    // --------------------------------------------------------------------------------------------

    protected JsonObject json() {
        return selected.json;
    }

    /** The definition as the loader reads it (for the weapons it makes); null when the JSON does not fit it. */
    @Nullable
    protected TierDefinition definition() {
        return selected == null ? null : selected.definition();
    }

    /** How a weapon of the definition looks now (its colours and textures), for the preview. */
    protected TextureSection.Look look(String weapon) {
        TierDefinition def = definition();
        if (def == null) {
            return TextureSection.Look.plain(color());
        }
        WeaponSpec spec = WeaponSpec.byName(weapon);
        return spec != null ? def.look(spec) : (def.textures == null ? new TextureSection() : def.textures).look(def, weapon);
    }

    private List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        rows.add(searchRow());
        if (!search.isBlank()) {
            rows.addAll(searchResults(search.trim().toLowerCase(Locale.ROOT)));
            return rows;
        }
        rows.addAll(sectionRows());
        return rows;
    }

    /** What is searched in every section's options (kept while the editor is open again). */
    private static String search = "";
    private boolean searchFocus;
    @Nullable
    private EditBox searchBox;

    /** The search of the options: typed, the form lists the options of every section whose name has the text. */
    private Row searchRow() {
        return (x, y, w, h) -> {
            EditBox box = new EditBox(font, x + 1, y + 1, w - 24, h - 2, Component.translatable("screen.jaams_weaponry_ex.search"));
            box.setMaxLength(64);
            box.setValue(search);
            Vanilla.hint(box, Component.translatable("screen.jaams_weaponry_ex.search.hint").withStyle(ChatFormatting.DARK_GRAY));
            box.setResponder(value -> {
                if (!value.equals(search)) {
                    search = value;
                    searchFocus = true;
                    formScroll = 0;
                    minecraft.tell(this::rebuildWidgets);
                }
            });
            addRenderableWidget(box);
            searchBox = box;
            addRenderableWidget(Button.builder(Component.literal("x"), b -> {
                search = "";
                searchFocus = false;
                rebuildWidgets();
            }).bounds(x + w - 20, y, 20, h).tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.search.clear")))
                    .build()).active = !search.isEmpty();
            if (searchFocus) {
                setFocused(box);
                box.setFocused(true);
                box.moveCursorToEnd();
            }
        };
    }

    /** Every option of every section whose name (or path) has the text, under the name of its section. */
    private List<Row> searchResults(String query) {
        List<Row> out = new ArrayList<>();
        Section shown = section;
        try {
            for (Section each : sections()) {
                section = each;
                List<Row> found = new ArrayList<>();
                for (Row row : sectionRows()) {
                    if (row instanceof PathRow pathRow) {
                        String path = pathRow.path();
                        String name = field(path).getString().toLowerCase(Locale.ROOT);
                        if (name.contains(query) || path.toLowerCase(Locale.ROOT).contains(query)) {
                            found.add(row);
                        }
                    }
                }
                if (!found.isEmpty()) {
                    out.add(headingRow(Component.translatable("screen.jaams_weaponry_ex.section." + each.name().toLowerCase(Locale.ROOT)),
                            null));
                    out.addAll(found);
                }
            }
        } finally {
            section = shown;
        }
        if (out.isEmpty()) {
            out.add(infoRow(() -> Component.translatable("screen.jaams_weaponry_ex.search.none"), 0x909090));
        }
        return out;
    }

    @Override
    protected void searchShortcut() {
        formScroll = 0;
        searchFocus = true;
        rebuildWidgets();
    }

    @Override
    protected void saveShortcut() {
        if (selected != null && selected.dirty) {
            saveSelected();
        }
    }

    private List<Row> sectionRows() {
        List<Row> rows = new ArrayList<>();
        switch (section) {
            case GENERAL -> rows.addAll(generalRows());
            case STATS -> rows.addAll(statsRows());
            case RECIPE -> rows.addAll(recipeRows());
            case TEXTURES -> rows.addAll(textureRows());
            case EFFECTS -> rows.addAll(effectRows());
            case WORLD -> rows.addAll(worldRows());
            case TEXT -> rows.addAll(textRows());
            default -> {
            }
        }
        return rows;
    }

    // --------------------------------------------------------------------------------------------
    // Stats: the tier's numbers, or a weapon's own; attributes
    // --------------------------------------------------------------------------------------------

    /** The weapon the per-weapon sections edit ("*" when every weapon, or a single weapon file). */
    protected String target() {
        return texturesPerWeapon() ? weaponTarget : "*";
    }

    private Component targetName() {
        String target = target();
        WeaponSpec spec = WeaponSpec.byName(target);
        return target.equals("*") || spec == null ? Component.translatable("screen.jaams_weaponry_ex.textures.all")
                : EditorValues.weaponName(spec);
    }

    /**
     * General: the names, the colours of the material and of the handle, where it goes in the creative tab, its tags
     * and the mods it needs.
     */
    private List<Row> generalRows() {
        List<Row> rows = new ArrayList<>();
        if (baseTier()) {
            // A tier of Jaam's Weaponry keeps its id: its items are the base mod's.
            String from = DefinitionFiles.string(json(), "base_namespace").trim();
            rows.add(headingRow(Component.translatable("screen.jaams_weaponry_ex.base_tier", selected.id(),
                    net.minecraftforge.fml.ModList.get().getModContainerById(from.isEmpty() ? "jaams_weaponry" : from)
                            .map(c -> c.getModInfo().getDisplayName()).orElse(from.isEmpty() ? "Jaam's Weaponry" : from)),
                    Component.translatable("screen.jaams_weaponry_ex.base_tier.tooltip")));
        } else {
            rows.add(textRow("id", () -> selected.id(), value -> json().addProperty("id", value), this::freeId));
        }
        if (baseTier()) {
            TierDefinition def = definition();
            if (!net.jaams.weaponry_ex.registry.BaseTiers.active()) {
                rows.add(infoRow(() -> Component.translatable("screen.jaams_weaponry_ex.base_tier.no_mixins"), 0xFF5555));
            } else if (def != null && !net.jaams.weaponry_ex.registry.BaseTiers.anyRegistered(def)) {
                rows.add(infoRow(() -> Component.translatable("screen.jaams_weaponry_ex.base_tier.not_made"), 0xFFAA55));
            }
        }
        rows.add(text("display_name"));
        if (baseTier()) {
            String mode = DefinitionFiles.string(json(), "tier.left_out").trim();
            rows.add(cycleRow("tier.left_out", List.of("hide", "remove"), mode.equals("remove") ? "remove" : "hide",
                    "screen.jaams_weaponry_ex.left_out.", picked -> DefinitionFiles.set(json(), "tier.left_out",
                            new JsonPrimitive(picked))));
        }
        rows.add(toggleRow("enabled", () -> DefinitionFiles.bool(json(), "enabled", true),
                value -> json().addProperty("enabled", value)));
        rows.addAll(ownRows(Section.GENERAL));
        if (baseTier()) {
            // The base mod's own textures, or this mod's look (colours, textures of one's own): the colours below only
            // show when it is off, since they would change nothing.
            rows.add(toggleRow("properties.original_look", this::originalLook, value -> {
                DefinitionFiles.set(json(), "properties.original_look", new JsonPrimitive(value));
                minecraft.tell(this::rebuildWidgets);
            }));
        }
        if (!originalLook()) {
            rows.add(colorRow());
            if (hasHandle()) {
                rows.add(optionalColorRow("properties.handle_color", "properties.handle_color"));
            }
            // A palette (Textures) colours by shade in place of these: said here, so a colour that seems not to work
            // is explained.
            boolean palette = !paletteAt("properties.palette").isEmpty() || !paletteAt("textures.weapons.*.palette").isEmpty();
            boolean handlePalette = !paletteAt("properties.handle_palette").isEmpty()
                    || !paletteAt("textures.weapons.*.handle_palette").isEmpty();
            if (palette || handlePalette) {
                rows.add(infoRow(() -> Component.translatable(palette && handlePalette ? "screen.jaams_weaponry_ex.palette.over_both"
                        : palette ? "screen.jaams_weaponry_ex.palette.over_material" : "screen.jaams_weaponry_ex.palette.over_handle"),
                        0xFFD060));
            }
        }
        rows.add(headingRow("creative_tab"));
        if (kind == Kind.TIER && !baseTier()) {
            // The kind of the two material items this mod makes (a tier of the original mod has that mod's own).
            rows.add(pick("tier.material_type", () -> EditorValues.MATERIAL_TYPES, PickerScreen.Icons.NONE));
        }
        rows.add(pick("tier.tab_insert_after", EditorValues::items, PickerScreen.Icons.ITEMS));
        rows.add(headingRow("tags"));
        rows.add(listRow("tags.tier"));
        if (kind == Kind.TIER && !baseTier()) {
            rows.add(listRow("tags.materials"));
            rows.add(bool("tags.tier_tag.enabled", true));
            rows.add(bool("tier.base_tags", true));
        } else if (kind == Kind.TIER) {
            // The original mod's weapons are always in its weapon tags (katanas, daggers...), the ones added too.
            rows.add(bool("tags.tier_tag.enabled", true));
        }
        rows.addAll(conditionRows());
        return rows;
    }

    // --------------------------------------------------------------------------------------------
    // Recipe: how the file's weapons are made, and a recipe of its own for any weapon
    // --------------------------------------------------------------------------------------------

    private static final List<String> RECIPE_TYPES = List.of("normal", "smithing", "none");

    /**
     * The recipe type of the file (crafted, upgraded at a smithing table, or none) and its materials; then, for the
     * weapon picked (or the single weapon of the file), a recipe of its own: a crafting grid to fill, or a smithing
     * upgrade. The preview shows the recipe the weapon ends up with.
     */
    private List<Row> recipeRows() {
        List<Row> rows = new ArrayList<>();
        targetHeading(rows, "recipe");
        String target = target();
        if (kind == Kind.ITEM || target.equals("*")) {
            String type = DefinitionFiles.string(json(), "recipe.recipe_type").trim();
            String now = RECIPE_TYPES.contains(type) ? type : "none";
            rows.add(cycleRow("recipe.recipe_type", RECIPE_TYPES, now, baseTier() ? "screen.jaams_weaponry_ex.recipe_type_base."
                    : "screen.jaams_weaponry_ex.recipe_type.",
                    picked -> DefinitionFiles.set(json(), "recipe.recipe_type", new JsonPrimitive(picked))));
            rows.add(pick("recipe.base_material", EditorValues::items, PickerScreen.Icons.ITEMS));
            if (kind == Kind.TIER && !baseTier()) {
                rows.add(pick("recipe.ingot_material", EditorValues::items, PickerScreen.Icons.ITEMS));
            }
            if (now.equals("smithing")) {
                rows.add(headingRow("smithing"));
                rows.add(pick("tier.base_tier", EditorValues::baseTiers, PickerScreen.Icons.NONE));
                rows.add(pick("recipe.smithing_template", EditorValues::items, PickerScreen.Icons.ITEMS));
                rows.add(pick("recipe.smithing_table", EditorValues::blocks, PickerScreen.Icons.ITEMS));
            }
        }
        WeaponSpec weapon = kind == Kind.ITEM ? fileWeapon() : WeaponSpec.byName(target);
        if (weapon != null) {
            ownRecipeRows(rows, weapon);
        } else if (kind == Kind.TIER) {
            rows.add(infoRow(() -> Component.translatable("screen.jaams_weaponry_ex.recipe.pick_hint"), 0x909090));
        }
        // Weapons with a recipe of their own keep it whatever the recipe type: say so, and offer to drop them.
        JsonElement own = DefinitionFiles.get(json(), "weapon_recipes");
        int owned = own != null && own.isJsonObject() ? own.getAsJsonObject().size() : 0;
        if (owned > 0 && (kind == Kind.TIER ? target.equals("*") : true)) {
            rows.add(infoRow(() -> Component.translatable("screen.jaams_weaponry_ex.recipe.owned", owned), 0xFFD060));
            rows.add(buttonsRow(List.of(new Action(Component.translatable("screen.jaams_weaponry_ex.recipe.owned.clear"), b -> {
                DefinitionFiles.set(json(), "weapon_recipes", null);
                changed();
                rebuildWidgets();
            }))));
        }
        return rows;
    }

    private static final List<String> OWN_TYPES = List.of("default", "shaped", "shapeless", "smithing", "none");

    /** The recipe of one weapon: the file's (default), a crafting grid, a smithing upgrade, or none at all. */
    private void ownRecipeRows(List<Row> rows, WeaponSpec weapon) {
        String at = "weapon_recipes." + weapon.name();
        JsonElement own = DefinitionFiles.get(json(), at);
        String type = own == null || !own.isJsonObject() ? "default" : DefinitionFiles.string(json(), at + ".type").trim();
        String now = OWN_TYPES.contains(type) ? type : own == null ? "default" : "shaped";
        if (kind == Kind.ITEM) {
            rows.add(headingRow("recipe.own"));
        }
        rows.add(cycleRow("recipe.own_type", OWN_TYPES, now, baseTier() ? "screen.jaams_weaponry_ex.own_recipe_base."
                : "screen.jaams_weaponry_ex.own_recipe.", picked -> {
            if (picked.equals("default")) {
                DefinitionFiles.set(json(), at, null);
                pruneEmpty("weapon_recipes");
                return;
            }
            boolean had = DefinitionFiles.get(json(), at) != null;
            // A recipe of its own starts from the one the weapon has now (as the preview shows it), so nothing is lost.
            TierDefinition def = definition();
            JsonObject previewRecipe = !had && def != null ? shownRecipe(def, weapon) : null;
            JsonObject start = previewRecipe != null ? ownFrom(previewRecipe, weapon) : null;
            JsonObject recipe = DefinitionFiles.object(json(), at);
            recipe.addProperty("type", picked);
            boolean startSmithing = start != null && "smithing".equals(DefinitionFiles.string(start, "type"));
            if ((picked.equals("shaped") || picked.equals("shapeless")) && !recipe.has("grid")) {
                recipe.add("grid", start != null && !startSmithing && start.has("grid") ? start.get("grid") : defaultGrid(weapon));
                if (start != null && start.has("count")) {
                    recipe.add("count", start.get("count"));
                }
            }
            if (picked.equals("smithing") && !recipe.has("addition")) {
                if (startSmithing) {
                    recipe.add("template", start.get("template"));
                    recipe.add("base", start.get("base"));
                    recipe.add("addition", start.get("addition"));
                } else {
                    recipe.addProperty("template", "minecraft:netherite_upgrade_smithing_template");
                    recipe.addProperty("addition", "@raw");
                }
            }
        }));
        if (now.equals("shaped") || now.equals("shapeless")) {
            for (int row = 0; row < 3; row++) {
                rows.add(gridRow(at, row, now.equals("shaped")));
            }
            rows.add(integer(at + ".count", 1, 64));
            rows.add(buttonsRow(List.of(new Action(Component.translatable("screen.jaams_weaponry_ex.grid.default"), b -> {
                DefinitionFiles.object(json(), at).add("grid", defaultGrid(weapon));
                changed();
                rebuildWidgets();
            }), new Action(Component.translatable("screen.jaams_weaponry_ex.grid.clear"), b -> {
                JsonArray grid = new JsonArray();
                for (int i = 0; i < 9; i++) {
                    grid.add("");
                }
                DefinitionFiles.object(json(), at).add("grid", grid);
                changed();
                rebuildWidgets();
            }))));
        } else if (now.equals("smithing")) {
            rows.add(pick(at + ".template", EditorValues::items, PickerScreen.Icons.ITEMS));
            rows.add(pick(at + ".base", EditorValues::items, PickerScreen.Icons.ITEMS));
            rows.add(pick(at + ".addition", () -> withTokens(EditorValues.items()), this::drawIngredient));
        }
    }

    /** A button cycling through values, each shown by its translation. */
    private Row cycleRow(String key, List<String> values, String now, String labels, java.util.function.Consumer<String> set) {
        return pathed(key, (x, y, w, h) -> addRenderableWidget(net.minecraft.client.gui.components.CycleButton.<String>builder(
                v -> Component.translatable(labels + v)).withValues(values).withInitialValue(now)
                .create(x, y, w, h, field(key), (b, picked) -> {
                    set.accept(picked);
                    changed();
                    minecraft.tell(this::rebuildWidgets);
                })).setTooltip(fieldHelp(key)));
    }

    // --------------------------------------------------------------------------------------------
    // The original of a file: what a right click resets a field to, and what changed fields are marked against
    // --------------------------------------------------------------------------------------------

    /** Values that are not reset (they say what the file is). */
    private static final java.util.Set<String> NOT_RESET = java.util.Set.of("id", "base_mod", "base_namespace", "base_prefix",
            "weapon", "example");

    @Nullable
    private JsonObject originalJson;
    @Nullable
    private String originalFor;
    @Nullable
    private static JsonObject defaultsJson;
    private final Map<String, Boolean> differs = new java.util.HashMap<>();
    private int differsRevision = -1;
    @Nullable
    private Draft differsDraft;

    /** The mod's own version of the file (a file it ships), or null: only those are marked against. */
    @Nullable
    private JsonObject originalOf() {
        if (selected == null) {
            return null;
        }
        String id = selected.savedId != null ? selected.savedId : DefinitionFiles.string(json(), "id");
        String key = kind + ":" + id;
        if (!key.equals(originalFor)) {
            originalFor = key;
            originalJson = id.isBlank() ? null : DefinitionFiles.jarVersion(kind, id);
        }
        return originalJson;
    }

    private static JsonObject defaultsOf() {
        if (defaultsJson == null) {
            JsonObject made = DefinitionFiles.GSON.toJsonTree(new TierDefinition()).getAsJsonObject();
            if (made.has("properties") && made.get("properties").isJsonObject()) {
                made.getAsJsonObject("properties").remove("parsedColor");
            }
            defaultsJson = made;
        }
        return defaultsJson;
    }

    /** The value at a path, or the default when the file does not write it. */
    @Nullable
    private static JsonElement valueOrDefault(JsonObject root, String path) {
        JsonElement value = DefinitionFiles.get(root, path);
        return value != null && !value.isJsonNull() ? value : DefinitionFiles.get(defaultsOf(), path);
    }

    @Override
    protected boolean differsFromOriginal(String path) {
        if (selected == null) {
            return false;
        }
        if (differsDraft != selected || differsRevision != selected.revision) {
            differs.clear();
            differsDraft = selected;
            differsRevision = selected.revision;
        }
        return differs.computeIfAbsent(path, p -> {
            JsonObject original = originalOf();
            if (original == null || NOT_RESET.contains(p)) {
                return false;
            }
            return !java.util.Objects.equals(valueOrDefault(json(), p), valueOrDefault(original, p));
        });
    }

    @Override
    protected boolean resetToOriginal(String path) {
        if (selected == null || NOT_RESET.contains(path)) {
            return false;
        }
        JsonObject original = originalOf();
        JsonElement target = original != null ? DefinitionFiles.get(original, path) : null;
        JsonElement now = DefinitionFiles.get(json(), path);
        if (java.util.Objects.equals(now, target)) {
            return false;
        }
        DefinitionFiles.set(json(), path, target == null || target.isJsonNull() ? null : target.deepCopy());
        pruneTextures();
        changed();
        rebuildWidgets();
        return true;
    }

    /** The material tokens first, then the items. */
    private static List<String> withTokens(List<String> items) {
        List<String> out = new ArrayList<>(List.of("@raw", "@double", "@heavy"));
        out.addAll(items);
        return out;
    }

    /** The grid the tier's recipe type would use for a weapon (its pattern, with the material tokens). */
    private JsonArray defaultGrid(WeaponSpec weapon) {
        String[] cells = new String[9];
        java.util.Arrays.fill(cells, "");
        for (net.jaams.weaponry_ex.data.RecipeSpec spec : net.jaams.weaponry_ex.data.RecipeSpec.RECIPES) {
            if (!spec.weapon().equals(weapon.name())) {
                continue;
            }
            for (int row = 0; row < spec.pattern().size() && row < 3; row++) {
                String line = spec.pattern().get(row);
                for (int column = 0; column < line.length() && column < 3; column++) {
                    String value = spec.key().get(line.charAt(column));
                    cells[row * 3 + column] = value == null ? "" : value;
                }
            }
        }
        JsonArray grid = new JsonArray();
        for (String cell : cells) {
            grid.add(cell);
        }
        return grid;
    }

    /**
     * One row of the crafting grid: three slots (a click picks what goes there, a right click empties it); the first row
     * also shows the arrow and the weapon made.
     */
    private Row gridRow(String at, int row, boolean shaped) {
        return (x, y, w, h) -> {
            int size = 18;
            int left = x + Math.max(0, (w - (3 * size + 2 * 2 + 40)) / 2);
            for (int column = 0; column < 3; column++) {
                int index = row * 3 + column;
                int sx = left + column * (size + 2);
                addRenderableWidget(new net.jaams.weaponry_ex.screen.widget.GridSlot(sx, y, size, () -> gridCell(at, index),
                        this::drawIngredient, button -> {
                            if (button == 1) {
                                setGridCell(at, index, "");
                                return;
                            }
                            minecraft.setScreen(new PickerScreen(this, Component.translatable("screen.jaams_weaponry_ex.grid.pick"),
                                    withTokens(EditorValues.items()), PickerScreen.Icons.ITEMS, gridCell(at, index),
                                    picked -> setGridCell(at, index, picked)));
                        }));
            }
            if (row == 1) {
                int ax = left + 3 * (size + 2) + 4;
                addRenderableOnly((graphics, mouseX, mouseY, partial) -> {
                    graphics.drawString(font, shaped ? "\u2192" : "\u2192", ax + 2, y + 5, 0xC0C0C0, false);
                    WeaponSpec weapon = kind == Kind.ITEM ? fileWeapon() : WeaponSpec.byName(target());
                    Vanilla.entityBox(graphics, ax + 14, y, ax + 32, y + 18);
                    if (weapon != null) {
                        drawWeapon(graphics, weapon.name(), ax + 15, y + 1, 1);
                    }
                });
            }
        };
    }

    private String gridCell(String at, int index) {
        JsonElement grid = DefinitionFiles.get(json(), at + ".grid");
        if (grid == null || !grid.isJsonArray() || index >= grid.getAsJsonArray().size()) {
            return "";
        }
        JsonElement cell = grid.getAsJsonArray().get(index);
        return cell.isJsonPrimitive() ? cell.getAsString() : "";
    }

    private void setGridCell(String at, int index, String value) {
        JsonArray grid = DefinitionFiles.array(json(), at + ".grid");
        while (grid.size() < 9) {
            grid.add("");
        }
        grid.set(index, new JsonPrimitive(value == null ? "" : value));
        changed();
    }

    /** What a slot of the grid holds: an item, a tag's first item, or the tier's material (its own icons). */
    private void drawIngredient(GuiGraphics graphics, String value, int x, int y) {
        if (value == null || value.isBlank()) {
            return;
        }
        if (value.startsWith("@")) {
            // The tier's own material: the raw one (an item or a tag), or its double or heavy item, drawn as it is.
            String material = DefinitionFiles.string(json(), "recipe.base_material").trim();
            TierDefinition def = definition();
            if (value.equals("@raw")) {
                net.jaams.weaponry_ex.screen.IngredientIcon.draw(graphics, material.isEmpty() ? "minecraft:iron_ingot" : material,
                        x, y);
            } else if (def != null && def.hasMaterials()) {
                WeaponIcon.material(graphics, def.getMaterialType().baseModelName(value.equals("@heavy")
                        ? net.jaams.weaponry_ex.data.TierSection.Density.HEAVY : net.jaams.weaponry_ex.data.TierSection.Density.LIGHT),
                        color(), def.textures == null ? null : def.textures.material(value.equals("@heavy")), x, y, 1);
            } else {
                ResourceLocation base = def == null ? null
                        : net.jaams.weaponry_ex.registry.BaseTiers.materialItem(def, value.equals("@heavy") ? "heavy" : "double");
                net.jaams.weaponry_ex.screen.IngredientIcon.draw(graphics, base != null ? base.toString()
                        : material.isEmpty() ? "minecraft:iron_ingot" : material, x, y);
            }
            return;
        }
        net.jaams.weaponry_ex.screen.IngredientIcon.draw(graphics, value, x, y);
    }

    /** Whether the file is one of Jaam's Weaponry's own tiers ("diamond"...). */
    protected boolean baseTier() {
        return selected != null && DefinitionFiles.bool(json(), "base_mod", false);
    }

    /** The id a weapon of this base tier has in the mod the tier is from ("jaams_weaponry_ma:vintage_katana"). */
    protected ResourceLocation baseItemId(WeaponSpec spec) {
        String namespace = DefinitionFiles.string(json(), "base_namespace").trim();
        String prefix = DefinitionFiles.string(json(), "base_prefix").trim();
        return ResourceLocation.fromNamespaceAndPath(namespace.isEmpty() ? net.jaams.weaponry_ex.JaamsWeaponryExMod.BASE_NAMESPACE : namespace,
                (prefix.isEmpty() ? selected.id() : prefix) + "_" + spec.registryName());
    }

    /** A base tier that keeps the base mod's textures (then its weapons are drawn as the game has them). */
    protected boolean originalLook() {
        return baseTier() && DefinitionFiles.bool(json(), "properties.original_look", true);
    }

    /**
     * A weapon in the preview: as it will look (this mod's look), or, for a weapon of a base tier with its own textures,
     * the base mod's item itself.
     */
    protected void drawWeapon(GuiGraphics graphics, String weapon, int x, int y, int scale) {
        WeaponSpec spec = WeaponSpec.byName(weapon);
        if (originalLook() && WeaponIcon.original(graphics, definition(), spec, x, y, scale)) {
            return;
        }
        WeaponIcon.weapon(graphics, weapon, look(weapon), x, y, scale);
    }

    /**
     * Whether the weapon(s) edited have a handle to colour: every weapon of a tier together does; one weapon picked, or
     * a single weapon, only when its texture has a handle layer.
     */
    protected boolean hasHandle() {
        if (texturesPerWeapon() && !weaponTarget.equals("*")) {
            WeaponSpec spec = WeaponSpec.byName(weaponTarget);
            return spec == null || weaponHasHandle(spec);
        }
        return true;
    }

    /** Whether a weapon's inventory texture has a handle layer with any pixel in it. */
    protected static boolean weaponHasHandle(WeaponSpec spec) {
        WeaponIcon.Pixels pixels = WeaponIcon.pixels(spec.name(), false);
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

    /** Whether Epic Fight is there (its trail colour is only offered then). */
    private static boolean epicFight() {
        return net.minecraftforge.fml.ModList.get().isLoaded("epicfight");
    }

    /**
     * The heading of a section set per weapon: "Every weapon" (with how to pick one as its help), or the weapon picked
     * with a back button to every weapon. A single weapon file has none.
     */
    private void targetHeading(List<Row> rows, String what) {
        if (!texturesPerWeapon()) {
            return;
        }
        String target = target();
        WeaponSpec spec = WeaponSpec.byName(target);
        if (target.equals("*") || spec == null) {
            rows.add(headingRow(Component.translatable("screen.jaams_weaponry_ex." + what + ".all"),
                    Component.translatable("screen.jaams_weaponry_ex.target.pick")));
        } else {
            rows.add(backHeadingRow(Component.translatable("screen.jaams_weaponry_ex." + what + ".one", EditorValues.weaponName(spec)),
                    Component.translatable("screen.jaams_weaponry_ex.target.back"), () -> {
                        weaponTarget = "*";
                        formScroll = 0;
                        rebuildWidgets();
                    }));
        }
    }

    /** The weapon a single weapon file is (null for a tier, or when it names none). */
    @Nullable
    protected WeaponSpec fileWeapon() {
        return kind == Kind.ITEM ? WeaponSpec.byName(DefinitionFiles.string(json(), "weapon").trim()) : null;
    }

    private List<Row> statsRows() {
        List<Row> rows = new ArrayList<>();
        targetHeading(rows, "stats");
        String target = target();
        boolean every = target.equals("*");
        if (every || kind == Kind.ITEM) {
            // The numbers worked out to put it among other tiers (the balance in the preview compares them).
            rows.add(buttonsRow(List.of(new Action(Component.translatable("screen.jaams_weaponry_ex.balance.fit"),
                    b -> openFit(), Component.translatable("screen.jaams_weaponry_ex.balance.fit.tooltip")))));
        }
        if (kind == Kind.TIER && every) {
            // The tier's numbers: every weapon takes them, plus what its kind adds.
            rows.add(integer("properties.durability", 1, 100000));
            rows.add(decimal("properties.attack_damage_bonus", -100, 1000, 0.5));
            rows.add(decimal("properties.speed", 0, 100, 0.1));
            rows.add(integer("properties.harvest_level", 0, 10));
            rows.add(integer("properties.enchantability", 0, 100));
        } else {
            // One weapon: the numbers it ends up with, each empty for what the tier (or the file) gives it.
            WeaponSpec spec = kind == Kind.ITEM ? fileWeapon() : WeaponSpec.byName(target);
            String at = "weapon_stats." + (kind == Kind.ITEM ? "*" : target);
            rows.add(optionalNumber("weapon_stats.attack_damage", at + ".attack_damage", 0, 1000, 0.5, spec, Stat.DAMAGE));
            rows.add(optionalNumber("weapon_stats.attack_speed", at + ".attack_speed", 0.1, 20, 0.1, spec, Stat.SPEED));
            rows.add(optionalNumber("weapon_stats.durability", at + ".durability", 1, 100000, 1, spec, Stat.DURABILITY));
            rows.add(optionalNumber("weapon_stats.enchantability", at + ".enchantability", 0, 100, 1, spec, Stat.ENCHANTABILITY));
            if (kind == Kind.ITEM && spec != null && (spec.kind() == WeaponSpec.Kind.PICKAXE || spec.kind() == WeaponSpec.Kind.AXE)) {
                rows.add(decimal("properties.speed", 0, 100, 0.1));
                rows.add(integer("properties.harvest_level", 0, 10));
            }
        }
        if (kind == Kind.ITEM || every) {
            rows.add(bool("properties.fire_resistant", false));
            rows.add(pick("properties.repair_item", EditorValues::items, PickerScreen.Icons.ITEMS));
            rows.add(pick("properties.rarity", () -> EditorValues.RARITIES, PickerScreen.Icons.NONE));
            rows.add(optionalColorRow("properties.name_color", "properties.name_color"));
            rows.add(pick("properties.name_style", () -> EditorValues.NAME_STYLES, PickerScreen.Icons.NONE));
        }
        rows.add(headingRow(kind == Kind.ITEM ? "attributes" : every ? "attributes.every" : "attributes.weapon"));
        objectList(rows, kind == Kind.ITEM || every ? "attributes" : "weapon_stats." + target + ".attributes",
                "attribute", () -> {
                    JsonObject entry = new JsonObject();
                    entry.addProperty("attribute", "forge:entity_reach");
                    entry.addProperty("amount", 0.5);
                    entry.addProperty("operation", "addition");
                    entry.addProperty("slot", "mainhand");
                    return entry;
                }, (list, at) -> {
                    list.add(pick(at + ".attribute", EditorValues::attributes, PickerScreen.Icons.NONE));
                    list.add(decimal(at + ".amount", -1000, 1000, 0.05));
                    list.add(pick(at + ".operation", () -> EditorValues.OPERATIONS, PickerScreen.Icons.NONE));
                    list.add(pick(at + ".slot", () -> EditorValues.HANDS, PickerScreen.Icons.NONE));
                });
        return rows;
    }

    private enum Stat {
        DAMAGE, SPEED, DURABILITY, ENCHANTABILITY
    }

    /** A number that can be left empty: then the tier's value is used, and shows as the field's hint. */
    private Row optionalNumber(String key, String path, double min, double max, double step, @Nullable WeaponSpec spec,
            Stat stat) {
        java.util.function.Predicate<String> valid = value -> {
            if (value.isBlank()) {
                return true;
            }
            try {
                double number = Double.parseDouble(value.trim());
                return number >= min && number <= max && (step < 1 || number == Math.rint(number));
            } catch (NumberFormatException e) {
                return false;
            }
        };
        return (x, y, w, h) -> {
            textRow(key, () -> DefinitionFiles.string(json(), path), value -> {
                if (value.isBlank()) {
                    DefinitionFiles.set(json(), path, null);
                } else {
                    double number = Double.parseDouble(value.trim());
                    DefinitionFiles.set(json(), path, step >= 1 ? new JsonPrimitive((long) number) : new JsonPrimitive(number));
                }
                pruneEmpty("weapon_stats");
            }, valid).add(x, y, w, h);
            if (spec != null) {
                // The value the tier gives it, as the hint of the empty field.
                EditorValues.Stats tier = EditorValues.stats(DefinitionFiles.number(json(), "properties.attack_damage_bonus", 0),
                        (int) DefinitionFiles.number(json(), "properties.durability", 1461),
                        (int) DefinitionFiles.number(json(), "properties.enchantability", 14), spec, null);
                double value = switch (stat) {
                    case DAMAGE -> tier.damage();
                    case SPEED -> tier.speed();
                    case DURABILITY -> tier.durability();
                    case ENCHANTABILITY -> tier.enchantability();
                };
                children().stream().filter(child -> child instanceof EditBox box && box.getY() == y + 1
                        && box.getValue().isEmpty()).findFirst().ifPresent(child -> Vanilla.hint((EditBox) child,
                                Component.literal(EditorValues.number(value)).withStyle(ChatFormatting.DARK_GRAY)));
            }
        };
    }

    // --------------------------------------------------------------------------------------------
    // Lists of entries (status effects, attributes, spawns, loot, required mods)
    // --------------------------------------------------------------------------------------------

    /**
     * The entries of a list, each with its rows (made by {@code rows} from the entry's path, "while_held.0") and a
     * gap after it; then "Add" and "Remove last".
     */
    private void objectList(List<Row> rows, String path, String noun, java.util.function.Supplier<JsonObject> template,
            java.util.function.BiConsumer<List<Row>, String> entryRows) {
        JsonElement list = DefinitionFiles.get(json(), path);
        int count = list != null && list.isJsonArray() ? list.getAsJsonArray().size() : 0;
        for (int i = 0; i < count; i++) {
            entryRows.accept(rows, path + "." + i);
            rows.add((x, y, w, h) -> {
            });
        }
        rows.add(buttonsRow(List.of(new Action(Component.translatable("screen.jaams_weaponry_ex.list.add." + noun), b -> {
            DefinitionFiles.array(json(), path).add(template.get());
            changed();
            rebuildWidgets();
        }), new Action(Component.translatable("screen.jaams_weaponry_ex.list.remove"), b -> {
            JsonArray array = DefinitionFiles.array(json(), path);
            if (!array.isEmpty()) {
                array.remove(array.size() - 1);
                if (array.isEmpty()) {
                    DefinitionFiles.set(json(), path, null);
                    pruneEmpty("weapon_stats");
                }
                changed();
                rebuildWidgets();
            }
        }))));
    }

    /** Objects left empty under a map ("weapon_stats", "textures.weapons") are taken out. */
    private void pruneEmpty(String path) {
        JsonElement map = DefinitionFiles.get(json(), path);
        if (map != null && map.isJsonObject()) {
            map.getAsJsonObject().entrySet().removeIf(entry -> entry.getValue().isJsonObject()
                    && entry.getValue().getAsJsonObject().size() == 0);
            if (map.getAsJsonObject().size() == 0) {
                DefinitionFiles.set(json(), path, null);
            }
        }
    }

    /** The mods the file needs (it is not loaded without them); the other conditions are kept in the JSON. */
    private List<Row> conditionRows() {
        List<Row> rows = new ArrayList<>();
        rows.add(headingRow("conditions"));
        rows.add(infoRow(this::conditionStatus, 0xFFC0C0C0));
        if (baseTier()) {
            rows.add(infoRow(this::originalCondition, 0xFF909090));
        }
        objectList(rows, "conditions.mods", "mod", () -> {
            JsonObject entry = new JsonObject();
            entry.addProperty("modid", "minecraft");
            entry.addProperty("required", true);
            return entry;
        }, (list, at) -> {
            list.add(pick(at + ".modid", EditorValues::mods, PickerScreen.Icons.NONE));
            list.add(bool(at + ".required", true));
        });
        // "One of these mods": a list of mod ids, any of which is enough.
        rows.add(headingRow("conditions.any_mods"));
        JsonElement any = DefinitionFiles.get(json(), "conditions.any_mods");
        int count = any != null && any.isJsonArray() ? any.getAsJsonArray().size() : 0;
        for (int i = 0; i < count; i++) {
            rows.add(pick("conditions.any_mods." + i, EditorValues::mods, PickerScreen.Icons.NONE));
        }
        rows.add(buttonsRow(List.of(new Action(Component.translatable("screen.jaams_weaponry_ex.list.add.mod"), b -> {
            DefinitionFiles.array(json(), "conditions.any_mods").add("minecraft");
            changed();
            rebuildWidgets();
        }), new Action(Component.translatable("screen.jaams_weaponry_ex.list.remove"), b -> {
            JsonArray array = DefinitionFiles.array(json(), "conditions.any_mods");
            if (!array.isEmpty()) {
                array.remove(array.size() - 1);
                if (array.isEmpty()) {
                    DefinitionFiles.set(json(), "conditions.any_mods", null);
                }
                changed();
                rebuildWidgets();
            }
        }))));
        return rows;
    }

    /** The conditions of the file being edited, as the game reads them. */
    private net.jaams.weaponry_ex.data.Conditions draftConditions() {
        JsonElement node = DefinitionFiles.get(json(), "conditions");
        try {
            net.jaams.weaponry_ex.data.Conditions read = node == null || !node.isJsonObject() ? null
                    : DefinitionFiles.GSON.fromJson(node, net.jaams.weaponry_ex.data.Conditions.class);
            return read != null ? read : new net.jaams.weaponry_ex.data.Conditions();
        } catch (RuntimeException e) {
            return new net.jaams.weaponry_ex.data.Conditions();
        }
    }

    /** Whether the file is loaded with the mods installed now, and why not. */
    private Component conditionStatus() {
        List<String> unmet = draftConditions().unmet();
        boolean base = baseTier();
        if (!DefinitionFiles.bool(json(), "enabled", true)) {
            return Component.translatable(base ? "screen.jaams_weaponry_ex.conditions.off_base"
                    : "screen.jaams_weaponry_ex.conditions.off").withStyle(ChatFormatting.RED);
        }
        if (!unmet.isEmpty()) {
            return Component.translatable(base ? "screen.jaams_weaponry_ex.conditions.unmet_base"
                    : "screen.jaams_weaponry_ex.conditions.unmet", String.join(", ", unmet)).withStyle(ChatFormatting.GOLD);
        }
        return Component.translatable(base ? "screen.jaams_weaponry_ex.conditions.met_base"
                : "screen.jaams_weaponry_ex.conditions.met").withStyle(ChatFormatting.GREEN);
    }

    /**
     * For a tier of Jaam's Weaponry: the mods it registers the tier with (as the mod's own file of it says), and
     * whether this mod registers it in their place now.
     */
    private Component originalCondition() {
        JsonObject original = selected == null ? null : DefinitionFiles.jarVersion(kind, selected.savedId != null
                ? selected.savedId : DefinitionFiles.string(json(), "id"));
        List<String> needs = new ArrayList<>();
        JsonElement written = DefinitionFiles.get(json(), "base_requires");
        if (written == null && original != null) {
            written = original.get("base_requires");
        }
        if (written != null && written.isJsonArray()) {
            for (JsonElement entry : written.getAsJsonArray()) {
                if (entry.isJsonPrimitive() && !entry.getAsString().isBlank()) {
                    needs.add(entry.getAsString().trim());
                }
            }
        }
        if (needs.isEmpty() && original != null && original.has("conditions")) {
            try {
                net.jaams.weaponry_ex.data.Conditions read = DefinitionFiles.GSON.fromJson(original.get("conditions"),
                        net.jaams.weaponry_ex.data.Conditions.class);
                if (read != null && read.mods != null) {
                    for (net.jaams.weaponry_ex.data.ModCondition mod : read.mods) {
                        if (mod != null && mod.required && !mod.modId().isEmpty()) {
                            needs.add(mod.modId());
                        }
                    }
                }
            } catch (RuntimeException e) {
                // No original conditions to tell.
            }
        }
        if (needs.isEmpty()) {
            return Component.translatable("screen.jaams_weaponry_ex.conditions.original_always");
        }
        boolean missing = needs.stream().anyMatch(id -> !net.minecraftforge.fml.ModList.get().isLoaded(id));
        boolean registers = DefinitionFiles.bool(json(), "enabled", true) && draftConditions().matches();
        return Component.translatable(missing && registers ? "screen.jaams_weaponry_ex.conditions.original_forced"
                : "screen.jaams_weaponry_ex.conditions.original_needs", String.join(", ", needs));
    }

    // --------------------------------------------------------------------------------------------
    // Effects: on a hit, a critical hit, a kill, and while held
    // --------------------------------------------------------------------------------------------

    private static final List<String> TRIGGERS = List.of("on_hit", "on_kill", "while_held", "on_use", "fx");
    private String trigger = "on_hit";

    private List<Row> effectRows() {
        List<Row> rows = new ArrayList<>();
        // The triggers as tabs, three to a row.
        for (int from = 0; from < TRIGGERS.size(); from += 3) {
            rows.add(tabRow(TRIGGERS.subList(from, Math.min(TRIGGERS.size(), from + 3))));
        }
        if (trigger.equals("on_use")) {
            rows.addAll(useRows());
            return rows;
        }
        if (trigger.equals("fx")) {
            rows.addAll(fxRows());
            return rows;
        }
        if (trigger.equals("while_held")) {
            objectList(rows, "while_held", "effect", () -> {
                JsonObject entry = new JsonObject();
                entry.addProperty("effect", "minecraft:speed");
                entry.addProperty("amplifier", 0);
                entry.addProperty("slot", "mainhand");
                return entry;
            }, (list, at) -> {
                list.add(bool(at + ".enabled", true));
                list.add(pick(at + ".effect", EditorValues::effects, PickerScreen.Icons.NONE));
                list.add(integer(at + ".amplifier", 0, 255));
                list.add(pick(at + ".slot", () -> EditorValues.HELD_SLOTS, PickerScreen.Icons.NONE));
                list.add(bool(at + ".particles", false));
                list.add(bool(at + ".icon", true));
                list.add(bool(at + ".show_tooltip", true));
                list.add(listRow(at + ".only_items"));
            });
            return rows;
        }
        rows.addAll(triggerRows(trigger));
        return rows;
    }

    private Row tabRow(List<String> tabs) {
        return (x, y, w, h) -> {
            int[] specs = new int[tabs.size()];
            java.util.Arrays.fill(specs, -1);
            Rect[] cells = EditorLayout.split(new Rect(x, y, w, h), 2, specs);
            for (int i = 0; i < tabs.size(); i++) {
                String each = tabs.get(i);
                Button tab = button(Component.translatable("screen.jaams_weaponry_ex.trigger." + each), b -> {
                    trigger = each;
                    formScroll = 0;
                    rebuildWidgets();
                }, cells[i]);
                tab.setTooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.trigger." + each + ".tooltip")));
                tab.active = !each.equals(trigger);
            }
        };
    }

    // --------------------------------------------------------------------------------------------
    // Right click and sounds
    // --------------------------------------------------------------------------------------------

    /** The right click: on or off, the ability (each shows its own options), cooldown, sound and particles. */
    private List<Row> useRows() {
        List<Row> rows = new ArrayList<>();
        rows.add(toggleRow("on_use.enabled", () -> DefinitionFiles.bool(json(), "on_use.enabled", false), value -> {
            DefinitionFiles.set(json(), "on_use.enabled", new JsonPrimitive(value));
            minecraft.tell(this::rebuildWidgets);
        }));
        if (!DefinitionFiles.bool(json(), "on_use.enabled", false)) {
            return rows;
        }
        String ability = DefinitionFiles.string(json(), "on_use.ability");
        String now = EditorValues.ABILITIES.contains(ability) ? ability : "dash";
        rows.add((x, y, w, h) -> addRenderableWidget(net.minecraft.client.gui.components.CycleButton.<String>builder(
                v -> Component.translatable("jaams_weaponry_ex.ability." + v)).withValues(EditorValues.ABILITIES)
                .withInitialValue(now).create(x, y, w, h, field("on_use.ability"), (b, picked) -> {
                    DefinitionFiles.set(json(), "on_use.ability", new JsonPrimitive(picked));
                    changed();
                    minecraft.tell(this::rebuildWidgets);
                })).setTooltip(fieldHelp("on_use.ability")));
        rows.add(integer("on_use.cooldown", 0, 72000));
        rows.add(bool("on_use.sneak", false));
        switch (now) {
            case "projectile" -> {
                rows.add(pick("on_use.projectile", EditorValues::projectiles, PickerScreen.Icons.NONE));
                rows.add(decimal("on_use.power", 0.1, 10, 0.1));
                rows.add(decimal("on_use.damage", 0, 1000, 0.5));
            }
            case "shockwave" -> {
                rows.add(decimal("on_use.radius", 0.5, 16, 0.5));
                rows.add(decimal("on_use.damage", 0, 1000, 0.5));
                rows.add(decimal("on_use.power", 0, 10, 0.1));
            }
            case "heal" -> rows.add(decimal("on_use.heal", 0, 100, 0.5));
            case "effect" -> {
                rows.add(pick("on_use.effect", EditorValues::effects, PickerScreen.Icons.NONE));
                rows.add(integer("on_use.amplifier", 0, 255));
                rows.add(integer("on_use.duration", 1, 72000));
            }
            default -> rows.add(decimal("on_use.power", 0, 10, 0.1));
        }
        rows.add(integer("on_use.durability_cost", 0, 100));
        soundRows(rows, "on_use.sound");
        rows.add(pick("on_use.particle", EditorValues::particles, PickerScreen.Icons.NONE));
        rows.add(bool("on_use.show_tooltip", true));
        rows.add(listRow("on_use.only_items"));
        return rows;
    }

    /** The sounds of a hit, a critical hit, a kill and taking it in hand, and the particles while held. */
    private List<Row> fxRows() {
        List<Row> rows = new ArrayList<>();
        for (String sound : List.of("hit_sound", "crit_sound", "kill_sound", "equip_sound")) {
            rows.add(headingRow("fx." + sound));
            soundRows(rows, "fx." + sound);
        }
        rows.add(headingRow("fx.held_particle"));
        rows.add(pick("fx.held_particle.particle", EditorValues::particles, PickerScreen.Icons.NONE));
        rows.add(decimal("fx.held_particle.rate", 0, 8, 0.05));
        rows.add(decimal("fx.held_particle.spread", 0, 2, 0.05));
        return rows;
    }

    /** A sound, its volume and pitch, and a button that plays it as it is set. */
    private void soundRows(List<Row> rows, String at) {
        rows.add(pick(at + ".sound", EditorValues::sounds, PickerScreen.Icons.NONE));
        rows.add(decimal(at + ".volume", 0, 4, 0.1));
        rows.add(decimal(at + ".pitch", 0.5, 2, 0.05));
        rows.add(buttonsRow(List.of(new Action(Component.translatable("screen.jaams_weaponry_ex.sound.play"), b -> {
            ResourceLocation id = ResourceLocation.tryParse(DefinitionFiles.string(json(), at + ".sound"));
            net.minecraft.sounds.SoundEvent event = id == null ? null
                    : net.minecraftforge.registries.ForgeRegistries.SOUND_EVENTS.getValue(id);
            if (event != null) {
                minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(event,
                        (float) DefinitionFiles.number(json(), at + ".pitch", 1), (float) DefinitionFiles.number(json(), at + ".volume", 1)));
            }
        }))));
    }

    private boolean freeId(String value) {
        if (!DefinitionFiles.validId(value)) {
            return false;
        }
        return drafts.stream().noneMatch(draft -> draft != selected && draft.id().equals(value));
    }

    private Row colorRow() {
        String key = "properties.color";
        return textRow(key, () -> DefinitionFiles.string(json(), key), value -> {
            DefinitionFiles.set(json(), key, new JsonPrimitive(value));
            fileColorEdited(key);
        }, WeaponIcon::validColor, 20, colorTrail(key, false));
    }

    /**
     * A colour of the whole file changed in General: an older "every weapon" colour in Textures ("textures.weapons.*")
     * would hide it, so it goes; General is the one place for the colours of every weapon.
     */
    private void fileColorEdited(String path) {
        String leaf = path.equals("properties.color") ? "color" : path.equals("properties.handle_color") ? "handle_color" : null;
        if (leaf == null || !texturesPerWeapon()) {
            return;
        }
        DefinitionFiles.set(json(), "textures.weapons.*." + leaf, null);
        pruneTextures();
    }

    /**
     * Beside a colour field: the colour as it is now in a swatch; a click on it opens the colour picker (a square and a
     * hue bar as in a drawing program, the dyes, the last colours, and the shades of any item).
     */
    private TrailingWidget colorTrail(String path, boolean optional) {
        return (box, x, y, w, h) -> {
            Button open = addRenderableWidget(Button.builder(Component.empty(), b -> minecraft.setScreen(new ColorPickerScreen(this,
                    field(path), box.getValue(), optional, picked -> {
                        DefinitionFiles.set(json(), path, picked.isBlank() ? null : new JsonPrimitive(picked));
                        fileColorEdited(path);
                        pruneTextures();
                        changed();
                    }))).bounds(x, y, 18, 18).tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.color.open")))
                    .build());
            addRenderableOnly((graphics, mouseX, mouseY, partial) -> {
                Vanilla.entityBox(graphics, x, y, x + 18, y + 18);
                if (WeaponIcon.validColor(box.getValue())) {
                    graphics.fill(x + 2, y + 2, x + 16, y + 16, WeaponIcon.parseColor(box.getValue()));
                } else {
                    graphics.fill(x + 2, y + 2, x + 16, y + 16, 0xFF3A3A3A);
                    graphics.fill(x + 3, y + 8, x + 15, y + 10, 0xFFFF5555);
                }
                if (open.isHovered()) {
                    graphics.renderOutline(x, y, 18, 18, 0xFFFFFFFF);
                }
            });
        };
    }

    protected Row text(String path) {
        return textRow(path, () -> DefinitionFiles.string(json(), path),
                value -> DefinitionFiles.set(json(), path, value.isEmpty() ? null : new JsonPrimitive(value)), value -> true);
    }

    protected Row integer(String path, int min, int max) {
        return numberRow(path, min, max, 1, () -> DefinitionFiles.number(json(), path, defaultNumber(path)),
                value -> DefinitionFiles.set(json(), path, new JsonPrimitive((int) Math.round(value))));
    }

    protected Row decimal(String path, double min, double max, double step) {
        return numberRow(path, min, max, step, () -> DefinitionFiles.number(json(), path, defaultNumber(path)),
                value -> DefinitionFiles.set(json(), path, new JsonPrimitive(value)));
    }

    protected Row bool(String path, boolean fallback) {
        return toggleRow(path, () -> DefinitionFiles.bool(json(), path, fallback),
                value -> DefinitionFiles.set(json(), path, new JsonPrimitive(value)));
    }

    protected Row pick(String path, java.util.function.Supplier<List<String>> values, PickerScreen.Icons icons) {
        return pickRow(path, values, icons, () -> DefinitionFiles.string(json(), path),
                value -> DefinitionFiles.set(json(), path, value.isEmpty() ? null : new JsonPrimitive(value)));
    }

    /** A list of values typed as "a, b, c". */
    protected Row listRow(String path) {
        return textRow(path, () -> {
            JsonElement value = DefinitionFiles.get(json(), path);
            List<String> parts = new ArrayList<>();
            if (value != null && value.isJsonArray()) {
                value.getAsJsonArray().forEach(each -> parts.add(each.getAsString()));
            }
            return String.join(", ", parts);
        }, value -> {
            JsonArray array = new JsonArray();
            for (String part : value.split(",")) {
                if (!part.isBlank()) {
                    array.add(part.trim());
                }
            }
            DefinitionFiles.set(json(), path, array);
        }, value -> true);
    }

    private static double defaultNumber(String path) {
        return switch (path) {
            case "properties.durability" -> 1461;
            case "properties.speed" -> 8;
            case "properties.harvest_level" -> 3;
            case "properties.enchantability" -> 14;
            case "on_use.cooldown" -> 60;
            case "on_use.damage" -> 4;
            case "on_use.radius" -> 3;
            case "on_use.heal" -> 4;
            case "on_use.duration" -> 100;
            case "on_use.durability_cost" -> 1;
            case "fx.held_particle.rate" -> 0.15;
            case "fx.held_particle.spread" -> 0.25;
            default -> path.endsWith("chance") || path.endsWith(".power") || path.endsWith(".volume")
                    || path.endsWith(".pitch") ? 1 : 0;
        };
    }

    /** Whether the section shown is set per weapon (picked in the preview): Stats and Textures of a tier. */
    protected boolean perWeaponSection() {
        return (section == Section.STATS || section == Section.TEXTURES || section == Section.TEXT || section == Section.RECIPE)
                && texturesPerWeapon();
    }

    /** Whether the Textures section can be set per weapon (a tier) or only for the whole file (a single weapon). */
    protected boolean texturesPerWeapon() {
        return true;
    }

    /**
     * The handle colour of every weapon, then what the weapon picked in the preview (or every weapon) takes: its own
     * colours and textures in place of the default ones; then the materials' textures.
     */
    private List<Row> textureRows() {
        List<Row> rows = new ArrayList<>();
        targetHeading(rows, "textures");
        boolean perWeapon = texturesPerWeapon();
        String target = perWeapon ? weaponTarget : "*";
        boolean every = target.equals("*");
        String at = "textures.weapons." + target;
        // The weapon the options are for: the one picked, or the single weapon of a weapon file (null: every weapon).
        String weapon = every ? (perWeapon ? null : DefinitionFiles.string(json(), "weapon").trim()) : target;
        WeaponSpec spec = weapon == null ? null : WeaponSpec.byName(weapon);

        if (originalLook()) {
            // The base mod's own textures are used as they are: nothing of this section changes them.
            rows.add(infoRow(() -> Component.translatable("screen.jaams_weaponry_ex.textures.original_on"), 0xFFD060));
            rows.add(pick("properties.glint", () -> EditorValues.GLINTS, PickerScreen.Icons.NONE));
            return rows;
        }

        if (!every) {
            // One weapon of a tier: its own colours, in place of the file's (General).
            rows.add(optionalColorRow("textures.color", at + ".color"));
            if (hasHandle()) {
                rows.add(optionalColorRow("textures.handle_color", at + ".handle_color"));
            }
            if (epicFight()) {
                rows.add(optionalColorRow("textures.trail_color", at + ".trail_color"));
            }
            rows.add(triRow("weapon_stats.dyeable", "weapon_stats." + target + ".dyeable"));
        } else {
            // What every weapon of the file has: its glint, what glows, the trail of Epic Fight and dyeing.
            rows.add(pick("properties.glint", () -> EditorValues.GLINTS, PickerScreen.Icons.NONE));
            rows.add(pick("properties.emissive", () -> EditorValues.EMISSIVE, PickerScreen.Icons.NONE));
            if (epicFight()) {
                rows.add(optionalColorRow("properties.trail_color", "properties.trail_color"));
            }
            boolean dyeable = DefinitionFiles.bool(json(), "properties.dyeable", true);
            rows.add(toggleRow("properties.dyeable", () -> DefinitionFiles.bool(json(), "properties.dyeable", true), value -> {
                DefinitionFiles.set(json(), "properties.dyeable", new JsonPrimitive(value));
                minecraft.tell(this::rebuildWidgets);
            }));
            if (dyeable && hasHandle()) {
                rows.add(pick("properties.dye_layer", () -> EditorValues.DYE_LAYERS, PickerScreen.Icons.NONE));
            }
        }

        // Palettes: by shade in place of a plain colour, on the default textures.
        rows.add(headingRow("textures.palettes"));
        rows.add(paletteRow("properties.palette", every ? "properties.palette" : at + ".palette"));
        if (hasHandle()) {
            rows.add(paletteRow("properties.handle_palette", every ? "properties.handle_palette" : at + ".handle_palette"));
        }

        if (spec != null) {
            // What only makes sense for one weapon: its mask, and textures of one's own (drawn for its shape).
            maskRows(rows, spec.name(), at);
            rows.add(headingRow("textures.own"));
            boolean icon = !DefinitionFiles.string(json(), at + ".icon").isBlank();
            rows.add(texture("textures.icon", at + ".icon"));
            if (!icon) {
                rows.add(texture("textures.material", at + ".material"));
                if (!DefinitionFiles.string(json(), at + ".material").isBlank()) {
                    rows.add(triRow("textures.tint_material", at + ".tint_material"));
                }
                if (hasHandle()) {
                    rows.add(texture("textures.handle", at + ".handle"));
                    if (!DefinitionFiles.string(json(), at + ".handle").isBlank()) {
                        rows.add(triRow("textures.tint_handle", at + ".tint_handle"));
                    }
                }
            }
            if (WeaponIcon.hasHandheld(spec.name())) {
                boolean handheld = !DefinitionFiles.string(json(), at + ".handheld").isBlank();
                rows.add(texture("textures.handheld", at + ".handheld"));
                if (!handheld) {
                    rows.add(texture("textures.handheld_material", at + ".handheld_material"));
                    if (hasHandle()) {
                        rows.add(texture("textures.handheld_handle", at + ".handheld_handle"));
                    }
                }
            }
            rows.add(buttonsRow(List.of(new Action(Component.translatable("screen.jaams_weaponry_ex.textures.clear"), b -> {
                JsonElement weapons = DefinitionFiles.get(json(), "textures.weapons");
                if (weapons != null && weapons.isJsonObject()) {
                    weapons.getAsJsonObject().remove(target);
                    pruneTextures();
                    changed();
                    rebuildWidgets();
                }
            }), new Action(Component.translatable("screen.jaams_weaponry_ex.textures.folder"), b -> openTexturesFolder()))));
        } else if (perWeapon) {
            rows.add(infoRow(() -> Component.translatable("screen.jaams_weaponry_ex.textures.pick_hint"), 0x909090));
        }

        if (kind == Kind.TIER && every && !baseTier()) {
            rows.add(headingRow("textures.materials"));
            rows.add(texture("textures.heavy_material", "textures.heavy_material"));
            rows.add(texture("textures.double_material", "textures.double_material"));
        }
        return rows;
    }

    private Row headingRowText(Component text) {
        return headingRow(text, null);
    }

    /** A colour that can be left empty (then the default is used), with its swatch. */
    private Row optionalColorRow(String key, String path) {
        return pathed(path, optionalColorBody(key, path));
    }

    private Row optionalColorBody(String key, String path) {
        return textRow(key, () -> DefinitionFiles.string(json(), path), value -> {
            setOrRemove(path, value);
            fileColorEdited(path);
        }, WeaponIcon::validOptionalColor, 20, colorTrail(path, true));
    }

    /** A texture: typed ("custom:frost_katana", "mymod:item/frost") or picked from the textures there are. */
    private Row texture(String key, String path) {
        return pathed(path, textureBody(key, path));
    }

    private Row textureBody(String key, String path) {
        return pickRow(key, DefinitionEditorScreen::textureChoices, (graphics, value, x, y) -> WeaponIcon.texture(graphics, value, x, y),
                () -> DefinitionFiles.string(json(), path), value -> setOrRemove(path, value));
    }

    /** A palette: its colours typed ("#2A1240, #6B3FA0, ..."), its gradient, and a list of ready ones and of items. */
    private Row paletteRow(String key, String path) {
        return pathed(path, paletteBody(key, path));
    }

    private Row paletteBody(String key, String path) {
        java.util.function.Predicate<String> valid = text -> text.isBlank() || paletteOf(text) != null;
        return textRow(key, () -> {
            JsonElement value = DefinitionFiles.get(json(), path);
            List<String> parts = new ArrayList<>();
            if (value != null && value.isJsonArray()) {
                value.getAsJsonArray().forEach(each -> parts.add(each.getAsString()));
            }
            return String.join(", ", parts);
        }, value -> setPalette(path, paletteOf(value)), valid, 40, (box, x, y, w, h) -> {
            addRenderableOnly((graphics, mouseX, mouseY, partial) -> {
                Vanilla.entityBox(graphics, x, y, x + 18, y + 18);
                List<String> colors = paletteOf(box.getValue());
                if (colors != null) {
                    int[] argb = colors.stream().mapToInt(WeaponIcon::parseColor).toArray();
                    for (int px = 0; px < 14; px++) {
                        graphics.fill(x + 2 + px, y + 2, x + 3 + px, y + 16,
                                net.jaams.weaponry_ex.pack.TextureRecipe.gradient(argb, px / 13.0F));
                    }
                }
            });
            IconButton presets = IconButton.of("items", Component.translatable("screen.jaams_weaponry_ex.palette.presets"),
                    18, 18, b -> openPalettes(path));
            presets.setPosition(x + 20, y);
            addRenderableWidget(presets);
        });
    }

    /** The colours of a palette written at a path (empty when there is none). */
    private List<String> paletteAt(String path) {
        JsonElement value = DefinitionFiles.get(json(), path);
        List<String> out = new ArrayList<>();
        if (value != null && value.isJsonArray()) {
            value.getAsJsonArray().forEach(each -> {
                if (each.isJsonPrimitive() && !each.getAsString().isBlank()) {
                    out.add(each.getAsString());
                }
            });
        }
        return out.size() >= 2 ? out : List.of();
    }

    /** "#111, #888, #FFF" as colours (two to eight), or null. */
    @Nullable
    private static List<String> paletteOf(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        List<String> out = new ArrayList<>();
        for (String part : text.split("[,\\s]+")) {
            if (part.isBlank()) {
                continue;
            }
            if (!WeaponIcon.validColor(part)) {
                return null;
            }
            out.add(part.startsWith("#") || part.startsWith("0x") ? part.toUpperCase(Locale.ROOT).replace("0X", "#")
                    : "#" + part.toUpperCase(Locale.ROOT));
        }
        return out.size() >= 2 && out.size() <= 8 ? out : null;
    }

    private void setPalette(String path, @Nullable List<String> colors) {
        if (colors == null) {
            DefinitionFiles.set(json(), path, null);
        } else {
            JsonArray array = new JsonArray();
            colors.forEach(array::add);
            DefinitionFiles.set(json(), path, array);
        }
        pruneTextures();
    }

    /** The ready palettes, one taken from an item's texture, and "none". */
    private void openPalettes(String path) {
        List<ChoiceScreen.Choice> choices = new ArrayList<>();
        if (wizardPalette != null) {
            List<String> made = wizardPalette;
            choices.add(ChoiceScreen.Choice.of(Component.translatable("screen.jaams_weaponry_ex.palette.wizard"), null, () -> {
                setPalette(path, made);
                changed();
                rebuildWidgets();
            }).withColors(made.stream().mapToInt(WeaponIcon::parseColor).toArray()));
        }
        choices.add(ChoiceScreen.Choice.of(Component.translatable("screen.jaams_weaponry_ex.palette.from_item"),
                Component.translatable("screen.jaams_weaponry_ex.palette.from_item.detail"), () -> minecraft.setScreen(
                        new PickerScreen(this, Component.translatable("screen.jaams_weaponry_ex.palette.from_item"),
                                EditorValues.items(), PickerScreen.Icons.ITEMS, "", picked -> {
                                    ResourceLocation id = ResourceLocation.tryParse(picked);
                                    if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                                        List<String> colors = net.jaams.weaponry_ex.screen.ItemColor.palette(
                                                new ItemStack(BuiltInRegistries.ITEM.get(id)), 4);
                                        if (colors != null) {
                                            setPalette(path, colors);
                                            changed();
                                        }
                                    }
                                })))
                .withIcon(new ItemStack(net.minecraft.world.item.Items.AMETHYST_SHARD)));
        for (net.jaams.weaponry_ex.screen.data.Palettes.Preset preset : net.jaams.weaponry_ex.screen.data.Palettes.PRESETS) {
            choices.add(ChoiceScreen.Choice.of(Component.translatable("screen.jaams_weaponry_ex.palette." + preset.id()),
                    Component.literal(String.join(" ", preset.colors())), () -> {
                        setPalette(path, preset.colors());
                        changed();
                        rebuildWidgets();
                    }).withColors(preset.colors().stream().mapToInt(WeaponIcon::parseColor).toArray()));
        }
        choices.add(ChoiceScreen.Choice.of(Component.translatable("screen.jaams_weaponry_ex.palette.none"), null, () -> {
            setPalette(path, null);
            changed();
            rebuildWidgets();
        }));
        minecraft.setScreen(new ChoiceScreen(this, field(path.substring(path.lastIndexOf('.') + 1).equals("palette")
                ? "properties.palette" : "properties.handle_palette"), choices));
    }

    /** The mask of a weapon: whether it has one (inventory, in hand), "Edit mask..." and "Remove". */
    private void maskRows(List<Row> rows, String weapon, String at) {
        boolean icon = DefinitionFiles.get(json(), at + ".mask") != null;
        boolean hand = DefinitionFiles.get(json(), at + ".handheld_mask") != null;
        rows.add((x, y, w, h) -> {
            Rect[] cells = EditorLayout.split(new Rect(x, y, w, h), 4, -1, -1);
            Component label = Component.translatable(icon || hand ? "screen.jaams_weaponry_ex.mask.edit_own"
                    : "screen.jaams_weaponry_ex.mask.edit");
            button(label, b -> {
                WeaponSpec spec = WeaponSpec.byName(weapon);
                minecraft.setScreen(new MaskEditorScreen(this, spec == null ? Component.literal(weapon) : EditorValues.weaponName(spec),
                        weapon, look(weapon), (iconMask, handMask) -> {
                            DefinitionFiles.set(json(), at + ".mask", rows(iconMask));
                            DefinitionFiles.set(json(), at + ".handheld_mask", rows(handMask));
                            pruneTextures();
                            changed();
                        }));
            }, cells[0]).setTooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.mask.state",
                    Component.translatable(icon ? "screen.jaams_weaponry_ex.mask.own" : "screen.jaams_weaponry_ex.mask.default"),
                    Component.translatable(hand ? "screen.jaams_weaponry_ex.mask.own" : "screen.jaams_weaponry_ex.mask.default"))));
            Button remove = button(Component.translatable("screen.jaams_weaponry_ex.mask.remove"), b -> {
                DefinitionFiles.set(json(), at + ".mask", null);
                DefinitionFiles.set(json(), at + ".handheld_mask", null);
                pruneTextures();
                changed();
                rebuildWidgets();
            }, cells[1]);
            remove.active = icon || hand;
        });
    }

    @Nullable
    private static JsonArray rows(@Nullable List<String> mask) {
        if (mask == null) {
            return null;
        }
        JsonArray array = new JsonArray();
        mask.forEach(array::add);
        return array;
    }

    /** "Auto" (the default: tinted when the texture is the default one), on or off. */
    private Row triRow(String key, String path) {
        return pathed(path, (x, y, w, h) -> {
            JsonElement value = DefinitionFiles.get(json(), path);
            int now = value == null || !value.isJsonPrimitive() ? 0 : value.getAsBoolean() ? 1 : 2;
            addRenderableWidget(net.minecraft.client.gui.components.CycleButton.<Integer>builder(v -> Component.translatable(
                    "screen.jaams_weaponry_ex.tri." + v)).withValues(0, 1, 2).withInitialValue(now)
                    .create(x, y, w, h, field(key), (b, picked) -> {
                        DefinitionFiles.set(json(), path, picked == 0 ? null : new JsonPrimitive(picked == 1));
                        pruneTextures();
                        changed();
                    })).setTooltip(fieldHelp(key));
        });
    }

    private void setOrRemove(String path, String value) {
        DefinitionFiles.set(json(), path, value == null || value.isBlank() ? null : new JsonPrimitive(value.trim()));
        pruneTextures();
    }

    /** Entries of "textures.weapons" and "weapon_stats" left empty are taken out, so the file stays short. */
    private void pruneTextures() {
        pruneEmpty("textures.weapons");
        pruneEmpty("weapon_stats");
    }

    /** Every texture one can pick: the textures folder's, then every item texture of the game, mods and packs. */
    private static List<String> textureChoices() {
        long now = System.currentTimeMillis();
        if (now - choicesAt < 2000L) {
            return choices;
        }
        List<String> out = new ArrayList<>();
        for (String name : net.jaams.weaponry_ex.pack.CustomTextures.listCached().keySet()) {
            out.add(TextureSection.CUSTOM_PREFIX + name);
        }
        net.minecraft.client.Minecraft.getInstance().getResourceManager()
                .listResources("textures/item", location -> location.getPath().endsWith(".png")).keySet().stream()
                .map(location -> location.getNamespace() + ":" + location.getPath()
                        .substring("textures/".length(), location.getPath().length() - ".png".length()))
                .filter(id -> !id.startsWith(net.jaams.weaponry_ex.JaamsWeaponryExMod.MODID + ":item/preview"))
                .sorted().forEach(out::add);
        choices = out;
        choicesAt = now;
        return out;
    }

    private static List<String> choices = List.of();
    private static long choicesAt;

    private void openTexturesFolder() {
        try {
            java.nio.file.Files.createDirectories(net.jaams.weaponry_ex.pack.CustomTextures.folder());
            net.minecraft.Util.getPlatform().openFile(net.jaams.weaponry_ex.pack.CustomTextures.folder().toFile());
        } catch (java.io.IOException | RuntimeException e) {
            // Nothing to open.
        }
    }

    /** Every effect of a trigger (on_hit, on_crit, on_kill): on or off, its chance and what it does. */
    private List<Row> triggerRows(String t) {
        List<Row> rows = new ArrayList<>();
        effect(rows, t, "fire", r -> r.add(integer(t + ".fire.ticks", 0, 72000)));
        rows.add(headingRow("on_hit.status"));
        objectList(rows, t + ".status", "effect", () -> {
            JsonObject entry = new JsonObject();
            entry.addProperty("enabled", true);
            entry.addProperty("chance", 1.0);
            entry.addProperty("effect", "minecraft:poison");
            entry.addProperty("ticks", 100);
            entry.addProperty("amplifier", 0);
            entry.addProperty("show_tooltip", true);
            return entry;
        }, (list, at) -> {
            list.add(bool(at + ".enabled", false));
            list.add(pick(at + ".effect", EditorValues::effects, PickerScreen.Icons.NONE));
            list.add(integer(at + ".ticks", 0, 72000));
            list.add(integer(at + ".amplifier", 0, 255));
            list.add(decimal(at + ".chance", 0, 1, 0.05));
            if (t.equals("on_hit")) {
                list.add(bool(at + ".critical_only", false));
            }
        });
        effect(rows, t, "lightning", r -> {
        });
        effect(rows, t, "explosion", r -> {
            r.add(decimal(t + ".explosion.power", 0, 20, 0.5));
            r.add(bool(t + ".explosion.breaks_blocks", false));
        });
        effect(rows, t, "lifesteal", r -> r.add(decimal(t + ".lifesteal.amount", 0, 1000, 0.5)));
        effect(rows, t, "bonus_damage", r -> {
            r.add(decimal(t + ".bonus_damage.amount", 0, 1000, 0.5));
            r.add(pick(t + ".bonus_damage.mode", () -> EditorValues.BONUS_MODES, PickerScreen.Icons.NONE));
            r.add(listRow(t + ".bonus_damage.targets"));
        });
        effect(rows, t, "knockback", r -> r.add(decimal(t + ".knockback.power", 0, 10, 0.1)));
        effect(rows, t, "launch", r -> r.add(decimal(t + ".launch.power", 0, 10, 0.1)));
        effect(rows, t, "summon", r -> {
            r.add(pick(t + ".summon.entity", EditorValues::entities, PickerScreen.Icons.NONE));
            r.add(integer(t + ".summon.count", 1, 16));
            r.add(decimal(t + ".summon.spread", 0, 16, 0.5));
        });
        effect(rows, t, "chain", r -> {
            r.add(decimal(t + ".chain.amount", 0, 1000, 0.5));
            r.add(decimal(t + ".chain.radius", 0, 32, 0.5));
            r.add(integer(t + ".chain.max_targets", 1, 64));
            r.add(listRow(t + ".chain.targets"));
        });
        effect(rows, t, "spread", r -> {
            r.add(pick(t + ".spread.effect", EditorValues::effects, PickerScreen.Icons.NONE));
            r.add(integer(t + ".spread.ticks", 0, 72000));
            r.add(integer(t + ".spread.amplifier", 0, 255));
            r.add(decimal(t + ".spread.radius", 0, 32, 0.5));
            r.add(integer(t + ".spread.max_targets", 1, 64));
        });
        effect(rows, t, "particle", r -> {
            r.add(pick(t + ".particle.particle", EditorValues::particles, PickerScreen.Icons.NONE));
            r.add(integer(t + ".particle.count", 1, 256));
            r.add(decimal(t + ".particle.radius", 0, 8, 0.1));
        });
        return rows;
    }

    /** The heading of an effect, its switch, its chance, its own rows and whether its tooltip line shows. */
    private void effect(List<Row> rows, String t, String name, java.util.function.Consumer<List<Row>> own) {
        String at = t + "." + name;
        rows.add(headingRow("on_hit." + name));
        // Turning it on or off shows or hides its options: the form is laid out again after the click.
        rows.add(toggleRow(at + ".enabled", () -> DefinitionFiles.bool(json(), at + ".enabled", false), value -> {
            DefinitionFiles.set(json(), at + ".enabled", new JsonPrimitive(value));
            minecraft.tell(this::rebuildWidgets);
        }));
        if (!DefinitionFiles.bool(json(), at + ".enabled", false)) {
            return;
        }
        rows.add(decimal(at + ".chance", 0, 1, 0.05));
        if (t.equals("on_hit")) {
            // A critical hit is an option of a hit (the old "on_crit" files keep working).
            rows.add(bool(at + ".critical_only", false));
        }
        own.accept(rows);
        rows.add(bool(at + ".show_tooltip", false));
    }

    // --------------------------------------------------------------------------------------------
    // World: mobs that spawn with the weapons, loot tables
    // --------------------------------------------------------------------------------------------

    private List<Row> worldRows() {
        List<Row> rows = new ArrayList<>();
        rows.add(headingRow("spawn"));
        objectList(rows, "spawn", "spawn", () -> {
            JsonObject entry = new JsonObject();
            JsonArray entities = new JsonArray();
            entities.add("minecraft:zombie");
            entry.add("entities", entities);
            entry.addProperty("chance", 0.05);
            JsonArray weapons = new JsonArray();
            weapons.add("*");
            entry.add("weapons", weapons);
            entry.addProperty("drop_chance", 0.085);
            return entry;
        }, (list, at) -> {
            list.add(bool(at + ".enabled", true));
            list.add(listRow(at + ".entities"));
            list.add(decimal(at + ".chance", 0, 1, 0.01));
            list.add(listRow(at + ".weapons"));
            list.add(decimal(at + ".drop_chance", 0, 1, 0.005));
        });
        rows.add(headingRow("loot"));
        objectList(rows, "loot", "loot", () -> {
            JsonObject entry = new JsonObject();
            JsonArray tables = new JsonArray();
            tables.add("minecraft:chests/simple_dungeon");
            entry.add("tables", tables);
            entry.addProperty("chance", 0.1);
            JsonArray weapons = new JsonArray();
            weapons.add("*");
            entry.add("weapons", weapons);
            return entry;
        }, (list, at) -> {
            list.add(bool(at + ".enabled", true));
            list.add(listRow(at + ".tables"));
            list.add(decimal(at + ".chance", 0, 1, 0.01));
            list.add(listRow(at + ".weapons"));
            list.add(decimal(at + ".damage_min", 0, 1, 0.05));
            list.add(decimal(at + ".damage_max", 0, 1, 0.05));
        });
        return rows;
    }

    /** The names in each language, the tooltip lines and the tags. */
    private List<Row> textRows() {
        List<Row> rows = new ArrayList<>();
        targetHeading(rows, "names");
        if (texturesPerWeapon() && !weaponTarget.equals("*") && WeaponSpec.byName(weaponTarget) != null) {
            // The names of the weapon picked in the preview, in each language of the file (empty: the usual name).
            WeaponSpec spec = WeaponSpec.byName(weaponTarget);
            List<String> codes = new ArrayList<>(List.of("en_us"));
            for (String code : DefinitionFiles.object(json(), "translations").keySet()) {
                if (!codes.contains(code)) {
                    codes.add(code);
                }
            }
            String at = "name_overrides." + spec.registryName();
            for (String code : codes) {
                rows.add(textRow("lang:" + code, () -> DefinitionFiles.string(json(), at + "." + code), value -> {
                    DefinitionFiles.set(json(), at + "." + code, value.isBlank() ? null : new JsonPrimitive(value));
                    pruneEmpty("name_overrides");
                }, value -> true));
            }
            // And its own tooltip lines.
            tooltipRows(rows, spec.name());
            return rows;
        }
        if (texturesPerWeapon()) {
            rows.add(infoRow(() -> Component.translatable("screen.jaams_weaponry_ex.names.pick_hint"), 0x909090));
        }
        rows.add(headingRow("translations"));
        if (baseTier()) {
            rows.add(infoRow(() -> Component.translatable("screen.jaams_weaponry_ex.names.original"), 0x909090));
        }
        JsonObject translations = DefinitionFiles.object(json(), "translations");
        for (String code : new ArrayList<>(translations.keySet())) {
            rows.add(textRow("lang:" + code, () -> DefinitionFiles.string(json(), "translations." + code),
                    value -> DefinitionFiles.object(json(), "translations").addProperty(code, value), value -> true));
        }
        rows.add(languageAdder());
        tooltipRows(rows, null);
        return rows;
    }

    /** The language of the tooltip lines being edited ("" for the default lines). */
    private static String tooltipLanguage = "";

    /**
     * The tooltip lines: of every weapon (a weapon file: of its weapon), or of the weapon picked (after those of every
     * weapon, or in their place), in the default language or another one, with the colour they start in.
     */
    private void tooltipRows(List<Row> rows, @Nullable String weapon) {
        String base = weapon == null ? "tooltip" : "tooltip.weapons." + weapon;
        rows.add(headingRow(weapon == null ? Component.translatable("screen.jaams_weaponry_ex.tooltip.every")
                : Component.translatable("screen.jaams_weaponry_ex.tooltip.weapon", EditorValues.weaponName(WeaponSpec.byName(weapon))),
                Component.translatable("screen.jaams_weaponry_ex.tooltip.help")));
        // The languages offered: the default lines, those written, the names' languages and the game's.
        List<String> languages = new ArrayList<>();
        languages.add("");
        JsonElement written = DefinitionFiles.get(json(), base + ".translations");
        if (written != null && written.isJsonObject()) {
            languages.addAll(written.getAsJsonObject().keySet());
        }
        for (String code : DefinitionFiles.object(json(), "translations").keySet()) {
            if (!languages.contains(code)) {
                languages.add(code);
            }
        }
        String game = minecraft.options.languageCode;
        if (!game.equals("en_us") && !languages.contains(game)) {
            languages.add(game);
        }
        if (!languages.contains(tooltipLanguage)) {
            tooltipLanguage = "";
        }
        String language = tooltipLanguage;
        rows.add(buttonsRow(List.of(new Action(Component.translatable("screen.jaams_weaponry_ex.tooltip.language",
                language.isEmpty() ? Component.translatable("screen.jaams_weaponry_ex.tooltip.language.default")
                        : Component.literal(language)), b -> {
                            tooltipLanguage = languages.get((languages.indexOf(language) + 1) % languages.size());
                            rebuildWidgets();
                        }))));
        String at = language.isEmpty() ? base + ".lines" : base + ".translations." + language;
        int count = tooltipList(at, false).size();
        for (int i = 0; i < count; i++) {
            int index = i;
            rows.add(textRow("lang:" + (i + 1), () -> {
                JsonArray list = tooltipList(at, false);
                return list.size() > index && list.get(index).isJsonPrimitive() ? list.get(index).getAsString() : "";
            }, value -> {
                JsonArray list = tooltipList(at, true);
                if (list.size() > index) {
                    list.set(index, new JsonPrimitive(value));
                }
            }, value -> true));
        }
        rows.add(buttonsRow(List.of(new Action(Component.translatable("screen.jaams_weaponry_ex.line.add"), b -> {
            tooltipList(at, true).add("");
            changed();
            rebuildWidgets();
        }), new Action(Component.translatable("screen.jaams_weaponry_ex.line.remove"), b -> {
            JsonArray list = tooltipList(at, false);
            if (!list.isEmpty()) {
                list.remove(list.size() - 1);
                if (list.isEmpty() && !language.isEmpty()) {
                    // No lines of its own in that language: the default ones show there again.
                    JsonElement byLanguage = DefinitionFiles.get(json(), base + ".translations");
                    if (byLanguage != null && byLanguage.isJsonObject()) {
                        byLanguage.getAsJsonObject().remove(language);
                    }
                }
                changed();
                rebuildWidgets();
            }
        }))));
        if (!language.isEmpty() && count == 0) {
            rows.add(infoRow(() -> Component.translatable("screen.jaams_weaponry_ex.tooltip.language.none"), 0x909090));
        }
        if (weapon != null) {
            rows.add(bool(base + ".replace", false));
        } else {
            rows.add(optionalColorRow("tooltip.color", "tooltip.color"));
        }
        // The codes a line may use, each drawn as it looks.
        rows.add(infoRow(TOOLTIP_CODES, 0x909090));
        rows.add(infoRow(() -> Component.translatable("screen.jaams_weaponry_ex.tooltip.placeholders"), 0x707070));
    }

    /** "&a &b &c ... &l &o &n &m &r", each in its own colour or format. */
    private static final java.util.function.Supplier<Component> TOOLTIP_CODES = () -> {
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        for (ChatFormatting formatting : ChatFormatting.values()) {
            if (formatting == ChatFormatting.OBFUSCATED) {
                continue;
            }
            out.append(Component.literal("&" + formatting.getChar()).withStyle(formatting)).append(" ");
        }
        return out;
    };

    /** A list of tooltip lines at a path (made when {@code create}; an empty one otherwise when it is not there). */
    private JsonArray tooltipList(String path, boolean create) {
        JsonElement value = DefinitionFiles.get(json(), path);
        if (value != null && value.isJsonArray()) {
            return value.getAsJsonArray();
        }
        if (!create) {
            return new JsonArray();
        }
        JsonArray made = new JsonArray();
        DefinitionFiles.set(json(), path, made);
        return made;
    }

    /** The tooltip as the game will draw it (in the language being edited), under the weapon in the preview. */
    private int renderTooltipPreview(GuiGraphics graphics, WeaponSpec spec, int x, int y, int width, int bottom) {
        TierDefinition def = definition();
        if (def == null || bottom - y < 24) {
            return y;
        }
        graphics.fill(x, y - 3, x + width, y - 2, 0x30FFFFFF);
        label(graphics, Component.translatable("screen.jaams_weaponry_ex.tooltip.preview").withStyle(ChatFormatting.GOLD), x, y, width);
        y += 12;
        List<Component> lines = new ArrayList<>();
        lines.add(net.jaams.weaponry_ex.item.TierItemHooks.name(def, Component.literal(
                EditorValues.weaponName(spec).getString())));
        String language = tooltipLanguage.isEmpty() ? null : tooltipLanguage;
        lines.addAll(net.jaams.weaponry_ex.tooltip.TierTooltip.lines(def, spec.name(), language));
        List<net.minecraft.util.FormattedCharSequence> drawn = new ArrayList<>();
        for (Component line : lines) {
            drawn.addAll(font.split(line, Math.max(40, width - 8)));
        }
        int h = drawn.size() * 10 + 6;
        graphics.fill(x, y, x + width, y + h, 0xF0100010);
        graphics.renderOutline(x, y, width, h, 0x505000FF);
        for (int i = 0; i < drawn.size(); i++) {
            graphics.drawString(font, drawn.get(i), x + 4, y + 4 + i * 10, 0xFFFFFF, true);
        }
        return y + h + 4;
    }

    /** A language code typed and added ("pt_br"), with the display name as its first text. */
    private Row languageAdder() {
        return (x, y, w, h) -> {
            Rect[] cells = EditorLayout.split(new Rect(x, y, w, h), 4, -1, 60, 18);
            EditBox code = new EditBox(font, cells[0].x() + 1, cells[0].y() + 1, cells[0].w() - 2, h - 2,
                    Component.translatable("screen.jaams_weaponry_ex.language.code"));
            Vanilla.hint(code, Component.translatable("screen.jaams_weaponry_ex.language.code").withStyle(ChatFormatting.DARK_GRAY));
            code.setFilter(text -> text.matches("[a-z_]*"));
            code.setMaxLength(12);
            addRenderableWidget(code);
            button(Component.translatable("screen.jaams_weaponry_ex.language.add"), b -> {
                String value = code.getValue();
                if (value.matches("[a-z]{2,3}_[a-z]{2,3}")) {
                    DefinitionFiles.object(json(), "translations").addProperty(value, selected.name());
                    changed();
                    rebuildWidgets();
                }
            }, cells[1]);
            // Or picked from the game's languages.
            IconButton languages = IconButton.of("search", Component.translatable("screen.jaams_weaponry_ex.language.pick"),
                    18, 18, b -> openLanguages());
            languages.setPosition(cells[2].x(), cells[2].y());
            addRenderableWidget(languages);
        };
    }

    /** The game's languages: the one picked gets a name (the display name to start with). */
    private void openLanguages() {
        List<ChoiceScreen.Choice> choices = new ArrayList<>();
        JsonObject has = DefinitionFiles.object(json(), "translations");
        minecraft.getLanguageManager().getLanguages().forEach((code, info) -> {
            if (code.equals("en_us") || has.has(code)) {
                return;
            }
            choices.add(ChoiceScreen.Choice.of(info.toComponent(), Component.literal(code), () -> {
                DefinitionFiles.object(json(), "translations").addProperty(code, selected.name());
                changed();
                rebuildWidgets();
            }));
        });
        minecraft.setScreen(new ChoiceScreen(this, Component.translatable("screen.jaams_weaponry_ex.language.pick"), choices));
    }

    // --------------------------------------------------------------------------------------------
    // Rendering
    // --------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderFrame(graphics);
        renderList(graphics, mouseX, mouseY);
        slots.clear();
        recipeCells.clear();
        hoveredSlot = null;
        detailBox = Rect.EMPTY;
        if (!preview.isEmpty()) {
            Vanilla.box(graphics, preview.x(), preview.y(), preview.right(), preview.bottom());
            if (selected != null) {
                renderScrolledPreview(graphics, mouseX, mouseY);
            }
        }
        if (selected != null) {
            renderColumnHeading(graphics, layout.right(), Component.literal(selected.id()));
        }
        renderFooterStatus(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        int py = preview.contains(mouseX, mouseY) ? (int) previewY(mouseY) : -1000;
        if (fitChip.contains(mouseX, py)) {
            setTooltipForNextRenderPass(font.split(Component.translatable("screen.jaams_weaponry_ex.balance.fit.tooltip"), 220));
        } else if (metricChip.contains(mouseX, py) || groupChip.contains(mouseX, py)) {
            setTooltipForNextRenderPass(List.of(Component.translatable(metricChip.contains(mouseX, py)
                    ? "screen.jaams_weaponry_ex.balance.metric.tooltip" : "screen.jaams_weaponry_ex.balance.group.tooltip")
                    .getVisualOrderText()));
        } else if (recipeTooltip != null) {
            setTooltipForNextRenderPass(font.split(recipeTooltip, 200));
            recipeTooltip = null;
        } else if (detailBox.contains(mouseX, py) && selected != null) {
            setTooltipForNextRenderPass(List.of(Component.translatable(inHand ? "screen.jaams_weaponry_ex.view.inventory"
                    : "screen.jaams_weaponry_ex.view.hand").getVisualOrderText()));
        }
        if (hoveredSlot != null && selected != null) {
            List<Component> lines = perWeaponSection()
                    ? List.of(EditorValues.weaponName(WeaponSpec.byName(hoveredSlot)), Component.translatable(
                            hoveredSlot.equals(weaponTarget) ? "screen.jaams_weaponry_ex.slot.textures_all"
                                    : "screen.jaams_weaponry_ex.slot.textures").withStyle(ChatFormatting.GRAY))
                    : slotTooltip(hoveredSlot);
            setTooltipForNextRenderPass(lines.stream().map(Component::getVisualOrderText).toList());
        }
    }

    /** The preview scrolls when it is taller than its column, so nothing of it is ever cut off. */
    private final ScrollBar previewBar = new ScrollBar();
    private int previewContent;

    /** How far the preview is scrolled. */
    protected int previewScroll() {
        return previewBar.offset();
    }

    private void renderScrolledPreview(GuiGraphics graphics, int mouseX, int mouseY) {
        Rect view = preview.inset(6);
        previewBar.update(preview, previewContent + 12, preview.h());
        int scroll = previewBar.offset();
        int right = previewBar.scrolls() ? previewBar.contentRight(preview, 6) - 2 : view.right();
        // Laid out on a tall page (so the balance and the recipe are whole), drawn moved up by the scroll.
        Rect page = new Rect(view.x(), view.y(), right - view.x(), Math.max(view.h(), 560));
        graphics.enableScissor(preview.x() + 1, preview.y() + 1, preview.right() - 1, preview.bottom() - 1);
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, -scroll, 0.0F);
        boolean inside = preview.contains(mouseX, mouseY);
        int bottom = renderPreview(graphics, page, inside ? mouseX : -1000, inside ? mouseY + scroll : -1000);
        graphics.pose().popPose();
        graphics.disableScissor();
        previewContent = Math.max(0, bottom - view.y());
        previewBar.update(preview, previewContent + 12, preview.h());
        previewBar.render(graphics);
    }

    /** A point of the screen in the preview's own coordinates (scrolled). */
    private double previewY(double mouseY) {
        return mouseY + previewBar.offset();
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        int top = list.y();
        int bottom = list.bottom();
        int left = list.x();
        int right = list.right();
        Vanilla.scrolling(graphics, font, Component.translatable("screen.jaams_weaponry_ex.count." + kindKey(), shown.size()),
                left + 2, top - 11, right - left - 2, 0x808080, false);
        Vanilla.box(graphics, left, top, right, bottom);
        int visible = (bottom - top - 4) / ROW;
        listBar.update(list, shown.size() * ROW, visible * ROW);
        int first = listBar.offset() / ROW;
        int rowRight = listBar.contentRight(list, 1);
        for (int i = 0; i < visible && first + i < shown.size(); i++) {
            Draft draft = shown.get(first + i);
            int y = top + 2 + i * ROW;
            boolean over = list.contains(mouseX, mouseY) && mouseX < rowRight && mouseY >= y && mouseY < y + ROW;
            if (draft == selected) {
                graphics.fill(left + 1, y - 1, rowRight, y + ROW - 1, 0x8055FF55);
            } else if (over) {
                graphics.fill(left + 1, y - 1, rowRight, y + ROW - 1, 0x30FFFFFF);
            }
            // The colour of the tier, as a small square before its name.
            int color = WeaponIcon.parseColor(DefinitionFiles.string(draft.json, "properties.color"));
            graphics.fill(left + 3, y + 1, left + 10, y + 8, 0xFF000000);
            graphics.fill(left + 4, y + 2, left + 9, y + 7, color);
            boolean errors = draft.report(kind).count(TierIssue.Severity.ERROR) > 0;
            int marks = (draft.dirty ? 11 : 0) + (errors ? 11 : 0);
            int textColor = draft.savedId == null ? 0xFFFF55 : draft.origin == Origin.JAR ? 0xA0A0A0 : 0xE0E0E0;
            if (!DefinitionFiles.bool(draft.json, "enabled", true)) {
                textColor = 0x707070;
            }
            Vanilla.scrolling(graphics, font, draft.name(), left + 13, y + 1, rowRight - left - 15 - marks, textColor, false);
            int markX = rowRight - 11;
            if (draft.dirty) {
                graphics.blit(IconButton.texture("modified"), markX, y - 1, 10, 10, 0.0F, 0.0F, 16, 16, 16, 16);
                markX -= 11;
            }
            if (errors) {
                graphics.blit(IconButton.texture("error"), markX, y - 1, 10, 10, 0.0F, 0.0F, 16, 16, 16, 16);
            }
        }
        listBar.render(graphics);
        if (shown.isEmpty()) {
            Vanilla.centered(graphics, font, Component.translatable("screen.jaams_weaponry_ex.empty." + kindKey()), left + 4,
                    right - 4, top + 8, 0x808080, false);
        }
    }

    private void renderFooterStatus(GuiGraphics graphics) {
        if (selected == null || problemsButton == null) {
            return;
        }
        TierReport report = selected.report(kind);
        int errors = report.count(TierIssue.Severity.ERROR);
        int warnings = report.count(TierIssue.Severity.WARN);
        int skip = 0;
        problemsButton.visible = errors + warnings > 0 && footer != null && footer.status().w() >= 30;
        if (problemsButton.visible) {
            Component text = errors > 0 ? Component.translatable("screen.jaams_weaponry_ex.errors", errors)
                    .withStyle(ChatFormatting.RED) : Component.translatable("screen.jaams_weaponry_ex.warnings", warnings)
                    .withStyle(ChatFormatting.YELLOW);
            problemsButton.setMessage(text);
            problemsButton.setWidth(Math.min(footer.status().w(), font.width(text) + 16));
            skip = problemsButton.getWidth() + 2;
        }
        Component status;
        int color;
        if (selected.dirty || selected.savedId == null) {
            status = Component.translatable("screen.jaams_weaponry_ex.status.unsaved");
            color = 0xFFFF55;
        } else if (selected.canApply(kind)) {
            status = Component.translatable("screen.jaams_weaponry_ex.status.apply");
            color = 0xFFFF55;
        } else if (!selected.loaded(kind)) {
            status = Component.translatable("screen.jaams_weaponry_ex.status.new");
            color = 0xFFFF55;
        } else if (!selected.restart(kind).isEmpty()) {
            status = Component.translatable("screen.jaams_weaponry_ex.status.restart_for",
                    LiveApply.describe(selected.restart(kind)));
            color = 0xFFFF55;
        } else if (appliedRestart != null) {
            status = Component.translatable("screen.jaams_weaponry_ex.status.applied");
            color = 0x55FF55;
        } else if (selected.origin == Origin.JAR) {
            status = Component.translatable("screen.jaams_weaponry_ex.status.jar", selected.source);
            color = 0xA0A0A0;
        } else if (selected.origin == Origin.OVERRIDDEN) {
            status = Component.translatable("screen.jaams_weaponry_ex.status.overridden");
            color = 0xA0A0A0;
        } else {
            status = Component.translatable("screen.jaams_weaponry_ex.status.saved");
            color = 0xA0A0A0;
        }
        renderStatus(graphics, status, color, skip);
    }

    // --------------------------------------------------------------------------------------------
    // Preview helpers
    // --------------------------------------------------------------------------------------------

    protected int color() {
        return WeaponIcon.parseColor(DefinitionFiles.string(json(), "properties.color"));
    }

    /** A vanilla slot with a weapon in it, dimmed when {@code off}; it can be clicked. */
    protected void slot(GuiGraphics graphics, String weapon, int x, int y, boolean off, boolean lit, int mouseX, int mouseY) {
        Vanilla.entityBox(graphics, x, y, x + SLOT, y + SLOT);
        graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0xFF8B8B8B);
        drawWeapon(graphics, weapon, x + 1, y + 1, 1);
        if (off) {
            graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0xB0303030);
        }
        boolean over = mouseX >= x && mouseX < x + SLOT && mouseY >= y && mouseY < y + SLOT;
        // The weapon picked: a gold frame; the one under the mouse: a white one (hovering changes nothing else, so
        // nothing moves under the mouse).
        if (lit || perWeaponSection() && weapon.equals(weaponTarget)) {
            graphics.renderOutline(x - 1, y - 1, SLOT + 2, SLOT + 2, 0xFFFFD24A);
        }
        if (over) {
            graphics.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0x50FFFFFF);
            graphics.renderOutline(x, y, SLOT, SLOT, 0xFFFFFFFF);
            hoveredSlot = weapon;
        }
        slots.put(weapon, new Rect(x, y, SLOT, SLOT));
    }

    /** Lays out slots in rows within a width; returns their places. */
    protected static List<Rect> slotGrid(Rect area, int count) {
        int perRow = Math.max(1, (area.w() + 2) / (SLOT + 2));
        List<Rect> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.add(new Rect(area.x() + (i % perRow) * (SLOT + 2), area.y() + (i / perRow) * (SLOT + 2), SLOT, SLOT));
        }
        return out;
    }

    /** The weapon big (as many whole times 16 as fit), its name in its rarity's colour and its numbers beside it. */
    /** Whether the big view shows the weapon as it is held (else its inventory icon); a click on it switches. */
    private boolean inHand;
    private Rect detailBox = Rect.EMPTY;

    /**
     * The weapon big (as many whole times 16 as fit), its name in its rarity's colour and its numbers beside it. In
     * the hand: the real model turning, when the file is the one the game uses; else its in-hand textures.
     */
    protected int renderDetail(GuiGraphics graphics, WeaponSpec spec, Component name, int x, int y, int width, int maxHeight) {
        int scale = Mth.clamp(Math.min(maxHeight, width / 3) / 16, 1, 5);
        int box = 16 * scale + 8;
        detailBox = new Rect(x, y, box, box);
        Vanilla.entityBox(graphics, x, y, x + box, y + box);
        if (inHand) {
            if (!renderLoaded(graphics, spec, x + 1, y + 1, box - 2)
                    && !(originalLook() && WeaponIcon.originalHandheld(graphics, definition(), spec, x + 4, y + 4, 16 * scale))) {
                WeaponIcon.handheld(graphics, spec.name(), look(spec.name()), x + 4, y + 4, 16 * scale);
            }
        } else {
            drawWeapon(graphics, spec.name(), x + 4, y + 4, scale);
        }
        int tx = x + box + 8;
        int room = x + width - tx;
        Integer rarity = EditorValues.rarity(json()).color.getColor();
        String nameColor = DefinitionFiles.string(json(), "properties.name_color");
        int shownColor = WeaponIcon.validColor(nameColor) ? WeaponIcon.parseColor(nameColor) & 0xFFFFFF
                : rarity == null ? 0xFFFFFF : rarity;
        Component styledName = net.jaams.weaponry_ex.item.TierItemHooks.name(definition(), name);
        Vanilla.scrolling(graphics, font, styledName, tx, y + 2, room, shownColor, true);
        EditorValues.Stats stats = EditorValues.stats(json(), spec);
        int ly = y + 16;
        ly = fact(graphics, "attack_damage", EditorValues.number(stats.damage()), tx, ly, room);
        ly = fact(graphics, "attack_speed", EditorValues.number(stats.speed()), tx, ly, room);
        ly = fact(graphics, "durability", String.valueOf(stats.durability()), tx, ly, room);
        fact(graphics, "enchantability", String.valueOf(stats.enchantability()), tx, ly, room);
        return y + Math.max(box, 16 + 4 * 11);
    }

    /**
     * The registered item turning, as it is held (its real model, in-hand transforms and all), when what is saved is
     * what the game uses; false when it cannot be shown that way (a new or changed file).
     */
    private boolean renderLoaded(GuiGraphics graphics, WeaponSpec spec, int x, int y, int size) {
        if (selected == null || selected.dirty || selected.savedId == null || selected.canApply(kind)
                || !selected.loaded(kind)) {
            return false;
        }
        net.jaams.weaponry_ex.registry.TieredItems.TierEntry entry =
                net.jaams.weaponry_ex.registry.TieredItems.getTierEntries().get(selected.id());
        int index = entry == null ? -1 : entry.specs().indexOf(spec);
        if (index < 0 || !entry.weapons().get(index).isPresent()) {
            return false;
        }
        ItemStack stack = new ItemStack(entry.weapons().get(index).get());
        // The scissor is in screen coordinates: the preview is drawn scrolled.
        Vanilla.scissor(graphics, x, y, x + size, y + size);
        com.mojang.blaze3d.vertex.PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x + size / 2.0F, y + size / 2.0F, 150.0F);
        pose.scale(size * 0.9F, -size * 0.9F, size * 0.9F);
        float angle = (net.minecraft.Util.getMillis() % 8000L) / 8000.0F * 360.0F;
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(angle));
        com.mojang.blaze3d.platform.Lighting.setupForEntityInInventory();
        minecraft.getItemRenderer().renderStatic(stack, net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                0xF000F0, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, pose, graphics.bufferSource(),
                minecraft.level, 0);
        graphics.flush();
        com.mojang.blaze3d.platform.Lighting.setupFor3DItems();
        pose.popPose();
        graphics.disableScissor();
        Vanilla.endModel(graphics);
        return true;
    }

    /** Under the big view: the recipe in the Recipe section, else how the weapon compares with diamond and netherite. */
    protected int renderExtra(GuiGraphics graphics, WeaponSpec spec, int x, int y, int width, int bottom, int mouseX,
            int mouseY) {
        return section == Section.RECIPE ? renderRecipe(graphics, spec, x, y, width, bottom, mouseX, mouseY)
                : section == Section.TEXT ? renderTooltipPreview(graphics, spec, x, y, width, bottom)
                : renderBalance(graphics, spec, x, y, width, bottom, mouseX, mouseY);
    }

    /** What the balance compares, and with which tiers; each is a chip on its heading, a click steps it. */
    private static final List<String> METRICS = List.of("damage", "dps", "durability", "enchantability");
    private static int metric;
    private static int group;
    private Rect metricChip = Rect.EMPTY;
    private Rect groupChip = Rect.EMPTY;
    private Rect fitChip = Rect.EMPTY;
    @Nullable
    private String compareKey;
    private List<EditorValues.Compared> compared = List.of();
    /** What the fit chip works on: the weapon and the tiers shown, by the measure shown. */
    @Nullable
    private WeaponSpec fitSpec;
    private List<EditorValues.Compared> fitTiers = List.of();

    /**
     * The weapon beside the same weapon in other tiers, as bars sorted from the highest: the game's tiers (wood to
     * netherite), those of Jaam's Weaponry or the other tiers of this mod, read from their registered items. The
     * measure (damage per second, damage, durability, enchantability) and the group are chips on the heading.
     */
    private int renderBalance(GuiGraphics graphics, WeaponSpec spec, int x, int y, int width, int bottom, int mouseX,
            int mouseY) {
        metricChip = Rect.EMPTY;
        groupChip = Rect.EMPTY;
        fitChip = Rect.EMPTY;
        if (bottom - y < 30) {
            return y;
        }
        graphics.fill(x, y - 3, x + width, y - 2, 0x30FFFFFF);
        Component heading = Component.translatable("screen.jaams_weaponry_ex.balance");
        label(graphics, heading.copy().withStyle(ChatFormatting.GOLD), x, y, width);
        String measure = METRICS.get(metric % METRICS.size());
        String tiers = EditorValues.COMPARE_GROUPS.get(group % EditorValues.COMPARE_GROUPS.size());
        int headingRight = x + font.width(heading) + 8;
        groupChip = chip(graphics, Component.translatable("screen.jaams_weaponry_ex.balance.group." + tiers),
                x + width, y, mouseX, mouseY, headingRight);
        metricChip = chip(graphics, Component.translatable("screen.jaams_weaponry_ex.balance." + measure),
                groupChip.isEmpty() ? x + width : groupChip.x() - 4, y, mouseX, mouseY, headingRight);
        y += 13;

        EditorValues.Stats mine = EditorValues.stats(json(), spec);
        String compareKey = spec.name() + "|" + tiers + "|" + selected.id();
        if (!compareKey.equals(this.compareKey)) {
            // Reading every registered item is slow: done when the weapon or the group changes, not every frame.
            this.compareKey = compareKey;
            compared = EditorValues.compare(spec, tiers, kind == Kind.TIER ? selected.id() : null);
        }
        List<EditorValues.Compared> others = compared;
        fitSpec = spec;
        fitTiers = others;
        List<Bar> bars = new ArrayList<>();
        bars.add(new Bar(Component.translatable("screen.jaams_weaponry_ex.balance.this"), look(spec.name()).color(),
                value(mine, measure), true));
        for (EditorValues.Compared other : others) {
            bars.add(new Bar(other.name(), other.color(), value(other.stats(), measure), false));
        }
        bars.removeIf(bar -> Double.isNaN(bar.value()));
        if (bars.size() <= 1) {
            Vanilla.scrolling(graphics, font, Component.translatable(bars.isEmpty() ? "screen.jaams_weaponry_ex.balance.no_melee"
                    : "screen.jaams_weaponry_ex.balance.none"), x, y, width, 0x808080, false);
            return y + 11;
        }
        bars.sort((p, q) -> Double.compare(q.value(), p.value()));
        // As many rows as fit; the weapon edited is always among them.
        int fit = Math.max(1, (bottom - y) / 9);
        if (bars.size() > fit) {
            int own = 0;
            for (int i = 0; i < bars.size(); i++) {
                if (bars.get(i).own()) {
                    own = i;
                }
            }
            List<Bar> shown = new ArrayList<>(bars.subList(0, fit));
            if (own >= fit) {
                shown.set(fit - 1, bars.get(own));
            }
            bars = shown;
        }
        double max = bars.stream().mapToDouble(Bar::value).max().orElse(1);
        int labelW = Math.min(64, width / 3);
        int valueW = 30;
        int barW = Math.max(10, width - labelW - valueW - 4);
        for (Bar bar : bars) {
            int textColor = bar.own() ? 0xFFFFFF : 0x909090;
            Vanilla.scrolling(graphics, font, bar.name(), x, y, labelW - 4, textColor, false);
            int length = max <= 0 ? 0 : (int) Math.round(barW * bar.value() / max);
            graphics.fill(x + labelW, y + 1, x + labelW + barW, y + 6, 0xFF202020);
            graphics.fill(x + labelW, y + 1, x + labelW + length, y + 6, 0xFF000000 | bar.color());
            if (bar.own()) {
                graphics.renderOutline(x + labelW - 1, y, length + 2, 7, 0xFFFFFFFF);
            }
            graphics.drawString(font, EditorValues.number(Math.round(bar.value() * 10) / 10.0), x + labelW + barW + 4, y,
                    textColor, false);
            y += 9;
        }
        // "Fit to...": the tier's numbers put among these tiers.
        if (y + 12 <= bottom) {
            fitChip = chip(graphics, Component.translatable("screen.jaams_weaponry_ex.balance.fit"), x + width, y + 4,
                    mouseX, mouseY, x);
            y += 15;
        }
        return y + 2;
    }

    /**
     * Where to put the tier among the tiers shown: as one of them, between two next to each other (by the measure
     * shown), or a tenth past the strongest. The tier's damage bonus, durability and enchantability are worked out so
     * the weapon shown lands there (every weapon of the tier moves with it).
     */
    private void openFit() {
        if (fitSpec == null || fitTiers.isEmpty()) {
            return;
        }
        WeaponSpec spec = fitSpec;
        String measure = METRICS.get(metric % METRICS.size());
        List<EditorValues.Compared> sorted = new ArrayList<>(fitTiers);
        sorted.removeIf(each -> Double.isNaN(value(each.stats(), measure)));
        sorted.sort((p, q) -> Double.compare(value(p.stats(), measure), value(q.stats(), measure)));
        List<ChoiceScreen.Choice> choices = new ArrayList<>();
        // Between any two of them (picked one after the other), at a quarter, the middle or three quarters.
        if (sorted.size() >= 2) {
            choices.add(ChoiceScreen.Choice.of(Component.translatable("screen.jaams_weaponry_ex.fit.pick_two"),
                    Component.translatable("screen.jaams_weaponry_ex.fit.pick_two.detail"), () -> minecraft.tell(
                            () -> pickLow(spec, sorted))));
        }
        for (int i = 0; i + 1 < sorted.size(); i++) {
            EditorValues.Compared low = sorted.get(i);
            EditorValues.Compared high = sorted.get(i + 1);
            choices.add(fitChoice(Component.translatable("screen.jaams_weaponry_ex.fit.between", low.name(), high.name()),
                    EditorValues.between(low.stats(), high.stats(), 0.5), spec).withColors(low.color(), high.color()));
        }
        for (EditorValues.Compared each : sorted) {
            choices.add(fitChoice(Component.translatable("screen.jaams_weaponry_ex.fit.same", each.name()), each.stats(), spec)
                    .withColors(each.color()));
        }
        if (!sorted.isEmpty()) {
            EditorValues.Compared top = sorted.get(sorted.size() - 1);
            EditorValues.Stats past = new EditorValues.Stats(top.stats().damage() * 1.1, top.stats().speed(),
                    (int) Math.round(top.stats().durability() * 1.1), top.stats().enchantability() + 2);
            choices.add(fitChoice(Component.translatable("screen.jaams_weaponry_ex.fit.above", top.name()), past, spec)
                    .withColors(top.color(), 0xFFFFFFFF));
        }
        minecraft.setScreen(new ChoiceScreen(this, Component.translatable("screen.jaams_weaponry_ex.fit.title",
                EditorValues.weaponName(spec)), choices));
    }

    /** The weaker of the two tiers to put the tier between. */
    private void pickLow(WeaponSpec spec, List<EditorValues.Compared> sorted) {
        List<ChoiceScreen.Choice> choices = new ArrayList<>();
        for (int i = 0; i + 1 < sorted.size(); i++) {
            EditorValues.Compared low = sorted.get(i);
            int index = i;
            choices.add(ChoiceScreen.Choice.of(low.name(), null, () -> minecraft.tell(
                    () -> pickHigh(spec, sorted, index))).withColors(low.color()));
        }
        minecraft.setScreen(new ChoiceScreen(this, Component.translatable("screen.jaams_weaponry_ex.fit.low"), choices));
    }

    /** The stronger one, then where between them. */
    private void pickHigh(WeaponSpec spec, List<EditorValues.Compared> sorted, int lowIndex) {
        EditorValues.Compared low = sorted.get(lowIndex);
        List<ChoiceScreen.Choice> choices = new ArrayList<>();
        for (int i = lowIndex + 1; i < sorted.size(); i++) {
            EditorValues.Compared high = sorted.get(i);
            choices.add(ChoiceScreen.Choice.of(high.name(), null, () -> minecraft.tell(() -> {
                List<ChoiceScreen.Choice> where = new ArrayList<>();
                for (int percent : new int[] { 25, 50, 75 }) {
                    where.add(fitChoice(Component.translatable("screen.jaams_weaponry_ex.fit.at", percent, low.name(), high.name()),
                            EditorValues.between(low.stats(), high.stats(), percent / 100.0), spec)
                            .withColors(low.color(), high.color()));
                }
                minecraft.setScreen(new ChoiceScreen(this, Component.translatable("screen.jaams_weaponry_ex.fit.where",
                        low.name(), high.name()), where));
            })).withColors(high.color()));
        }
        minecraft.setScreen(new ChoiceScreen(this, Component.translatable("screen.jaams_weaponry_ex.fit.high", low.name()), choices));
    }

    private ChoiceScreen.Choice fitChoice(Component label, EditorValues.Stats target, WeaponSpec spec) {
        EditorValues.TierNumbers numbers = EditorValues.fitTo(target, spec);
        Component detail = Component.translatable("screen.jaams_weaponry_ex.fit.detail",
                Double.isNaN(numbers.damageBonus()) ? "-" : EditorValues.number(numbers.damageBonus()),
                numbers.durability(), numbers.enchantability());
        return ChoiceScreen.Choice.of(label, detail, () -> {
            if (!Double.isNaN(numbers.damageBonus())) {
                DefinitionFiles.set(json(), "properties.attack_damage_bonus", new JsonPrimitive(numbers.damageBonus()));
            }
            DefinitionFiles.set(json(), "properties.durability", new JsonPrimitive(numbers.durability()));
            DefinitionFiles.set(json(), "properties.enchantability", new JsonPrimitive(numbers.enchantability()));
            changed();
            rebuildWidgets();
        });
    }

    /** One bar of the balance: the tier's name, its colour, its value; {@code own} for the weapon edited. */
    private record Bar(Component name, int color, double value, boolean own) {
    }

    private static double value(EditorValues.Stats stats, String measure) {
        return switch (measure) {
            case "damage" -> stats.damage();
            case "durability" -> stats.durability();
            case "enchantability" -> stats.enchantability();
            default -> EditorValues.dps(stats);
        };
    }

    /** A small clickable plate ending at {@code right}; empty when it would reach past {@code leftmost}. */
    private Rect chip(GuiGraphics graphics, Component text, int right, int y, int mouseX, int mouseY, int leftmost) {
        int w = font.width(text) + 8;
        Rect rect = new Rect(right - w, y - 3, w, 13);
        if (rect.x() < leftmost) {
            return Rect.EMPTY;
        }
        Vanilla.plate(graphics, rect.x(), rect.y(), rect.right(), rect.bottom());
        boolean over = rect.contains(mouseX, mouseY);
        graphics.drawString(font, text, rect.x() + 4, y, over ? 0xFFFFA0 : 0xE0E0E0, true);
        if (over) {
            graphics.renderOutline(rect.x(), rect.y(), rect.w(), rect.h(), 0xFFFFFFFF);
        }
        return rect;
    }

    /** The recipe made for the weapon (crafting or smithing), with the real items; the result in the tier's look. */
    @Nullable
    private String recipeKey;
    private long recipeAt;
    @Nullable
    private JsonObject recipeShown;

    /** A slot of the recipe in the preview: a click changes it (the weapon gets a recipe of its own then). */
    private record RecipeCell(Rect rect, WeaponSpec spec, String slot) {
    }

    private final List<RecipeCell> recipeCells = new ArrayList<>();

    private int renderRecipe(GuiGraphics graphics, WeaponSpec spec, int x, int y, int width, int bottom, int mouseX, int mouseY) {
        TierDefinition def = definition();
        if (def == null || bottom - y < 30) {
            return y;
        }
        graphics.fill(x, y - 3, x + width, y - 2, 0x30FFFFFF);
        String at = "weapon_recipes." + spec.name();
        String ownType = ownRecipeType(spec);
        if (ownType != null) {
            // The weapon's own recipe: drawn from the file as it is written (the material tokens with their marks).
            if (ownType.equals("none")) {
                label(graphics, Component.translatable("screen.jaams_weaponry_ex.recipe.own_none").withStyle(ChatFormatting.GRAY),
                        x, y, width);
                return y + 12;
            }
            boolean smithing = ownType.equals("smithing");
            label(graphics, Component.translatable("screen.jaams_weaponry_ex.recipe.own_title", EditorValues.weaponName(spec),
                    Component.translatable(smithing ? "screen.jaams_weaponry_ex.recipe.smithing"
                            : "screen.jaams_weaponry_ex.recipe.crafting")).withStyle(ChatFormatting.GOLD), x, y, width);
            y += 11;
            label(graphics, Component.translatable("screen.jaams_weaponry_ex.recipe.own_note").withStyle(ChatFormatting.YELLOW),
                    x, y, width);
            y += 11;
            label(graphics, Component.translatable("screen.jaams_weaponry_ex.recipe.click").withStyle(ChatFormatting.DARK_GRAY),
                    x, y, width);
            y += 12;
            if (smithing) {
                String[] slots = { "template", "base", "addition" };
                for (int i = 0; i < 3; i++) {
                    String value = DefinitionFiles.string(json(), at + "." + slots[i]);
                    valueSlot(graphics, value, spec, slots[i], x + i * 18, y, mouseX, mouseY);
                }
                resultSlot(graphics, spec, x + 3 * 18 + 6, y + 9 - 9, 1);
                return y + 18 + 4;
            }
            for (int i = 0; i < 9; i++) {
                valueSlot(graphics, gridCell(at, i), spec, String.valueOf(i), x + (i % 3) * 18, y + (i / 3) * 18, mouseX, mouseY);
            }
            int count = (int) DefinitionFiles.number(json(), at + ".count", 1);
            resultSlot(graphics, spec, x + 3 * 18 + 6, y + 18, count);
            return y + 3 * 18 + 4;
        }

        // The recipe the weapon has now: the one the file's recipe type makes, or the original mod's own.
        JsonObject recipe = shownRecipe(def, spec);
        if (recipe == null) {
            label(graphics, Component.translatable("screen.jaams_weaponry_ex.recipe.none").withStyle(ChatFormatting.GRAY), x, y, width);
            y += 11;
            label(graphics, Component.translatable("screen.jaams_weaponry_ex.recipe.click_new").withStyle(ChatFormatting.DARK_GRAY),
                    x, y, width);
            y += 12;
            for (int i = 0; i < 9; i++) {
                valueSlot(graphics, "", spec, String.valueOf(i), x + (i % 3) * 18, y + (i / 3) * 18, mouseX, mouseY);
            }
            resultSlot(graphics, spec, x + 3 * 18 + 6, y + 18, 1);
            return y + 3 * 18 + 4;
        }
        String type = DefinitionFiles.string(recipe, "type");
        boolean smithing = type.contains("smithing");
        label(graphics, Component.translatable(smithing ? "screen.jaams_weaponry_ex.recipe.smithing"
                : "screen.jaams_weaponry_ex.recipe.crafting").withStyle(ChatFormatting.GOLD), x, y, width);
        y += 11;
        if (recipeFromWorld) {
            label(graphics, Component.translatable("screen.jaams_weaponry_ex.recipe.from_world").withStyle(ChatFormatting.AQUA),
                    x, y, width);
            y += 11;
        }
        if (!smithing && "smithing".equals(DefinitionFiles.string(json(), "recipe.recipe_type").trim())) {
            // Asked for an upgrade, but what it needs is missing: it is made at a table (as the game will).
            label(graphics, Component.translatable("screen.jaams_weaponry_ex.recipe.smithing_fallback").withStyle(ChatFormatting.YELLOW),
                    x, y, width);
            y += 11;
        }
        if (smithing && recipe.has("smithing_table")) {
            label(graphics, Component.translatable("screen.jaams_weaponry_ex.recipe.table",
                    DefinitionFiles.string(recipe, "smithing_table")).withStyle(ChatFormatting.GRAY), x, y, width);
            y += 11;
        }
        label(graphics, Component.translatable("screen.jaams_weaponry_ex.recipe.click_own").withStyle(ChatFormatting.DARK_GRAY),
                x, y, width);
        y += 12;
        if (smithing) {
            String[] slots = { "template", "base", "addition" };
            for (int i = 0; i < 3; i++) {
                ingredientSlot(graphics, recipe.get(slots[i]), spec, slots[i], x + i * 18, y, mouseX, mouseY);
            }
            resultSlot(graphics, spec, x + 3 * 18 + 6, y, 1);
            return y + 18 + 4;
        }
        List<JsonElement> inputs = craftingCells(recipe);
        for (int i = 0; i < 9; i++) {
            ingredientSlot(graphics, inputs.get(i), spec, String.valueOf(i), x + (i % 3) * 18, y + (i / 3) * 18, mouseX, mouseY);
        }
        int count = recipe.has("result") && recipe.get("result").isJsonObject()
                ? (int) DefinitionFiles.number(recipe.getAsJsonObject("result"), "count", 1) : 1;
        resultSlot(graphics, spec, x + 3 * 18 + 6, y + 18, count);
        return y + 3 * 18 + 4;
    }

    /**
     * The recipe a weapon has now, as the game will have it: the one this mod makes for it from the file's recipe type,
     * or, for a tier of the original mod whose recipes are that mod's own (recipe type "none"), that mod's recipe file.
     * Worked out again when the file changes, at most a few times a second while typing.
     */
    @Nullable
    private JsonObject shownRecipe(TierDefinition def, WeaponSpec spec) {
        String key = selected.revision + "|" + System.identityHashCode(selected) + "|" + spec.name();
        String same = System.identityHashCode(selected) + "|" + spec.name();
        long now = net.minecraft.Util.getMillis();
        boolean stale = recipeKey != null && recipeKey.endsWith("|" + same) && now - recipeAt < RECHECK_MS;
        if (!key.equals(recipeKey) && !stale) {
            recipeKey = key;
            recipeAt = now;
            TierDefinition source = def;
            if (kind == Kind.ITEM) {
                // A single weapon file is pinned to its weapon (no materials), as the loader does.
                source = DefinitionFiles.GSON.fromJson(json(), TierDefinition.class);
                WeaponSpec pinned = WeaponSpec.byName(DefinitionFiles.string(json(), "weapon").trim());
                if (pinned != null) {
                    source.pinWeapon(pinned);
                }
            }
            // In a world, with nothing unsaved: the recipe the world really has (a datapack or KubeJS may have
            // changed it). Otherwise the one made from the file as it is being edited.
            JsonObject made = !selected.dirty ? worldRecipe(def, spec) : null;
            recipeFromWorld = made != null;
            if (made == null) {
                made = net.jaams.weaponry_ex.pack.RecipeFactory.preview(source, spec.name());
            }
            if (made == null && def.base_mod) {
                made = originalRecipe(def, spec);
            }
            recipeShown = made;
        }
        return recipeShown;
    }

    /** Whether the recipe shown is the world's own. */
    private boolean recipeFromWorld;

    /**
     * The recipe the world being played has for the weapon, written as a recipe file (shaped, shapeless or smithing),
     * or null outside a world or when it has none.
     */
    @Nullable
    private JsonObject worldRecipe(TierDefinition def, WeaponSpec spec) {
        net.minecraft.client.multiplayer.ClientLevel level = minecraft.level;
        if (level == null) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(net.jaams.weaponry_ex.registry.TieredItems.itemId(def, spec.registryName()));
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return null;
        }
        net.minecraft.world.item.Item item = BuiltInRegistries.ITEM.get(id);
        net.minecraft.world.item.crafting.Recipe<?> found = null;
        for (net.minecraft.world.item.crafting.Recipe<?> recipe : level.getRecipeManager().getRecipes()) {
            ItemStack result;
            try {
                result = recipe.getResultItem(level.registryAccess());
            } catch (RuntimeException e) {
                continue;
            }
            if (!result.isEmpty() && result.getItem() == item) {
                // A crafting recipe first (what a player makes it with), else a smithing one.
                if (found == null || found instanceof net.minecraft.world.item.crafting.SmithingRecipe
                        && !(recipe instanceof net.minecraft.world.item.crafting.SmithingRecipe)) {
                    found = recipe;
                }
            }
        }
        return found == null ? null : recipeJson(found, level.registryAccess());
    }

    /** A recipe of the world written as a recipe file, for the preview. */
    @Nullable
    private static JsonObject recipeJson(net.minecraft.world.item.crafting.Recipe<?> recipe,
            net.minecraft.core.RegistryAccess access) {
        JsonObject json = new JsonObject();
        JsonObject result = new JsonObject();
        ItemStack stack = recipe.getResultItem(access);
        result.addProperty("item", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        if (stack.getCount() > 1) {
            result.addProperty("count", stack.getCount());
        }
        json.add("result", result);
        if (recipe instanceof net.minecraft.world.item.crafting.ShapedRecipe shaped) {
            json.addProperty("type", "minecraft:crafting_shaped");
            JsonArray pattern = new JsonArray();
            JsonObject key = new JsonObject();
            List<net.minecraft.world.item.crafting.Ingredient> ingredients = shaped.getIngredients();
            char next = 'a';
            for (int row = 0; row < shaped.getHeight(); row++) {
                StringBuilder line = new StringBuilder();
                for (int column = 0; column < shaped.getWidth(); column++) {
                    net.minecraft.world.item.crafting.Ingredient ingredient = ingredients.get(row * shaped.getWidth() + column);
                    if (ingredient.isEmpty()) {
                        line.append(' ');
                    } else {
                        key.add(String.valueOf(next), ingredient.toJson());
                        line.append(next++);
                    }
                }
                pattern.add(line.toString());
            }
            json.add("pattern", pattern);
            json.add("key", key);
            return json;
        }
        if (recipe instanceof net.minecraft.world.item.crafting.SmithingRecipe) {
            // Its three slots (the game keeps them in this order: template, base, addition).
            json.addProperty("type", "minecraft:smithing_transform");
            String[] slots = { "template", "base", "addition" };
            int index = 0;
            for (java.lang.reflect.Field field : recipe.getClass().getDeclaredFields()) {
                if (index < 3 && field.getType() == net.minecraft.world.item.crafting.Ingredient.class) {
                    try {
                        field.setAccessible(true);
                        json.add(slots[index++], ((net.minecraft.world.item.crafting.Ingredient) field.get(recipe)).toJson());
                    } catch (ReflectiveOperationException | RuntimeException e) {
                        return null;
                    }
                }
            }
            return index == 3 ? json : null;
        }
        // Shapeless (or another crafting recipe that lists its ingredients).
        List<net.minecraft.world.item.crafting.Ingredient> ingredients = recipe.getIngredients();
        if (ingredients.isEmpty()) {
            return null;
        }
        json.addProperty("type", "minecraft:crafting_shapeless");
        JsonArray list = new JsonArray();
        for (net.minecraft.world.item.crafting.Ingredient ingredient : ingredients) {
            list.add(ingredient.toJson());
        }
        json.add("ingredients", list);
        return json;
    }

    /** The original mod's recipe file of one of its weapons ("<name>_recipe.json", else its "_alt"), or null. */
    @Nullable
    private static JsonObject originalRecipe(TierDefinition def, WeaponSpec spec) {
        String namespace = def.baseNamespace();
        String name = def.baseName(spec.registryName());
        String cacheKey = namespace + ":" + name;
        if (ORIGINAL_RECIPES.containsKey(cacheKey)) {
            return ORIGINAL_RECIPES.get(cacheKey);
        }
        JsonObject found = null;
        try {
            var info = net.minecraftforge.fml.ModList.get().getModFileById(namespace);
            if (info != null) {
                for (String file : List.of(name + "_recipe.json", name + "_recipe_alt.json")) {
                    java.nio.file.Path path = info.getFile().findResource("data", namespace, "recipes", file);
                    if (path != null && java.nio.file.Files.isRegularFile(path)) {
                        String text = java.nio.file.Files.readString(path, java.nio.charset.StandardCharsets.UTF_8);
                        found = DefinitionFiles.parse(text.startsWith("\uFEFF") ? text.substring(1) : text);
                        if (found != null) {
                            break;
                        }
                    }
                }
            }
        } catch (Exception e) {
            net.jaams.weaponry_ex.JaamsWeaponryExMod.LOGGER.debug("Could not read the recipe of {}", cacheKey, e);
        }
        ORIGINAL_RECIPES.put(cacheKey, found);
        return found;
    }

    private static final Map<String, JsonObject> ORIGINAL_RECIPES = new java.util.HashMap<>();

    /** The nine cells of a crafting recipe (shaped: as its pattern lays them out; shapeless: in order). */
    private static List<JsonElement> craftingCells(JsonObject recipe) {
        List<JsonElement> cells = new ArrayList<>(java.util.Collections.nCopies(9, (JsonElement) null));
        if (recipe.has("ingredients") && recipe.get("ingredients").isJsonArray()) {
            JsonArray ingredients = recipe.getAsJsonArray("ingredients");
            for (int i = 0; i < ingredients.size() && i < 9; i++) {
                cells.set(i, ingredients.get(i));
            }
            return cells;
        }
        JsonArray pattern = recipe.has("pattern") && recipe.get("pattern").isJsonArray() ? recipe.getAsJsonArray("pattern") : null;
        JsonObject keys = recipe.has("key") && recipe.get("key").isJsonObject() ? recipe.getAsJsonObject("key") : null;
        for (int row = 0; row < 3; row++) {
            String line = pattern != null && row < pattern.size() ? pattern.get(row).getAsString() : "";
            for (int column = 0; column < 3; column++) {
                char symbol = column < line.length() ? line.charAt(column) : ' ';
                cells.set(row * 3 + column, symbol == ' ' || keys == null ? null : keys.get(String.valueOf(symbol)));
            }
        }
        return cells;
    }

    /** The type of the weapon's own recipe ("shaped", "shapeless", "smithing", "none"), or null when it has none. */
    @Nullable
    private String ownRecipeType(WeaponSpec spec) {
        String at = "weapon_recipes." + spec.name();
        JsonElement own = DefinitionFiles.get(json(), at);
        if (own == null || !own.isJsonObject()) {
            return null;
        }
        String type = DefinitionFiles.string(json(), at + ".type").trim();
        return OWN_TYPES.contains(type) && !type.equals("default") ? type : "shaped";
    }

    /** The result: the weapon in its look, and how many when more than one. */
    private void resultSlot(GuiGraphics graphics, WeaponSpec spec, int x, int y, int count) {
        graphics.drawString(font, "\u2192", x, y + 5, 0xC0C0C0, false);
        int rx = x + 12;
        Vanilla.entityBox(graphics, rx, y, rx + 18, y + 18);
        graphics.fill(rx + 1, y + 1, rx + 17, y + 17, 0xFF8B8B8B);
        drawWeapon(graphics, spec.name(), rx + 1, y + 1, 1);
        if (count > 1) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200);
            String text = String.valueOf(count);
            graphics.drawString(font, text, rx + 18 - font.width(text), y + 10, 0xFFFFFF, true);
            graphics.pose().popPose();
        }
    }

    /** A slot of the weapon's own recipe, as written in the file. */
    private void valueSlot(GuiGraphics graphics, String value, WeaponSpec spec, String slot, int x, int y, int mouseX, int mouseY) {
        Vanilla.entityBox(graphics, x, y, x + 18, y + 18);
        graphics.fill(x + 1, y + 1, x + 17, y + 17, 0xFF8B8B8B);
        drawValue(graphics, value, x + 1, y + 1);
        recipeCells.add(new RecipeCell(new Rect(x, y, 18, 18), spec, slot));
        if (mouseX >= x && mouseX < x + 18 && mouseY >= y && mouseY < y + 18) {
            graphics.fill(x + 1, y + 1, x + 17, y + 17, 0x80FFFFFF);
            recipeTooltip = valueName(value).copy().append(Component.literal("\n")).append(Component.translatable(
                    "screen.jaams_weaponry_ex.recipe.cell.tooltip").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** An ingredient as the recipe has it ({"item"}, {"tag"} or a list of them). */
    private void ingredientSlot(GuiGraphics graphics, @Nullable JsonElement ingredient, WeaponSpec spec, String slot, int x, int y,
            int mouseX, int mouseY) {
        valueSlot(graphics, valueOf(ingredient), spec, slot, x, y, mouseX, mouseY);
    }

    /** An ingredient written as a cell is: "a:item", "#a:tag", or "" (a list: its first entry). */
    private static String valueOf(@Nullable JsonElement ingredient) {
        if (ingredient == null || ingredient.isJsonNull()) {
            return "";
        }
        if (ingredient.isJsonArray()) {
            return ingredient.getAsJsonArray().isEmpty() ? "" : valueOf(ingredient.getAsJsonArray().get(0));
        }
        if (!ingredient.isJsonObject()) {
            return "";
        }
        JsonObject object = ingredient.getAsJsonObject();
        if (object.has("item")) {
            return object.get("item").getAsString();
        }
        return object.has("tag") ? "#" + object.get("tag").getAsString() : "";
    }

    /** The name of what a cell holds, for its tooltip. */
    private Component valueName(String value) {
        if (value == null || value.isBlank()) {
            return Component.translatable("screen.jaams_weaponry_ex.recipe.cell.empty").withStyle(ChatFormatting.GRAY);
        }
        if (value.startsWith("@")) {
            return Component.translatable("screen.jaams_weaponry_ex.token." + value.substring(1));
        }
        if (value.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(value.substring(1));
            if (tag != null) {
                return net.jaams.weaponry_ex.screen.IngredientIcon.tagName(tag);
            }
        } else {
            ResourceLocation id = ResourceLocation.tryParse(value);
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                return new ItemStack(BuiltInRegistries.ITEM.get(id)).getHoverName().copy()
                        .append(Component.literal("\n" + value).withStyle(ChatFormatting.DARK_GRAY));
            }
            if (id != null && weaponOf(id.getPath()) == null) {
                return Component.literal(value).append(Component.literal("\n")).append(Component.translatable(
                        "screen.jaams_weaponry_ex.ingredient.missing").withStyle(ChatFormatting.RED));
            }
        }
        return Component.literal(value);
    }

    /**
     * What a cell holds: an item, a tag's first item, a material token, or a weapon that is not registered yet (a
     * weapon of this mod made after a restart): drawn from its textures.
     */
    private void drawValue(GuiGraphics graphics, String value, int x, int y) {
        if (value == null || value.isBlank()) {
            return;
        }
        if (!value.startsWith("@") && !value.startsWith("#")) {
            ResourceLocation id = ResourceLocation.tryParse(value);
            if (id != null && !BuiltInRegistries.ITEM.containsKey(id)) {
                WeaponSpec weapon = weaponOf(id.getPath());
                if (weapon != null) {
                    WeaponIcon.weapon(graphics, weapon.name(), 0xFFB0B0B0, x, y, 1);
                } else {
                    net.jaams.weaponry_ex.screen.IngredientIcon.draw(graphics, value, x, y);
                }
                return;
            }
        }
        drawIngredient(graphics, value, x, y);
    }

    /** The kind of weapon an item name ends with ("iron_katana": the katana); null for anything else. */
    @Nullable
    private static WeaponSpec weaponOf(String path) {
        WeaponSpec best = null;
        for (WeaponSpec spec : WeaponSpec.WEAPONS) {
            if ((path.equals(spec.registryName()) || path.endsWith("_" + spec.registryName()))
                    && (best == null || spec.registryName().length() > best.registryName().length())) {
                best = spec;
            }
        }
        return best;
    }

    /**
     * A click on a slot of the recipe: the weapon gets a recipe of its own when it had none (a copy of the one it had,
     * so only the slot clicked changes), then the slot is picked (a right click empties it).
     */
    private boolean clickRecipe(double mouseX, double mouseY, int button) {
        for (RecipeCell cell : recipeCells) {
            if (!cell.rect().contains(mouseX, mouseY)) {
                continue;
            }
            WeaponSpec spec = cell.spec();
            String at = "weapon_recipes." + spec.name();
            if (ownRecipeType(spec) == null) {
                JsonObject own = ownFrom(recipeShown, spec);
                DefinitionFiles.set(json(), at, own);
            }
            boolean smithingSlot = cell.slot().equals("template") || cell.slot().equals("base") || cell.slot().equals("addition");
            if (kind == Kind.TIER && texturesPerWeapon()) {
                weaponTarget = spec.name();
                formScroll = 0;
            }
            if (button == 1) {
                setRecipeSlot(at, cell.slot(), "");
                changed();
                rebuildWidgets();
                return true;
            }
            changed();
            rebuildWidgets();
            String current = smithingSlot ? DefinitionFiles.string(json(), at + "." + cell.slot())
                    : gridCell(at, Integer.parseInt(cell.slot()));
            minecraft.setScreen(new PickerScreen(this, Component.translatable("screen.jaams_weaponry_ex.grid.pick"),
                    withTokens(EditorValues.items()), this::drawIngredient, current, picked -> {
                        setRecipeSlot(at, cell.slot(), picked);
                        changed();
                    }));
            return true;
        }
        return false;
    }

    private void setRecipeSlot(String at, String slot, String value) {
        if (slot.equals("template") || slot.equals("base") || slot.equals("addition")) {
            DefinitionFiles.set(json(), at + "." + slot, value == null || value.isBlank() ? null : new JsonPrimitive(value));
            return;
        }
        JsonArray grid = DefinitionFiles.array(json(), at + ".grid");
        while (grid.size() < 9) {
            grid.add("");
        }
        grid.set(Integer.parseInt(slot), new JsonPrimitive(value == null ? "" : value));
    }

    /** The weapon's own recipe written from the one it has now (its materials as tokens again). */
    private JsonObject ownFrom(@Nullable JsonObject recipe, WeaponSpec spec) {
        JsonObject own = new JsonObject();
        if (recipe == null) {
            own.addProperty("type", "shaped");
            own.add("grid", emptyGrid());
            return own;
        }
        String type = DefinitionFiles.string(recipe, "type");
        if (type.contains("smithing")) {
            own.addProperty("type", "smithing");
            own.addProperty("template", token(valueOf(recipe.get("template"))));
            own.addProperty("base", token(valueOf(recipe.get("base"))));
            own.addProperty("addition", token(valueOf(recipe.get("addition"))));
            return own;
        }
        own.addProperty("type", type.contains("shapeless") ? "shapeless" : "shaped");
        JsonArray grid = new JsonArray();
        for (JsonElement cell : craftingCells(recipe)) {
            grid.add(token(valueOf(cell)));
        }
        own.add("grid", grid);
        if (recipe.has("result") && recipe.get("result").isJsonObject()) {
            int count = (int) DefinitionFiles.number(recipe.getAsJsonObject("result"), "count", 1);
            if (count > 1) {
                own.addProperty("count", count);
            }
        }
        return own;
    }

    private static JsonArray emptyGrid() {
        JsonArray grid = new JsonArray();
        for (int i = 0; i < 9; i++) {
            grid.add("");
        }
        return grid;
    }

    /** An item of the recipe back as the token it was made from (the tier's material, its double or heavy item). */
    private String token(String value) {
        if (value.isEmpty()) {
            return value;
        }
        String material = DefinitionFiles.string(json(), "recipe.base_material").trim();
        if (!material.isEmpty() && material.equals(value)) {
            return "@raw";
        }
        TierDefinition def = definition();
        if (def != null && def.base_mod) {
            // The original mod's own material items ("jaams_weaponry:double_diamond").
            ResourceLocation dbl = net.jaams.weaponry_ex.registry.BaseTiers.materialItem(def, "double");
            ResourceLocation heavy = net.jaams.weaponry_ex.registry.BaseTiers.materialItem(def, "heavy");
            if (dbl != null && value.equals(dbl.toString())) {
                return "@double";
            }
            if (heavy != null && value.equals(heavy.toString())) {
                return "@heavy";
            }
        }
        if (def != null && def.hasMaterials()) {
            String own = net.jaams.weaponry_ex.JaamsWeaponryExMod.ITEM_NAMESPACE + ":";
            if (value.equals(own + def.doubleMaterialName())) {
                return "@double";
            }
            if (value.equals(own + def.heavyMaterialName())) {
                return "@heavy";
            }
        }
        return value;
    }

    @Nullable
    private Component recipeTooltip;

    private int fact(GuiGraphics graphics, String key, String value, int x, int y, int room) {
        Component text = Component.translatable("screen.jaams_weaponry_ex.stat." + key).withStyle(ChatFormatting.GRAY)
                .append(Component.literal(" " + value).withStyle(ChatFormatting.WHITE));
        Vanilla.scrolling(graphics, font, text, x, y, room, 0xFFFFFF, false);
        return y + 11;
    }

    protected void label(GuiGraphics graphics, Component text, int x, int y, int width) {
        Vanilla.scrolling(graphics, font, text, x, y, width, 0xFFFFFF, false);
    }

    // --------------------------------------------------------------------------------------------
    // Input
    // --------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // The search keeps the keyboard only while it is what was clicked last.
        searchFocus = searchBox != null && searchBox.isMouseOver(mouseX, mouseY);
        int visible = (list.h() - 4) / ROW;
        listBar.update(list, shown.size() * ROW, visible * ROW);
        if (listBar.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0 && list.contains(mouseX, mouseY) && mouseX < listBar.contentRight(list, 1)) {
            int index = listBar.offset() / ROW + (int) ((mouseY - list.y() - 2) / ROW);
            if (index >= 0 && index < shown.size() && shown.get(index) != selected) {
                select(shown.get(index));
                rebuildWidgets();
                return true;
            }
        }
        if (preview.contains(mouseX, mouseY)) {
            previewBar.update(preview, previewContent + 12, preview.h());
            if (previewBar.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
            if (clickPreview(mouseX, previewY(mouseY), button)) {
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /** A click in the preview, in its scrolled coordinates. */
    private boolean clickPreview(double mouseX, double mouseY, int button) {
        if (button == 0 && metricChip.contains(mouseX, mouseY)) {
            metric = (metric + 1) % METRICS.size();
            return true;
        }
        if (button == 0 && fitChip.contains(mouseX, mouseY)) {
            openFit();
            return true;
        }
        if (button == 0 && groupChip.contains(mouseX, mouseY)) {
            group = (group + 1) % EditorValues.COMPARE_GROUPS.size();
            return true;
        }
        if (button == 0 && selected != null && detailBox.contains(mouseX, mouseY)) {
            inHand = !inHand;
            return true;
        }
        if (selected != null && (button == 0 || button == 1) && clickRecipe(mouseX, mouseY, button)) {
            return true;
        }
        if (selected != null && (button == 0 || button == 1)) {
            for (Map.Entry<String, Rect> slot : slots.entrySet()) {
                if (slot.getValue().contains(mouseX, mouseY)) {
                    String weapon = slot.getKey();
                    if (button == 1) {
                        // Right click: the weapon is made or left out (a tier), or becomes the weapon (a single one).
                        if (toggleWeapon(weapon)) {
                            changed();
                            rebuildWidgets();
                        }
                        return true;
                    }
                    focusWeapon = weapon;
                    if (perWeaponSection()) {
                        // A click picks the weapon the fields are for (again: all of them).
                        weaponTarget = weapon.equals(weaponTarget) ? "*" : weapon;
                        formScroll = 0;
                    } else if (clickWeapon(weapon)) {
                        changed();
                    }
                    rebuildWidgets();
                    return true;
                }
            }
        }
        return false;
    }

    /** A right click on a weapon of the preview; false when it does nothing. */
    protected boolean toggleWeapon(String weapon) {
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return listBar.mouseDragged(mouseY) || previewBar.mouseDragged(mouseY)
                || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        listBar.release();
        previewBar.release();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (list.contains(mouseX, mouseY)) {
            listBar.scroll((int) (-amount * ROW));
            return true;
        }
        if (preview.contains(mouseX, mouseY)) {
            previewBar.update(preview, previewContent + 12, preview.h());
            previewBar.scroll((int) (-amount * 16));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }
}
