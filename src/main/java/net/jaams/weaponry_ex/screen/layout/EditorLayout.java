package net.jaams.weaponry_ex.screen.layout;

/**
 * The frame every editor shares, worked out from the size of the window so nothing overlaps at any GUI scale:
 *
 * <pre>
 *  source of the data          Title                       [{ } JSON]   ← header (0..22)
 *  [toolbar over the side and the center ................] [form head]  ← toolbar row (24..40)
 *  ┌ side ──┐ ┌ center (3D view, canvas) ┐ ┌ form, or JSON ┐
 *  │        │ │                          │ │ rows, scroll  │   ← body (44..footer - 6)
 *  └────────┘ └──────────────────────────┘ └───────────────┘
 *  [Back] status text ...                         [Action] [Primary]   ← footer
 * </pre>
 *
 * The JSON panel, when open, takes the place of the form (the column of fields and buttons on the right), never the
 * center's: the preview and the code are seen together. Columns shrink toward their minimum widths when the window
 * is narrow; when even then the center would be too small, it hands its room to the column on the right. Plain Java
 * (no game classes) so it can be checked on its own.
 */
public final class EditorLayout {
    public static final int MARGIN = 6;
    public static final int GAP = 6;
    /** Between buttons of one row. */
    public static final int BUTTON_GAP = 4;
    public static final int HEADER_H = 22;
    public static final int TITLE_Y = 8;
    public static final int TOOLBAR_Y = 24;
    public static final int TOOLBAR_H = 18;
    public static final int BODY_TOP = TOOLBAR_Y + TOOLBAR_H + 4;
    public static final int FOOTER_H = 26;
    public static final int BUTTON_H = 20;
    /** A row of a form: a control of {@link #CONTROL_H} and a gap. */
    public static final int ROW = 20;
    public static final int CONTROL_H = 18;
    public static final int JSON_MIN = 150;
    /** The JSON switch in the header. */
    public static final int JSON_TOGGLE_W = 70;
    /**
     * The least the center (the preview) keeps on a small window: the columns on its sides give room below their own
     * minimums before it shrinks past this. It is never hidden.
     */
    public static final int CENTER_FLOOR = 90;
    /** The least a side column and a form keep when the center needs their room. */
    public static final int SIDE_FLOOR = 52;
    public static final int FORM_FLOOR = 104;

    /** What an editor asks of its columns; a side or form width of 0 means the editor has no such column. */
    public record Spec(int sideWant, int sideMin, int formWant, int formMin, int centerMin) {
    }

    public final int width;
    public final int height;
    public final Rect side;
    public final Rect center;
    public final Rect json;
    public final Rect form;

    private EditorLayout(int width, int height, Rect side, Rect center, Rect json, Rect form) {
        this.width = width;
        this.height = height;
        this.side = side;
        this.center = center;
        this.json = json;
        this.form = form;
    }

    public static int footerTop(int height) {
        return height - FOOTER_H;
    }

    public static int bodyBottom(int height) {
        return footerTop(height) - GAP;
    }

    /** The JSON panel's width when there is room for it. */
    public static int jsonWant(int width) {
        return clamp(width * 30 / 100, 170, 300);
    }

    public static EditorLayout of(int width, int height, Spec spec, boolean jsonOpen) {
        int top = BODY_TOP;
        int bottom = Math.max(top + 1, bodyBottom(height));
        int avail = width - 2 * MARGIN;
        int side = spec.sideWant();
        // The JSON panel stands in the form's column, a little wider when there is room for code.
        boolean json = jsonOpen;
        int form = json ? Math.max(spec.formWant(), jsonWant(width)) : spec.formWant();
        int formMin = json ? Math.max(spec.formMin(), JSON_MIN) : spec.formMin();
        int columns = (side > 0 ? 1 : 0) + (form > 0 ? 1 : 0) + 1;
        int gaps = (columns - 1) * GAP;

        // Narrow window: the side columns give up room first, down to their minimum.
        int overflow = side + form + spec.centerMin() + gaps - avail;
        if (overflow > 0) {
            int sideSlack = Math.max(0, side - spec.sideMin());
            int formSlack = Math.max(0, form - formMin);
            int slack = sideSlack + formSlack;
            int take = Math.min(overflow, slack);
            if (slack > 0) {
                int fromSide = Math.round(take * (float) sideSlack / slack);
                side -= fromSide;
                form -= take - fromSide;
            }
        }
        int center = avail - side - form - gaps;
        // A small window: the preview stays, the columns beside it give it room below their own minimums.
        int floor = Math.min(spec.centerMin(), Math.max(CENTER_FLOOR, avail / 4));
        if (center < floor) {
            int need = floor - center;
            int sideRoom = side > 0 ? Math.max(0, side - SIDE_FLOOR) : 0;
            int formRoom = form > 0 ? Math.max(0, form - FORM_FLOOR) : 0;
            int room = sideRoom + formRoom;
            int take = Math.min(need, room);
            if (room > 0) {
                int fromSide = Math.round(take * (float) sideRoom / room);
                side -= fromSide;
                form -= take - fromSide;
            }
            center = avail - side - form - gaps;
        }
        boolean centerShown = center > 0;
        if (!centerShown) {
            center = 0;
        }

        int x = MARGIN;
        Rect sideRect = Rect.EMPTY;
        if (side > 0) {
            sideRect = Rect.of(x, top, x + side, bottom);
            x += side + GAP;
        }
        Rect centerRect = Rect.EMPTY;
        if (centerShown) {
            centerRect = Rect.of(x, top, x + center, bottom);
            x += center + GAP;
        }
        Rect right = form > 0 ? Rect.of(width - MARGIN - form, top, width - MARGIN, bottom) : Rect.EMPTY;
        if (json && right.isEmpty()) {
            // An editor without a form: the code takes the right third.
            int w = jsonWant(width);
            right = Rect.of(width - MARGIN - w, top, width - MARGIN, bottom);
        }
        return json ? new EditorLayout(width, height, sideRect, centerRect, right, Rect.EMPTY)
                : new EditorLayout(width, height, sideRect, centerRect, Rect.EMPTY, right);
    }

