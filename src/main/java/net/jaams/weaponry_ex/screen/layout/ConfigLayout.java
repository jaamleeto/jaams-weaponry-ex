package net.jaams.weaponry_ex.screen.layout;

/**
 * The places of the config screen, from the size of the window:
 *
 * <pre>
 *                         Jaam's Combat config
 *                [ Client ] [ Common ] [ Tools ]
 *  ┌ sidebar ───┬ content ────────────────────────────┬ panel ──────┐
 *  │ [search  ] │ Category                             │ description │
 *  │ Interface  │ where it is saved                    │ default     │
 *  │ Camera (2) │ Presets: [Default] [Load] [Export]...│ now         │
 *  │ ...      ▮ │ option              [ control ] [↺]  │             │
 *  ├────────────┴──────────────────────────────────────┴─────────────┤
 *  │ [Undo] [Reset category]   3 unsaved    [Cancel] [Save and exit] │
 *  └─────────────────────────────────────────────────────────────────┘
 * </pre>
 *
 * The description panel only shows when the window is wide enough; the categories scroll when they do not fit. Plain
 * Java so it can be checked on its own.
 */
public final class ConfigLayout {
    public static final int TITLE_Y = 7;
    public static final int TABS_Y = 20;
    public static final int TAB_H = 20;
    /** Top of the body (the darker list background starts 6 above). */
    public static final int HEADER = 48;
    public static final int FOOTER = 32;
    public static final int CATEGORY_H = 18;
    public static final int CATEGORY_STEP = 20;
    public static final int PRESET_H = 16;
    public static final int PANEL_MIN_WIDTH = 560;

    public final int width;
    public final int height;
    public final Rect[] tabs;
    public final Rect sidebar;
    public final Rect search;
    /** Where the category buttons scroll. */
    public final Rect categories;
    public final Rect content;
    public final Rect panel;

    private ConfigLayout(int width, int height, Rect[] tabs, Rect sidebar, Rect search, Rect categories, Rect content,
            Rect panel) {
        this.width = width;
        this.height = height;
        this.tabs = tabs;
        this.sidebar = sidebar;
        this.search = search;
        this.categories = categories;
        this.content = content;
        this.panel = panel;
    }

    /**
     * @param sidebar whether the tab has the sidebar and the description panel (the option tabs), or only content (the
     *                tools)
     */
    public static ConfigLayout of(int width, int height, int tabCount, boolean sidebar) {
        int tabW = EditorLayout.clamp((width - 16 - (tabCount - 1) * 2) / tabCount, 50, 110);
        int tabsLeft = width / 2 - (tabW * tabCount + (tabCount - 1) * 2) / 2;
        Rect[] tabs = new Rect[tabCount];
        for (int i = 0; i < tabCount; i++) {
            tabs[i] = new Rect(tabsLeft + i * (tabW + 2), TABS_Y, tabW, TAB_H);
        }
        int bottom = bodyBottom(height);
        if (!sidebar) {
            return new ConfigLayout(width, height, tabs, Rect.EMPTY, Rect.EMPTY, Rect.EMPTY,
                    Rect.of(12, HEADER, width - 12, bottom), Rect.EMPTY);
        }
        int sideW = EditorLayout.clamp(width * 22 / 100, 96, 140);
        Rect side = Rect.of(8, HEADER, 8 + sideW, bottom);
        Rect search = new Rect(side.x() + 1, HEADER, side.w() - 2, 16);
        Rect categories = Rect.of(side.x(), HEADER + 22, side.right(), bottom);
        Rect panel = Rect.EMPTY;
        int contentRight = width - 8;
        if (width >= PANEL_MIN_WIDTH) {
            int panelW = EditorLayout.clamp(width * 24 / 100, 150, 210);
            panel = Rect.of(width - 8 - panelW, HEADER, width - 8, bottom);
            contentRight = panel.x() - 8;
        }
        Rect content = Rect.of(side.right() + 12, HEADER, contentRight, bottom);
        return new ConfigLayout(width, height, tabs, side, search, categories, content, panel);
    }

    public static int footerTop(int height) {
        return height - FOOTER;
    }

    /** The bottom of the body, 4 pixels over the footer. */
    public static int bodyBottom(int height) {
        return footerTop(height) - 4;
    }

    /** The heading of the content and the line under it. */
    public int headingY() {
        return content.y();
    }

