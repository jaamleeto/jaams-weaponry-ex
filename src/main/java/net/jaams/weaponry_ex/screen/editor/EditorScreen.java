package net.jaams.weaponry_ex.screen.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import net.jaams.weaponry_ex.screen.Vanilla;
import net.jaams.weaponry_ex.screen.layout.EditorLayout;
import net.jaams.weaponry_ex.screen.layout.Rect;
import net.jaams.weaponry_ex.screen.widget.IconButton;
import net.jaams.weaponry_ex.screen.widget.NumberField;
import net.jaams.weaponry_ex.screen.widget.ScrollBar;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

/**
 * What the editors share, as in Jaam's Combat: the vanilla frame from {@link EditorLayout} (a header with the title, undo,
 * redo, import and the JSON switch; a toolbar row; the side, center and form columns; a footer with "Back" on the left,
 * a status and the actions on the right). Forms scroll with the wheel and a vanilla scroll bar that is clicked and
 * dragged. The JSON panel stands in the form's column, so the preview and the code are seen together.
 */
@OnlyIn(Dist.CLIENT)
public abstract class EditorScreen extends Screen {
    protected static final int SMALL_H = EditorLayout.TOOLBAR_H;
    protected static final int GAP = EditorLayout.GAP;

    protected final Screen parent;
    protected EditorLayout layout;
    private boolean jsonPanelOpen;
    @Nullable
    private MultiLineEditBox jsonBox;
    private boolean jsonValid = true;
    @Nullable
    private EditorLayout.FormSlice formSlice;
    protected int formScroll;
    @Nullable
    protected EditorLayout.Footer footer;
    @Nullable
    private IconButton undoButton;
    @Nullable
    private IconButton redoButton;
    private final ScrollBar formBar = new ScrollBar();

    /** Earlier and later states, for undo and redo (the JSON of what is being edited). */
    private final List<String> past = new ArrayList<>();
    private final List<String> future = new ArrayList<>();
    @Nullable
    private String present;

    protected EditorScreen(Component title, Screen parent) {
        super(title);
        this.parent = parent;
    }

    protected abstract EditorLayout.Spec spec();

    protected abstract void initEditor();

    /** The JSON of what is edited now (shown in the JSON panel, kept by undo); null when nothing is open. */
    @Nullable
    protected abstract String jsonText();

    /** Puts back a JSON typed in the panel, imported or from the history; false when it cannot be used. */
    protected abstract boolean applyJson(String text);

    @Override
    protected final void init() {
        layout = EditorLayout.of(width, height, spec(), jsonPanelOpen);
        formSlice = null;
        footer = null;
        jsonBox = null;
        initEditor();
        addHeader();
        if (present == null) {
            present = jsonText();
        }
    }

    // --------------------------------------------------------------------------------------------
    // Frame and header
    // --------------------------------------------------------------------------------------------

    protected void renderFrame(GuiGraphics graphics) {
        renderDirtBackground(graphics);
        Vanilla.inset(graphics, 0, EditorLayout.BODY_TOP - 2, width, layout.footerTop() - 2);
        int iconsLeft = EditorLayout.jsonToggle(width).x() - 62;
        int room = 2 * Math.max(0, iconsLeft - width / 2);
        if (font.width(title) <= room) {
            Vanilla.title(graphics, font, title, width / 2, EditorLayout.TITLE_Y, room);
        } else {
            Vanilla.title(graphics, font, title, (8 + iconsLeft) / 2, EditorLayout.TITLE_Y, iconsLeft - 8);
        }

    }

    /** A heading over a column, on its plate, in the toolbar row. */
    protected void renderColumnHeading(GuiGraphics graphics, Rect column, Component heading) {
        if (column.isEmpty()) {
            return;
        }
        Rect cell = EditorLayout.over(column);
        Vanilla.labelIn(graphics, font, heading.getString(), cell.x() + 4, cell.y() + 4, 0xFFFFFF, 0, column.w() - 8);
    }