    public int footerTop() {
        return footerTop(height);
    }

    /** The column on the right: the form, or the JSON panel standing in for it. */
    public Rect right() {
        return form.isEmpty() ? json : form;
    }

    /** The toolbar row over the side and the center (everything left of the column on the right). */
    public Rect toolbar() {
        int left = MARGIN;
        Rect column = right();
        int right = column.isEmpty() ? width - MARGIN : column.x() - GAP;
        return Rect.of(left, TOOLBAR_Y, right, TOOLBAR_Y + TOOLBAR_H);
    }

    /** The toolbar cell over one column. */
    public static Rect over(Rect column) {
        return new Rect(column.x(), TOOLBAR_Y, column.w(), TOOLBAR_H);
    }

    /** Where the header shows where the data comes from: left of the title. */
    public static Rect headerLeft(int width, int titleWidth) {
        return Rect.of(MARGIN + 1, TITLE_Y, width / 2 - titleWidth / 2 - 8, TITLE_Y + 9);
    }

    public static Rect jsonToggle(int width) {
        return new Rect(width - MARGIN - JSON_TOGGLE_W, 2, JSON_TOGGLE_W, TOOLBAR_H);
    }

    // --------------------------------------------------------------------------------------------
    // Rows of controls
    // --------------------------------------------------------------------------------------------

    /**
     * Splits a row into cells: a positive spec is a width, a negative one a share of what is left (-1, -2...). Fixed
     * widths are kept while they fit, and only shrink (all together) when they alone are wider than the row.
     */
    public static Rect[] split(Rect row, int gap, int... specs) {
        int n = specs.length;
        Rect[] out = new Rect[n];
        if (n == 0) {
            return out;
        }
        int avail = Math.max(0, row.w() - gap * (n - 1));
        int fixed = 0;
        int weights = 0;
        for (int spec : specs) {
            if (spec > 0) {
                fixed += spec;
            } else {
                weights += -spec;
            }
        }
        double scale = fixed > avail ? avail / (double) fixed : 1.0D;
        int[] widths = new int[n];
        int used = 0;
        for (int i = 0; i < n; i++) {
            if (specs[i] > 0) {
                widths[i] = (int) Math.floor(specs[i] * scale);
                used += widths[i];
            }
        }
        int rest = Math.max(0, avail - used);
        int given = 0;
        int lastFlexible = -1;
        for (int i = 0; i < n; i++) {
            if (specs[i] <= 0 && weights > 0) {
                widths[i] = rest * -specs[i] / weights;
                given += widths[i];
                lastFlexible = i;
            }
        }
        if (lastFlexible >= 0) {
            widths[lastFlexible] += rest - given;
        }
        int x = row.x();
        for (int i = 0; i < n; i++) {
            out[i] = new Rect(x, row.y(), widths[i], row.h());
            x += widths[i] + gap;
        }
        return out;
    }

    /**
     * {@code count} cells of the same width, as many in a row as keep each at least {@code minWidth}; the rest wrap to
     * the next rows. The last cell's bottom is where the next thing goes.
     */
    public static Rect[] grid(Rect area, int count, int minWidth, int height, int gap) {
        Rect[] out = new Rect[count];
        if (count == 0) {
            return out;
        }
        int perRow = clamp((area.w() + gap) / (minWidth + gap), 1, count);
        int rows = (count + perRow - 1) / perRow;
        perRow = (count + rows - 1) / rows; // even rows: 4 + 3 rather than 6 + 1
        int cell = (area.w() - gap * (perRow - 1)) / perRow;
        for (int i = 0; i < count; i++) {
            int column = i % perRow;
            int row = i / perRow;
            int x = area.x() + column * (cell + gap);
            // The last cell of a row takes the pixels the division left over.
            int w = column == perRow - 1 ? area.right() - x : cell;
            out[i] = new Rect(x, area.y() + row * (height + 2), w, height);
        }
        return out;
    }

