package net.jaams.weaponry_ex.screen.editor;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import net.jaams.weaponry_ex.screen.Vanilla;
import net.jaams.weaponry_ex.screen.widget.IconButton;
import net.jaams.weaponry_ex.screen.widget.ScrollBar;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The code side of an editor: the JSON of what is being edited, coloured as in a code editor and with line numbers,
 * kept in step with the fields; and, with "Edit" (or a double click), the same text in a text box to change the values
 * by hand. "Apply" checks the JSON and hands it back to the editor, which updates its fields and preview. The text can
 * be selected with the mouse (Shift + click extends it, Ctrl + A takes all) and copied with Ctrl + C, while it is
 * shown and while it is edited; the text box also cuts and pastes.
 */
@OnlyIn(Dist.CLIENT)
final class JsonPanel {
    /** What the panel shows and where its edits go. */
    interface Source {
        /** Where the JSON is in the pack, or what part of it, for the panel's title. */
        String title();

        String text();

        /** Whether "Edit" is offered. */
        boolean editable();

        /** Takes edited JSON; returns why it cannot, or null when it was applied. */
        @Nullable
        Component apply(JsonObject json);
    }

    private static final int LINE = 9;
    private static final int GUTTER = 22;

    private final EditorScreen screen;
    private boolean editing;
    private String draft = "";
    private int scroll;
    @Nullable
    private MultiLineEditBox box;
    @Nullable
    private String status;
    private int x;
    private int y;
    private int width;
    private int height;
    /** The selection of the shown text: where it started and where it ends, as {line, column}; null when none. */
    @Nullable
    private int[] anchor;
    @Nullable
    private int[] caret;
    private boolean selecting;
    private long lastClick;

    JsonPanel(EditorScreen screen) {
        this.screen = screen;
    }

    boolean editing() {
        return editing;
    }