    private void addHeader() {
        Rect toggle = EditorLayout.jsonToggle(width);
        addRenderableWidget(Button.builder(Component.translatable(
                jsonPanelOpen ? "screen.jaams_weaponry_ex.json.hide" : "screen.jaams_weaponry_ex.json.show"), b -> {
                    jsonPanelOpen = !jsonPanelOpen;
                    rebuildWidgets();
                }).tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.json.tooltip")))
                .bounds(toggle.x(), toggle.y(), toggle.w(), toggle.h()).build());
        int iconY = toggle.y() + (toggle.h() - SMALL_H) / 2;
        place(icon("paste", "screen.jaams_weaponry_ex.import.tooltip", b -> importClipboard()),
                new Rect(toggle.x() - 20, iconY, SMALL_H, SMALL_H));
        undoButton = place(icon("undo", "screen.jaams_weaponry_ex.undo", b -> undo()),
                new Rect(toggle.x() - 60, iconY, SMALL_H, SMALL_H));
        redoButton = place(icon("redo", "screen.jaams_weaponry_ex.redo", b -> redo()),
                new Rect(toggle.x() - 40, iconY, SMALL_H, SMALL_H));
        refreshHistoryButtons();
        if (jsonPanelOpen && !layout.json.isEmpty()) {
            Rect area = layout.json;
            json.init(jsonSource(), area.x(), area.y(), area.w(), area.h());
        }
    }

    // --------------------------------------------------------------------------------------------
    // The JSON panel (as Jaam's Combat's): coloured, selectable and copyable; "Edit" to change it by hand
    // --------------------------------------------------------------------------------------------

    private final JsonPanel json = new JsonPanel(this);

    /** The title of the JSON panel (the file's name). */
    protected String jsonTitle() {
        return "JSON";
    }

    @Nullable
    private JsonPanel.Source jsonSource() {
        if (jsonText() == null) {
            return null;
        }
        return new JsonPanel.Source() {
            @Override
            public String title() {
                return jsonTitle();
            }

            @Override
            public String text() {
                String text = jsonText();
                return text == null ? "" : text;
            }

            @Override
            public boolean editable() {
                return true;
            }

            @Override
            public Component apply(com.google.gson.JsonObject object) {
                String text = JsonPanel.pretty(object);
                if (!applyJson(text)) {
                    return Component.translatable("screen.jaams_weaponry_ex.json.rejected");
                }
                commitHistory();
                return null;
            }
        };
    }

    void addJsonWidget(AbstractWidget widget) {
        addRenderableWidget(widget);
    }

    void rebuild() {
        rebuildWidgets();
    }

    void showToast(Component message, boolean error) {
        Vanilla.toast(title, message, error);
    }

    /** The JSON on the clipboard, put in place of what is edited. */
    protected void importClipboard() {
        String text = minecraft.keyboardHandler.getClipboard();
        if (text == null || text.isBlank() || !applyJson(text)) {
            Vanilla.toast(title, Component.translatable("screen.jaams_weaponry_ex.import.failed"), true);
            return;
        }
        commitHistory();
        rebuildWidgets();
    }

    protected boolean jsonPanelOpen() {
        return jsonPanelOpen;
    }

    // --------------------------------------------------------------------------------------------
    // History
    // --------------------------------------------------------------------------------------------

    /** After a change: the state before it goes to the history. */
    protected final void commitHistory() {
        String now = jsonText();
        if (now == null || now.equals(present)) {
            return;
        }
        long time = net.minecraft.Util.getMillis();
        // Typing in one field is one step: the letters of a word are not undone one by one.
        boolean sameField = editingKey != null && editingKey.equals(lastKey) && time - lastTime < 3000L && !past.isEmpty();
        lastKey = editingKey;
        lastTime = time;
        if (sameField) {
            present = now;
            future.clear();
            refreshHistoryButtons();
            return;
        }
        if (present != null) {
            past.add(present);
            if (past.size() > 100) {
                past.remove(0);
            }
        }
        future.clear();
        present = now;
        refreshHistoryButtons();
    }

    /** The field being typed in (set around its change), so its keystrokes make one step of the history. */
    @Nullable
    protected String editingKey;
    @Nullable
    private String lastKey;
    private long lastTime;

    /** A new thing opened: the history starts again from it. */
    protected final void resetHistory() {
        past.clear();
        future.clear();
        present = jsonText();
        refreshHistoryButtons();
    }

    protected final void undo() {
        if (!past.isEmpty() && present != null) {
            future.add(present);
            move(past.remove(past.size() - 1));
        }
    }

