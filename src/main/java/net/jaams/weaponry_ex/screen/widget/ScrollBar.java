package net.jaams.weaponry_ex.screen.widget;

import net.jaams.weaponry_ex.screen.layout.Rect;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * A scroll bar drawn like the vanilla lists' (black track, gray thumb with a light edge), a little narrower, at the right
 * edge of a list. It is clicked (the thumb jumps there) and dragged as well as scrolled with the wheel by its owner,
 * which reads {@link #offset()} in pixels.
 *
 * <pre>
 * bar.update(list, contentHeight, list.h());  // every frame, before drawing the list
 * bar.render(graphics);
 * mouseClicked: if (bar.mouseClicked(x, y, button)) ...   mouseDragged: bar.mouseDragged(y)   mouseReleased: bar.release()
 * </pre>
 */
@OnlyIn(Dist.CLIENT)
public final class ScrollBar {
    public static final int WIDTH = 4;

    private int x;
    private int top;
    private int height;
    private int content;
    private int view;
    private int offset;
    private boolean dragging;
    private double grab;

    /** Places the bar at the right edge of the list and says how tall its content is and how much of it shows. */
    public void update(Rect list, int contentHeight, int viewHeight) {
        x = list.right() - WIDTH - 1;
        top = list.y() + 1;
        height = Math.max(0, list.h() - 2);
        content = contentHeight;
        view = viewHeight;
        offset = Mth.clamp(offset, 0, max());
    }

    public boolean scrolls() {
        return content > view && height > 4;
    }

    /**
     * Where the rows of the list end: before the bar and a gap of two pixels when it shows, else at the list's own
     * right edge minus {@code inset}. Rows, highlights and icons drawn up to here never run under the bar. Call it after
     * {@link #update}.
     */
    public int contentRight(Rect list, int inset) {
        return scrolls() ? x - 2 : list.right() - inset;
    }

    public int max() {
        return Math.max(0, content - view);
    }

    public int offset() {
        return offset;
    }

    public void setOffset(int value) {
        offset = Mth.clamp(value, 0, max());
    }

    /** Scrolls by a number of pixels (negative: up). */
    public void scroll(int pixels) {
        setOffset(offset + pixels);
    }

    private int thumbHeight() {
        return Mth.clamp(height * view / Math.max(1, content), 8, height);
    }

    private int thumbY() {
        return top + (height - thumbHeight()) * offset / Math.max(1, max());
    }

    public void render(GuiGraphics graphics) {
        if (!scrolls()) {
            return;
        }
        int thumb = thumbHeight();
        int y = thumbY();
        graphics.fill(x, top, x + WIDTH, top + height, 0xFF000000);
        graphics.fill(x, y, x + WIDTH, y + thumb, 0xFF808080);
        graphics.fill(x, y, x + WIDTH - 1, y + thumb - 1, 0xFFC0C0C0);
    }

    /** A click on the bar: on the thumb it grabs it; elsewhere the thumb jumps under the mouse. */
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0 || !scrolls() || mouseX < x - 1 || mouseX > x + WIDTH + 1 || mouseY < top || mouseY > top + height) {
            return false;
        }
        int y = thumbY();
        if (mouseY >= y && mouseY < y + thumbHeight()) {
            grab = mouseY - y;
        } else {
            grab = thumbHeight() / 2.0D;
            moveTo(mouseY);
        }
        dragging = true;
        return true;
    }

    /** Moves the thumb with the mouse while it is held; false when the bar is not being dragged. */
    public boolean mouseDragged(double mouseY) {
        if (!dragging) {
            return false;
        }
        moveTo(mouseY);
        return true;
    }

    public void release() {
        dragging = false;
    }

    public boolean dragging() {
        return dragging;
    }

    private void moveTo(double mouseY) {
        int room = Math.max(1, height - thumbHeight());
        setOffset((int) Math.round((mouseY - grab - top) / room * max()));
    }
}