    /** The bottom of a set of cells (the area's top when there are none). */
    public static int bottomOf(Rect[] cells, int fallback) {
        int bottom = fallback;
        for (Rect cell : cells) {
            bottom = Math.max(bottom, cell.bottom());
        }
        return bottom;
    }

    // --------------------------------------------------------------------------------------------
    // Footer
    // --------------------------------------------------------------------------------------------

    /** The buttons of the footer, left and right, and the room between them for a status text (may be empty). */
    public record Footer(Rect[] left, Rect[] right, Rect status) {
    }

    /**
     * The footer: {@code left} buttons from the left edge, {@code right} ones against the right edge (the last one is
     * the main action), all {@link #BUTTON_H} tall. When they do not fit, all of them shrink together.
     */
    public static Footer footer(int width, int height, int[] left, int[] right) {
        int y = footerTop(height) + (FOOTER_H - BUTTON_H) / 2;
        int avail = width - 2 * MARGIN;
        int total = 0;
        for (int w : left) {
            total += w;
        }
        for (int w : right) {
            total += w;
        }
        int gaps = Math.max(0, left.length - 1) * BUTTON_GAP + Math.max(0, right.length - 1) * BUTTON_GAP
                + (left.length > 0 && right.length > 0 ? 2 * GAP : 0);
        double scale = total + gaps > avail && total > 0 ? Math.max(0.0D, (avail - gaps) / (double) total) : 1.0D;
        Rect[] leftRects = new Rect[left.length];
        int x = MARGIN;
        for (int i = 0; i < left.length; i++) {
            int w = Math.max(20, (int) Math.floor(left[i] * scale));
            leftRects[i] = new Rect(x, y, w, BUTTON_H);
            x += w + BUTTON_GAP;
        }
        int leftEnd = left.length > 0 ? leftRects[left.length - 1].right() : MARGIN - GAP;
        Rect[] rightRects = new Rect[right.length];
        int rx = width - MARGIN;
        for (int i = right.length - 1; i >= 0; i--) {
            int w = Math.max(20, (int) Math.floor(right[i] * scale));
            rx -= w;
            rightRects[i] = new Rect(rx, y, w, BUTTON_H);
            rx -= BUTTON_GAP;
        }
        int rightStart = right.length > 0 ? rightRects[0].x() : width - MARGIN + GAP;
        Rect status = Rect.of(leftEnd + GAP, y + 6, rightStart - GAP, y + 15);
        if (status.w() < 24) {
            status = Rect.EMPTY;
        }
        return new Footer(leftRects, rightRects, status);
    }

    /** The width a button wants for a text of {@code textWidth}: padding, at least {@code min}. */
    public static int buttonWidth(int textWidth, int min) {
        return Math.max(min, textWidth + 16);
    }

    // --------------------------------------------------------------------------------------------
    // Forms
    // --------------------------------------------------------------------------------------------

    /** The rows of a form that show from a scroll position, and its scroll bar when it has more. */
    public record FormSlice(int first, int visible, int total, Rect rows, Rect bar, Rect thumb) {
        public boolean scrolls() {
            return total > visible;
        }

        public int maxScroll() {
            return Math.max(0, total - visible);
        }

        /** The place of the {@code i}-th shown row. */
        public Rect row(int i) {
            return new Rect(rows.x(), rows.y() + i * ROW, rows.w(), CONTROL_H);
        }
    }

    public static FormSlice form(Rect area, int total, int scroll) {
        int visible = Math.max(1, area.h() / ROW);
        int first = clamp(scroll, 0, Math.max(0, total - visible));
        boolean scrolls = total > visible;
        Rect rows = scrolls ? area.shrinkRight(6) : area;
        Rect bar = Rect.EMPTY;
        Rect thumb = Rect.EMPTY;
        if (scrolls) {
            int barH = Math.min(area.h(), visible * ROW) - 2;
            bar = new Rect(area.right() - 3, area.y(), 3, barH);
            int thumbH = Math.max(8, barH * visible / total);
            int thumbY = area.y() + (barH - thumbH) * first / Math.max(1, total - visible);
            thumb = new Rect(bar.x(), thumbY, 3, thumbH);
        }
        return new FormSlice(first, Math.min(visible, total - first), total, rows, bar, thumb);
    }

    public static int clamp(int value, int min, int max) {
        return value < min ? min : Math.min(value, max);
    }
}