    protected final void redo() {
        if (!future.isEmpty() && present != null) {
            past.add(present);
            move(future.remove(future.size() - 1));
        }
    }

    private void move(String state) {
        present = state;
        lastKey = null;
        applyJson(state);
        rebuildWidgets();
    }

    private void refreshHistoryButtons() {
        if (undoButton != null) {
            undoButton.active = !past.isEmpty();
        }
        if (redoButton != null) {
            redoButton.active = !future.isEmpty();
        }
    }

    // --------------------------------------------------------------------------------------------
    // Widgets
    // --------------------------------------------------------------------------------------------

    protected <T extends AbstractWidget> T place(T widget, Rect cell) {
        widget.setX(cell.x());
        widget.setY(cell.y());
        widget.setWidth(cell.w());
        return addRenderableWidget(widget);
    }

    protected Button button(Component label, Button.OnPress press, Rect cell) {
        return addRenderableWidget(Button.builder(label, press).bounds(cell.x(), cell.y(), cell.w(), cell.h()).build());
    }

    protected static IconButton icon(String icon, String key, Button.OnPress press) {
        return IconButton.of(icon, Component.translatable(key), press);
    }

    /** A button of the footer: its text, what it does, its tooltip. */
    protected record Action(Component label, Button.OnPress press, @Nullable Component tooltip) {
        public Action(Component label, Button.OnPress press) {
            this(label, press, null);
        }
    }

