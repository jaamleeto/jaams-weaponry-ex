package net.jaams.weaponry_ex.screen.layout;

/**
 * A rectangle of a screen in GUI pixels. Plain Java on purpose (no game classes), so the layout of every screen can be
 * worked out, and checked, apart from the widgets that end up in it.
 */
public record Rect(int x, int y, int w, int h) {
    public static final Rect EMPTY = new Rect(0, 0, 0, 0);

    public Rect {
        w = Math.max(0, w);
        h = Math.max(0, h);
    }

    public static Rect of(int left, int top, int right, int bottom) {
        return new Rect(left, top, right - left, bottom - top);
    }

    public int right() {
        return x + w;
    }

    public int bottom() {
        return y + h;
    }

    public boolean isEmpty() {
        return w <= 0 || h <= 0;
    }

    public boolean contains(double px, double py) {
        return !isEmpty() && px >= x && px < x + w && py >= y && py < y + h;
    }

    /** Whether the two share at least one pixel. */
    public boolean overlaps(Rect other) {
        return !isEmpty() && !other.isEmpty() && x < other.right() && other.x < right() && y < other.bottom()
                && other.y < bottom();
    }

    public Rect inset(int amount) {
        return new Rect(x + amount, y + amount, w - 2 * amount, h - 2 * amount);
    }

    /** The first {@code height} pixels. */
    public Rect top(int height) {
        return new Rect(x, y, w, Math.min(h, height));
    }

    /** The last {@code height} pixels. */
    public Rect bottomPart(int height) {
        int part = Math.min(h, height);
        return new Rect(x, bottom() - part, w, part);
    }

    /** What is left under the first {@code height} pixels and a gap. */
    public Rect below(int height, int gap) {
        return new Rect(x, y + height + gap, w, h - height - gap);
    }

    /** What is left above the last {@code height} pixels and a gap. */
    public Rect above(int height, int gap) {
        return new Rect(x, y, w, h - height - gap);
    }

    public Rect withWidth(int width) {
        return new Rect(x, y, width, h);
    }

    public Rect shrinkRight(int amount) {
        return new Rect(x, y, w - amount, h);
    }
}