    public int noteY() {
        return content.y() + 11;
    }

    /** The label "Presets:" and the preset buttons after it, wrapped over as many rows as they need. */
    public Rect[] presets(int labelWidth, int[] widths) {
        Rect[] out = new Rect[widths.length];
        int left = content.x() + labelWidth + 6;
        int x = left;
        int y = content.y() + 24;
        for (int i = 0; i < widths.length; i++) {
            int w = Math.min(widths[i], content.right() - left);
            if (x > left && x + w > content.right()) {
                x = left;
                y += PRESET_H + 2;
            }
            out[i] = new Rect(x, y, w, PRESET_H);
            x += w + 2;
        }
        return out;
    }

    /** The preset icon {@code index} of {@code count}, at the right end of the heading line. */
    public Rect presetIcon(int index, int count) {
        return new Rect(content.right() - (count - index) * 20 + 2, content.y() - 7, 18, 18);
    }

    /** The option list: under the presets (or the note, when the tab has none). */
    public Rect list(Rect[] presets) {
        int top = EditorLayout.bottomOf(presets, content.y() + 12) + 2;
        return Rect.of(content.x() - 4, top, content.right() + 4, content.bottom());
    }

    /** The category buttons that show from a scroll position (in buttons). */
    public int visibleCategories() {
        return Math.max(1, (categories.h() + 2) / CATEGORY_STEP);
    }

    public Rect category(int index, int scroll, boolean scrolls) {
        int w = categories.w() - (scrolls ? 5 : 0);
        return new Rect(categories.x(), categories.y() + (index - scroll) * CATEGORY_STEP, w, CATEGORY_H);
    }

    // --------------------------------------------------------------------------------------------
    // Tools tab
    // --------------------------------------------------------------------------------------------

    /** A card of the tools tab: its button and the description under it. */
    public record Card(Rect frame, Rect button, Rect text) {
    }

    public static final int CARD_H = 60;
    public static final int SECTION_H = 16;

    /** How many columns of cards fit. */
    public int toolColumns() {
        return content.w() >= 640 ? 3 : content.w() >= 380 ? 2 : 1;
    }

    public int cardWidth() {
        int columns = toolColumns();
        return Math.min(230, (content.w() - (columns - 1) * 8) / columns);
    }

    /**
     * The cards of the tools tab, in sections (each starts a new row under its title). {@code sections} holds the
     * number of cards of each section; the y of the titles go in {@code titles}. Scrolled up by {@code scroll} pixels.
     */
    public Card[] cards(int[] sections, int[] titles, int scroll) {
        int columns = toolColumns();
        int cardW = cardWidth();
        int gridW = cardW * columns + (columns - 1) * 8;
        int left = content.x() + (content.w() - gridW) / 2;
        int total = 0;
        for (int count : sections) {
            total += count;
        }
        Card[] out = new Card[total];
        int y = content.y() + 2 - scroll;
        int index = 0;
        for (int s = 0; s < sections.length; s++) {
            titles[s] = y;
            y += SECTION_H;
            for (int i = 0; i < sections[s]; i++) {
                int x = left + (i % columns) * (cardW + 8);
                int top = y + (i / columns) * (CARD_H + 6);
                Rect frame = new Rect(x, top, cardW, CARD_H);
                Rect button = new Rect(x + 3, top + 3, cardW - 6, 20);
                Rect text = Rect.of(x + 5, top + 26, x + cardW - 5, top + CARD_H - 2);
                out[index++] = new Card(frame, button, text);
            }
            int rows = (sections[s] + columns - 1) / columns;
            y += rows * (CARD_H + 6) + 4;
        }
        return out;
    }

    /** The height of all the cards and titles, for the scroll. */
    public int cardsHeight(int[] sections) {
        int columns = toolColumns();
        int y = 2;
        for (int count : sections) {
            y += SECTION_H + (count + columns - 1) / columns * (CARD_H + 6) + 4;
        }
        return y;
    }

    // --------------------------------------------------------------------------------------------
    // Footer
    // --------------------------------------------------------------------------------------------

    public EditorLayout.Footer footer(int[] left, int[] right) {
        // The footer of the config is 32 tall (the editors' 26): the buttons are centered in it, as in the vanilla
        // option screens.
        return EditorLayout.footer(width, height - (FOOTER - EditorLayout.FOOTER_H) / 2, left, right);
    }
}