    /** "Back" and {@code left} from the left edge, {@code right} against the right edge; returns them in that order. */
    protected List<Button> addFooter(List<Action> left, List<Action> right) {
        List<Action> leftAll = new ArrayList<>();
        leftAll.add(new Action(CommonComponents.GUI_BACK, b -> onClose()));
        leftAll.addAll(left);
        int[] leftWidths = leftAll.stream().mapToInt(a -> EditorLayout.buttonWidth(font.width(a.label()), 60)).toArray();
        int[] rightWidths = right.stream().mapToInt(a -> EditorLayout.buttonWidth(font.width(a.label()), 60)).toArray();
        // A small window: the buttons after "Back" go into one "..." button, so every label stays whole and the status
        // keeps its room (the buttons still exist, for their state, but are not on the screen).
        boolean fold = left.size() > 1 && java.util.Arrays.stream(leftWidths).sum() + java.util.Arrays.stream(rightWidths).sum()
                + 140 > width - 2 * EditorLayout.MARGIN;
        List<Button> out = new ArrayList<>();
        if (fold) {
            int more = EditorLayout.buttonWidth(font.width("..."), 24);
            footer = EditorLayout.footer(width, height, new int[] { leftWidths[0], more }, rightWidths);
            out.add(footerButton(leftAll.get(0), footer.left()[0]));
            List<Button> hidden = new ArrayList<>();
            for (Action action : left) {
                Button.Builder builder = Button.builder(action.label(), action.press()).bounds(0, 0, 1, 1);
                Button button = builder.build();
                hidden.add(button);
                out.add(button);
            }
            Rect cell = footer.left()[1];
            addRenderableWidget(Button.builder(Component.literal("..."), b -> {
                List<ChoiceScreen.Choice> choices = new ArrayList<>();
                for (int i = 0; i < left.size(); i++) {
                    Button button = hidden.get(i);
                    if (button.active) {
                        choices.add(ChoiceScreen.Choice.of(left.get(i).label(), left.get(i).tooltip(), button::onPress));
                    }
                }
                if (!choices.isEmpty()) {
                    minecraft.setScreen(new ChoiceScreen(this, Component.translatable("screen.jaams_weaponry_ex.more"), choices));
                }
            }).bounds(cell.x(), cell.y(), cell.w(), cell.h())
                    .tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.more"))).build());
        } else {
            footer = EditorLayout.footer(width, height, leftWidths, rightWidths);
            for (int i = 0; i < leftAll.size(); i++) {
                out.add(footerButton(leftAll.get(i), footer.left()[i]));
            }
        }
        for (int i = 0; i < right.size(); i++) {
            out.add(footerButton(right.get(i), footer.right()[i]));
        }
        return out;
    }

    private Button footerButton(Action action, Rect cell) {
        Button.Builder builder = Button.builder(action.label(), action.press()).bounds(cell.x(), cell.y(), cell.w(), cell.h());
        if (action.tooltip() != null) {
            builder.tooltip(Tooltip.create(action.tooltip()));
        }
        return addRenderableWidget(builder.build());
    }

    /** The status of the footer, on its plate, from {@code skip} pixels into its room (after a button there). */
    protected void renderStatus(GuiGraphics graphics, Component text, int color, int skip) {
        if (footer == null || footer.status().isEmpty()) {
            return;
        }
        Rect status = footer.status();
        int room = status.w() - 8 - skip;
        if (room > 12) {
            Vanilla.labelIn(graphics, font, text.getString(), status.x() + 4 + skip, status.y(), color, 0, room);
        }
    }

    protected int wrapped(GuiGraphics graphics, Component text, int x, int y, int width, int color, int bottom) {
        if (width <= 0) {
            return y;
        }
        for (FormattedCharSequence line : font.split(text, width)) {
            if (y + font.lineHeight > bottom) {
                break;
            }
            graphics.drawString(font, line, x, y, color, false);
            y += font.lineHeight + 1;
        }
        return y;
    }

    // --------------------------------------------------------------------------------------------
    // Forms
    // --------------------------------------------------------------------------------------------

    /** One row of a form: makes its widgets at a place. */
    protected interface Row {
        void add(int x, int y, int width, int height);
    }

    /** A heading: dropped when nothing follows it before the next heading (it would head nothing). */
    protected interface HeadingRow extends Row {
    }

    /** The rows without the headings that head nothing. */
    protected static List<Row> withoutEmptyHeadings(List<Row> rows) {
        List<Row> out = new java.util.ArrayList<>(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            if (row instanceof HeadingRow && (i + 1 >= rows.size() || rows.get(i + 1) instanceof HeadingRow)) {
                continue;
            }
            out.add(row);
        }
        return out;
    }

    /** The value each field of the form edits, by its widget (a right click resets it; a changed one is marked). */
    protected final Map<net.minecraft.client.gui.components.events.GuiEventListener, String> widgetPaths =
            new java.util.IdentityHashMap<>();

    /** A row whose widgets edit the value at {@code path} (the widgets it adds are bound to it). */
    protected Row pathed(String path, Row row) {
        return new PathRow(path, row);
    }

    /** A row that edits one value: its path is what a search of the options matches, with the field's name. */
    protected final class PathRow implements Row {
        private final String path;
        private final Row inner;

        PathRow(String path, Row inner) {
            this.path = path;
            this.inner = inner;
        }

        public String path() {
            return path;
        }

        @Override
        public void add(int x, int y, int w, int h) {
            int before = children().size();
            inner.add(x, y, w, h);
            for (int i = before; i < children().size(); i++) {
                widgetPaths.put(children().get(i), path);
            }
        }
    }

    /** Ctrl+S. */
    protected void saveShortcut() {
    }

    /** Ctrl+F. */
    protected void searchShortcut() {
    }

    /** Whether the value at a path differs from the file's original (the mod's own version). */
    protected boolean differsFromOriginal(String path) {
        return false;
    }

    /** Puts the value at a path back to the original (or the default); false when there is nothing to reset. */
    protected boolean resetToOriginal(String path) {
        return false;
    }

    protected void layoutForm(List<Row> rows, Rect area) {
        widgetPaths.clear();
        rows = withoutEmptyHeadings(rows);
        if (area.isEmpty()) {
            formSlice = null;
            return;
        }
        formSlice = EditorLayout.form(area, rows.size(), formScroll);
        formScroll = formSlice.first();
        for (int i = 0; i < formSlice.visible(); i++) {
            Rect row = formSlice.row(i);
            rows.get(formSlice.first() + i).add(row.x(), row.y(), row.w(), row.h());
        }
    }

    /** The name of a field; without a translation, its key in words. */
    protected static Component field(String key) {
        if (key.startsWith("lang:")) {
            return Component.literal(key.substring(5));
        }
        String full = "screen.jaams_weaponry_ex.field." + key;
        if (!net.minecraft.client.resources.language.I18n.exists(full)) {
            // The last part of the path ("chance" of "on_hit.fire.chance"): the words every effect shares.
            String leaf = "screen.jaams_weaponry_ex.field.leaf." + key.substring(key.lastIndexOf('.') + 1);
            if (net.minecraft.client.resources.language.I18n.exists(leaf)) {
                return Component.translatable(leaf);
            }
        }
        return Component.translatableWithFallback(full, words(key));
    }

    protected static Tooltip fieldHelp(String key) {
        Component help = Component.translatableWithFallback("screen.jaams_weaponry_ex.field." + key + ".tooltip", "");
        MutableComponent text = field(key).copy().withStyle(ChatFormatting.YELLOW);
        if (!help.getString().isEmpty()) {
            text.append("\n").append(help.copy().withStyle(ChatFormatting.WHITE));
        }
        if (!key.startsWith("lang:")) {
            text.append("\n").append(Component.translatable("screen.jaams_weaponry_ex.field.reset_hint")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        return Tooltip.create(text);
    }

    /** "attack_damage_bonus" as "Attack damage bonus". */
    public static String words(String key) {
        String last = key.substring(key.lastIndexOf('.') + 1).replace('_', ' ');
        return last.isEmpty() ? key : Character.toUpperCase(last.charAt(0)) + last.substring(1);
    }

    /** The room of the name in front of a field: the share {@link NumberField} gives it, so the fields line up. */
    protected static int labelRoom(int width) {
        return width < 150 ? 0 : Math.max(0, Math.min(width * 9 / 20, width - 44));
    }

    protected Row numberRow(String key, double min, double max, double step, DoubleSupplier get, DoubleConsumer set) {
        return pathed(key, (x, y, w, h) -> addRenderableWidget(new NumberField(x, y, w, h, field(key), min, max, step, "",
                get.getAsDouble(), value -> {
                    set.accept(value);
                    editingKey = key;
                    changed();
                    editingKey = null;
                })).setTooltip(fieldHelp(key)));
    }

    protected Row toggleRow(String key, BooleanSupplier get, Consumer<Boolean> set) {
        return pathed(key, (x, y, w, h) -> addRenderableWidget(CycleButton.onOffBuilder(get.getAsBoolean())
                .create(x, y, w, h, field(key), (b, value) -> {
                    set.accept(value);
                    changed();
                })).setTooltip(fieldHelp(key)));
    }

    /** A text field with its name in front, red (and not applied) while the value does not fit. */
    protected Row textRow(String key, Supplier<String> get, Consumer<String> set, Predicate<String> valid) {
        return textRow(key, get, set, valid, 0, null);
    }

    /**
     * The same, with {@code trim} pixels free at its right end for {@code extra} (a picker button, a colour swatch).
     */
    protected Row textRow(String key, Supplier<String> get, Consumer<String> set, Predicate<String> valid, int trim,
            @Nullable TrailingWidget extra) {
        return textRow(key, get, set, valid, value -> valid.test(value) ? 0xE0E0E0 : 0xFF5555, trim, extra);
    }

    /** The same, its text coloured by {@code colour} (red, yellow or the usual grey). */
    protected Row textRow(String key, Supplier<String> get, Consumer<String> set, Predicate<String> valid,
            java.util.function.ToIntFunction<String> colour, int trim, @Nullable TrailingWidget extra) {
        return key.startsWith("lang:") ? textRowBody(key, get, set, valid, colour, trim, extra)
                : pathed(key, textRowBody(key, get, set, valid, colour, trim, extra));
    }

    private Row textRowBody(String key, Supplier<String> get, Consumer<String> set, Predicate<String> valid,
            java.util.function.ToIntFunction<String> colour, int trim, @Nullable TrailingWidget extra) {
        return (x0, y, w0, h) -> {
            int room = labelRoom(w0);
            if (room > 0) {
                Component name = field(key);
                addRenderableOnly((graphics, mouseX, mouseY, partial) -> Vanilla.scrolling(graphics, font, name, x0,
                        y + (h - 8) / 2, room - 4, 0xE0E0E0, false));
            }
            int x = x0 + room;
            int w = w0 - room - trim;
            EditBox box = new EditBox(font, x + 1, y + 1, w - 2, h - 2, field(key));
            box.setMaxLength(1024);
            box.setValue(get.get());
            Vanilla.hint(box, field(key).copy().withStyle(ChatFormatting.DARK_GRAY));
            box.setTooltip(fieldHelp(key));
            box.setTextColor(colour.applyAsInt(get.get()));
            box.setResponder(value -> {
                boolean ok = valid.test(value.trim());
                box.setTextColor(colour.applyAsInt(value.trim()));
                if (ok) {
                    set.accept(value.trim());
                    editingKey = key;
                    changed();
                    editingKey = null;
                }
            });
            addRenderableWidget(box);
            if (extra != null && trim > 0) {
                extra.add(box, x + w + 2, y, trim - 2, h);
            }
        };
    }

    /** What goes at the right end of a text row: given the field, so it can fill it in. */
    protected interface TrailingWidget {
        void add(EditBox box, int x, int y, int width, int height);
    }

    /**
     * A value of a list (an item, an effect, a rarity...): typed freely, so ids of other mods and datapacks fit too, or
     * picked from the searchable list the magnifier opens. A value the editor does not know is yellow and still used;
     * only what cannot be an id is red.
     */
    protected Row pickRow(String key, Supplier<List<String>> values, PickerScreen.Icons icons, Supplier<String> get,
            Consumer<String> set) {
        java.util.function.ToIntFunction<String> colour = value -> !idLike(value) ? 0xFF5555
                : value.isEmpty() || value.startsWith("#") || values.get().contains(value) ? 0xE0E0E0 : 0xFFFF55;
        return textRow(key, get, set, EditorScreen::idLike, colour, 20, (box, x, y, w, h) -> {
            IconButton pick = IconButton.of("search", Component.translatable("screen.jaams_weaponry_ex.pick"), 18, 18,
                    b -> minecraft.setScreen(new PickerScreen(this, field(key), values.get(), icons, box.getValue(),
                            picked -> {
                                set.accept(picked);
                                changed();
                            })));
            pick.setPosition(x, y);
            addRenderableWidget(pick);
        });
    }

    /** A heading inside a form, gold as the sections of the config, its help (if any) as its tooltip. */
    protected Row headingRow(String key) {
        return headingRow(field(key), helpOf(key));
    }

    protected Row headingRow(Component text, @Nullable Component help) {
        return (HeadingRow) (x, y, w, h) -> addRenderableWidget(
                new net.jaams.weaponry_ex.screen.widget.HeadingWidget(x, y, w, h, text, help));
    }

    /** A heading with a back button before it (the fields of one weapon: back to every weapon). */
    protected Row backHeadingRow(Component text, @Nullable Component help, Runnable back) {
        return (x, y, w, h) -> {
            addRenderableWidget(Button.builder(Component.literal("\u25C0"), b -> back.run()).bounds(x, y, 20, h)
                    .tooltip(Tooltip.create(Component.translatable("screen.jaams_weaponry_ex.back.all"))).build());
            addRenderableWidget(new net.jaams.weaponry_ex.screen.widget.HeadingWidget(x + 24, y, w - 24, h, text, help));
        };
    }

    /** The help of a field or heading, when it has one. */
    @Nullable
    protected static Component helpOf(String key) {
        String full = "screen.jaams_weaponry_ex.field." + key + ".tooltip";
        return net.minecraft.client.resources.language.I18n.exists(full) ? Component.translatable(full) : null;
    }

    protected Row infoRow(Supplier<Component> text, int color) {
        return (x, y, w, h) -> addRenderableOnly((graphics, mouseX, mouseY, partial) -> Vanilla.scrolling(graphics, font,
                text.get(), x, y + (h - font.lineHeight) / 2 + 1, w, color, false));
    }

    /** A row of buttons sharing its width. */
    protected Row buttonsRow(List<Action> actions) {
        return (x, y, w, h) -> {
            int[] specs = new int[actions.size()];
            java.util.Arrays.fill(specs, -1);
            Rect[] cells = EditorLayout.split(new Rect(x, y, w, h), 4, specs);
            for (int i = 0; i < actions.size(); i++) {
                button(actions.get(i).label(), actions.get(i).press(), cells[i]);
            }
        };
    }

    public static boolean idLike(String value) {
        String v = value.startsWith("#") ? value.substring(1) : value;
        return v.isEmpty() || v.matches("([a-z0-9_.-]+:)?[a-z0-9_./-]+");
    }

    /** After any change of the form: the history, and whatever the editor shows from it. */
    protected void changed() {
        commitHistory();
    }

    // --------------------------------------------------------------------------------------------
    // Rendering and input
    // --------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        // A gold mark beside each field whose value is not the original's.
        for (Map.Entry<net.minecraft.client.gui.components.events.GuiEventListener, String> entry : widgetPaths.entrySet()) {
            if (entry.getKey() instanceof net.minecraft.client.gui.components.AbstractWidget widget && widget.visible
                    && differsFromOriginal(entry.getValue())) {
                graphics.fill(widget.getX() - 3, widget.getY() + 2, widget.getX() - 1, widget.getY() + widget.getHeight() - 2,
                        0xFFFFAA00);
            }
        }
        if (jsonPanelOpen && !layout.json.isEmpty()) {
            json.render(graphics, jsonSource());
        }
        if (formSlice != null && formSlice.scrolls()) {
            updateFormBar();
            formBar.render(graphics);
        }
    }

    private void updateFormBar() {
        Rect bar = formSlice.bar();
        formBar.update(new Rect(bar.right() + 1 - 10, bar.y() - 1, 10, bar.h() + 2), formSlice.total(),
                formSlice.total() - formSlice.maxScroll());
        if (!formBar.dragging()) {
            formBar.setOffset(formScroll);
        }
    }

    private void followFormBar() {
        if (formBar.offset() != formScroll) {
            formScroll = formBar.offset();
            rebuildWidgets();
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (jsonPanelOpen && button == 0 && !json.editing() && json.mouseClicked(jsonSource(), mouseX, mouseY)) {
            return true;
        }
        if (button == 1) {
            // A right click on a field: its value back to the original.
            for (Map.Entry<net.minecraft.client.gui.components.events.GuiEventListener, String> entry
                    : new java.util.ArrayList<>(widgetPaths.entrySet())) {
                if (entry.getKey() instanceof net.minecraft.client.gui.components.AbstractWidget widget && widget.visible
                        && widget.isMouseOver(mouseX, mouseY) && resetToOriginal(entry.getValue())) {
                    return true;
                }
            }
        }
        if (formSlice != null && formSlice.scrolls()) {
            updateFormBar();
            if (formBar.mouseClicked(mouseX, mouseY, button)) {
                followFormBar();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (formBar.mouseDragged(mouseY)) {
            followFormBar();
            return true;
        }
        if (jsonPanelOpen && json.mouseDragged(jsonSource(), mouseX, mouseY)) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        formBar.release();
        json.mouseReleased();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (jsonPanelOpen && json.mouseScrolled(mouseX, mouseY, amount)) {
            return true;
        }
        if (super.mouseScrolled(mouseX, mouseY, amount)) {
            return true;
        }
        if (formSlice != null && formSlice.scrolls() && formSlice.rows().contains(mouseX, mouseY)
                || formSlice != null && formSlice.bar().contains(mouseX, mouseY)) {
            int next = Math.max(0, Math.min(formSlice.maxScroll(), formScroll - (int) Math.signum(amount)));
            if (next != formScroll) {
                formScroll = next;
                rebuildWidgets();
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (jsonPanelOpen && !(getFocused() instanceof EditBox) && !(getFocused() instanceof MultiLineEditBox)
                && json.keyPressed(jsonSource(), key)) {
            return true;
        }
        // Undo and redo work while a field is focused too (a field has no undo of its own); not while the JSON is
        // typed by hand.
        boolean typing = getFocused() instanceof MultiLineEditBox;
        if (Screen.hasControlDown() && !typing) {
            if (key == GLFW.GLFW_KEY_Z) {
                if (Screen.hasShiftDown()) {
                    redo();
                } else {
                    undo();
                }
                return true;
            }
            if (key == GLFW.GLFW_KEY_Y) {
                redo();
                return true;
            }
        }
        if (Screen.hasControlDown()) {
            if (key == GLFW.GLFW_KEY_S) {
                saveShortcut();
                return true;
            }
            if (key == GLFW.GLFW_KEY_F) {
                searchShortcut();
                return true;
            }
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