    /** Lays the panel out in a rectangle and adds its widgets. */
    void init(@Nullable Source source, int left, int top, int w, int h) {
        x = left;
        y = top;
        width = w;
        height = h;
        box = null;
        if (source == null) {
            return;
        }
        int buttonY = top + h - 18;
        int third = (w - 4) / 3;
        if (editing) {
            box = new MultiLineEditBox(Minecraft.getInstance().font, left, top + 12, w, h - 12 - 32,
                    Component.empty(), Component.translatable("screen.jaams_weaponry_ex.json.editor"));
            box.setCharacterLimit(200_000);
            box.setValue(draft);
            box.setValueListener(text -> {
                draft = text;
                status = check(text);
            });
            screen.addJsonWidget(box);
            screen.addJsonWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.json.apply"), b -> apply(source))
                    .bounds(left, buttonY, third, 18).build());
            screen.addJsonWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.json.cancel"), b -> {
                editing = false;
                screen.rebuild();
            }).bounds(left + third + 2, buttonY, third, 18).build());
        } else {
            Button edit = Button.builder(Component.translatable("screen.jaams_weaponry_ex.json.edit"), b -> startEditing(source))
                    .bounds(left, buttonY, third * 2 + 2, 18).build();
            edit.active = source.editable();
            edit.setTooltip(Tooltip.create(Component.translatable(source.editable() ? "screen.jaams_weaponry_ex.json.edit.tooltip"
                    : "screen.jaams_weaponry_ex.json.read_only")));
            screen.addJsonWidget(edit);
        }
        screen.addJsonWidget(Button.builder(Component.translatable("screen.jaams_weaponry_ex.json.copy"), b -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(editing ? draft : source.text());
            screen.showToast(Component.translatable("screen.jaams_weaponry_ex.json.copied"), false);
        }).bounds(left + (third + 2) * 2, buttonY, third, 18).build());
    }

    void startEditing(Source source) {
        if (!source.editable()) {
            return;
        }
        editing = true;
        draft = source.text();
        status = null;
        screen.rebuild();
    }

    private void apply(Source source) {
        JsonObject json;
        try {
            JsonElement element = JsonParser.parseString(draft);
            if (!element.isJsonObject()) {
                screen.showToast(Component.translatable("screen.jaams_weaponry_ex.json.not_object"), true);
                return;
            }
            json = element.getAsJsonObject();
        } catch (JsonSyntaxException e) {
            screen.showToast(Component.translatable("screen.jaams_weaponry_ex.json.invalid", shortError(e)), true);
            return;
        }
        Component problem = source.apply(json);
        if (problem != null) {
            screen.showToast(problem, true);
            return;
        }
        editing = false;
        screen.rebuild();
    }

    /** Null when the text is valid JSON, else where it breaks. */
    @Nullable
    private static String check(String text) {
        try {
            JsonParser.parseString(text);
            return null;
        } catch (JsonSyntaxException e) {
            return shortError(e);
        }
    }

    private static String shortError(JsonSyntaxException e) {
        String message = e.getCause() != null && e.getCause().getMessage() != null ? e.getCause().getMessage() : e.getMessage();
        int at = message == null ? -1 : message.indexOf(" at line ");
        return at >= 0 ? message.substring(at + 4) : String.valueOf(message);
    }

    // --------------------------------------------------------------------------------------------
    // Rendering
    // --------------------------------------------------------------------------------------------

    void render(GuiGraphics graphics, @Nullable Source source) {
        if (source == null) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        Vanilla.scrolling(graphics, font, source.title(), x, y + 1, width, 0xFFAA00, false);
        if (editing) {
            int statusY = y + height - 28;
            Component text = status == null ? Component.translatable("screen.jaams_weaponry_ex.json.valid")
                    : Component.literal(status);
            graphics.blit(IconButton.texture(status == null ? "ok" : "error"), x, statusY - 1, 10, 10, 0.0F, 0.0F, 16, 16, 16, 16);
            Vanilla.scrolling(graphics, font, text, x + 12, statusY, width - 12, status == null ? 0x55FF55 : 0xFF5555, false);
            return;
        }
        int top = y + 12;
        int bottom = y + height - 20;
        Vanilla.box(graphics, x, top, x + width, bottom);
        String[] lines = source.text().split("\n", -1);
        int visible = (bottom - top - 4) / LINE;
        scroll = Mth.clamp(scroll, 0, Math.max(0, lines.length - visible));
        graphics.enableScissor(x + 1, top + 1, x + width - 1, bottom - 1);
        int[][] range = range();
        for (int i = 0; i < visible && scroll + i < lines.length; i++) {
            int lineY = top + 3 + i * LINE;
            int line = scroll + i;
            if (range != null && line >= range[0][0] && line <= range[1][0]) {
                // The selection behind the text, as a text field shows it.
                String text = lines[line];
                int from = line == range[0][0] ? Math.min(range[0][1], text.length()) : 0;
                int to = line == range[1][0] ? Math.min(range[1][1], text.length()) : text.length();
                int left = x + GUTTER + font.width(text.substring(0, from));
                int right = x + GUTTER + font.width(text.substring(0, to)) + (line < range[1][0] ? 3 : 0);
                graphics.fill(left, lineY - 1, Math.max(left + 1, right), lineY + LINE - 1, 0xFF3060B0);
            }
            String number = Integer.toString(scroll + i + 1);
            graphics.drawString(font, number, x + GUTTER - 4 - font.width(number), lineY, 0x606060, false);
            drawJsonLine(graphics, font, lines[scroll + i], x + GUTTER, lineY);
        }
        graphics.disableScissor();
        graphics.fill(x + GUTTER - 2, top + 1, x + GUTTER - 1, bottom - 1, 0x30FFFFFF);
        bar.update(new net.jaams.weaponry_ex.screen.layout.Rect(x, top, width, bottom - top), lines.length * LINE, visible * LINE);
        bar.setOffset(scroll * LINE);
        bar.render(graphics);
    }

    /** One line of JSON in colours: keys aqua, strings green, numbers gold, true/false/null purple, the rest gray. */
    static void drawJsonLine(GuiGraphics graphics, Font font, String line, int x, int y) {
        int i = 0;
        int cx = x;
        while (i < line.length()) {
            char c = line.charAt(i);
            int end;
            int color;
            if (c == '"') {
                end = i + 1;
                while (end < line.length() && (line.charAt(end) != '"' || line.charAt(end - 1) == '\\')) {
                    end++;
                }
                end = Math.min(line.length(), end + 1);
                int after = end;
                while (after < line.length() && line.charAt(after) == ' ') {
                    after++;
                }
                color = after < line.length() && line.charAt(after) == ':' ? 0x6FE3FF : 0x9BEA7A;
            } else if (c == '-' || Character.isDigit(c)) {
                end = i + 1;
                while (end < line.length() && "0123456789.eE+-".indexOf(line.charAt(end)) >= 0) {
                    end++;
                }
                color = 0xFFD24A;
            } else if (Character.isLetter(c)) {
                end = i + 1;
                while (end < line.length() && Character.isLetter(line.charAt(end))) {
                    end++;
                }
                color = 0xD08CFF;
            } else {
                end = i + 1;
                color = c == ' ' ? 0xFFFFFF : 0x9A9A9A;
            }
            String token = line.substring(i, end);
            graphics.drawString(font, token, cx, y, color, false);
            cx += font.width(token);
            i = end;
        }
    }

    boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    /** The viewer scrolls; a click on it starts editing. */
    boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (editing || !contains(mouseX, mouseY)) {
            return false;
        }
        scroll = Math.max(0, scroll - (int) Math.signum(amount) * 3);
        return true;
    }

    /**
     * A click on the shown text starts a selection there (with Shift, extends it); a double click starts editing.
     */
    boolean mouseClicked(@Nullable Source source, double mouseX, double mouseY) {
        if (!editing && source != null && bar.mouseClicked(mouseX, mouseY, 0)) {
            scroll = bar.offset() / LINE;
            return true;
        }
        if (editing || source == null || !contains(mouseX, mouseY) || mouseY < y + 12 || mouseY > y + height - 20) {
            return false;
        }
        long now = net.minecraft.Util.getMillis();
        if (now - lastClick < 300 && source.editable()) {
            lastClick = 0;
            startEditing(source);
            return true;
        }
        lastClick = now;
        int[] at = at(source, mouseX, mouseY);
        if (!net.minecraft.client.gui.screens.Screen.hasShiftDown() || anchor == null) {
            anchor = at;
        }
        caret = at;
        selecting = true;
        return true;
    }

    boolean mouseDragged(@Nullable Source source, double mouseX, double mouseY) {
        if (bar.mouseDragged(mouseY)) {
            scroll = bar.offset() / LINE;
            return true;
        }
        if (!selecting || editing || source == null) {
            return false;
        }
        if (mouseY < y + 14) {
            scroll = Math.max(0, scroll - 1);
        } else if (mouseY > y + height - 22) {
            scroll++;
        }
        caret = at(source, mouseX, mouseY);
        return true;
    }

    /** The scroll bar of the code (vanilla-looking: clicked, dragged or scrolled), in lines. */
    private final ScrollBar bar = new ScrollBar();

    void mouseReleased() {
        bar.release();
        selecting = false;
    }

    /** Ctrl + C copies the selection (all the text without one), Ctrl + A selects all. */
    boolean keyPressed(@Nullable Source source, int key) {
        if (editing || source == null || !net.minecraft.client.gui.screens.Screen.hasControlDown()) {
            return false;
        }
        String[] lines = source.text().split("\n", -1);
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_A) {
            anchor = new int[] { 0, 0 };
            caret = new int[] { lines.length - 1, lines[lines.length - 1].length() };
            return true;
        }
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_C) {
            String selected = selectedText(lines);
            Minecraft.getInstance().keyboardHandler.setClipboard(selected != null ? selected : source.text());
            screen.showToast(Component.translatable("screen.jaams_weaponry_ex.json.copied"), false);
            return true;
        }
        return false;
    }

    /** The line and column of the shown text under the mouse. */
    private int[] at(Source source, double mouseX, double mouseY) {
        Font font = Minecraft.getInstance().font;
        String[] lines = source.text().split("\n", -1);
        int line = Mth.clamp(scroll + (int) Math.floor((mouseY - (y + 12 + 3)) / LINE), 0, lines.length - 1);
        String text = lines[line];
        int column = font.plainSubstrByWidth(text, (int) Math.max(0, mouseX - (x + GUTTER) + 2)).length();
        return new int[] { line, Math.min(column, text.length()) };
    }

    /** The selection in order (start, end); null when there is none. */
    @Nullable
    private int[][] range() {
        if (anchor == null || caret == null || java.util.Arrays.equals(anchor, caret)) {
            return null;
        }
        boolean forward = anchor[0] < caret[0] || anchor[0] == caret[0] && anchor[1] <= caret[1];
        return forward ? new int[][] { anchor, caret } : new int[][] { caret, anchor };
    }

    @Nullable
    private String selectedText(String[] lines) {
        int[][] range = range();
        if (range == null || range[0][0] >= lines.length) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        for (int line = range[0][0]; line <= Math.min(range[1][0], lines.length - 1); line++) {
            String text = lines[line];
            int from = line == range[0][0] ? Math.min(range[0][1], text.length()) : 0;
            int to = line == range[1][0] ? Math.min(range[1][1], text.length()) : text.length();
            out.append(text, from, Math.max(from, to));
            if (line < range[1][0]) {
                out.append('\n');
            }
        }
        return out.toString();
    }

    /** Lines of a JSON object as the panel shows them. */
    static String pretty(JsonElement json) {
        return new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(json);
    }

    /** Puts every key of {@code from} in {@code into}, after removing all of its own. */
    static void replace(JsonObject into, JsonObject from) {
        List<String> keys = new ArrayList<>(into.keySet());
        keys.forEach(into::remove);
        from.entrySet().forEach(entry -> into.add(entry.getKey(), entry.getValue()));
    }
}
