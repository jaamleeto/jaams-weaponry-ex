package net.jaams.weaponry_ex.screen.editor;

import java.util.ArrayList;
import java.util.List;

import net.jaams.weaponry_ex.diag.TierIssue;
import net.jaams.weaponry_ex.screen.Vanilla;
import net.jaams.weaponry_ex.screen.layout.EditorLayout;
import net.jaams.weaponry_ex.screen.layout.Rect;
import net.jaams.weaponry_ex.screen.widget.IconButton;
import net.jaams.weaponry_ex.screen.widget.ScrollBar;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * The issues the loader finds in definitions (the same checks it runs when the game starts), by file: errors first,
 * then warnings, then notes. Each with its icon, its whole text wrapped (never cut).
 */
@OnlyIn(Dist.CLIENT)
public final class ProblemsScreen extends Screen {

    /** The issues of one file. */
    public record Group(String name, List<TierIssue> issues) {
    }

    private record Line(FormattedCharSequence text, int color, String icon, boolean heading) {
    }

    private final Screen parent;
    private final List<Group> groups;
    private final List<Line> lines = new ArrayList<>();
    private final ScrollBar bar = new ScrollBar();
    private Rect list = Rect.EMPTY;

    public ProblemsScreen(Screen parent, Component title, List<Group> groups) {
        super(title);
        this.parent = parent;
        this.groups = groups;
    }

    @Override
    protected void init() {
        int w = Math.min(420, width - 24);
        int left = (width - w) / 2;
        list = Rect.of(left, EditorLayout.BODY_TOP - 18, left + w, EditorLayout.bodyBottom(height));
        lines.clear();
        int textWidth = w - 30;
        for (Group group : groups) {
            lines.add(new Line(Component.literal(group.name()).withStyle(ChatFormatting.GOLD).getVisualOrderText(),
                    0xFFFFFF, "", true));
            List<TierIssue> sorted = new ArrayList<>(group.issues());
            sorted.sort(java.util.Comparator.comparing(TierIssue::severity));
            if (sorted.isEmpty()) {
                lines.add(new Line(Component.translatable("screen.jaams_weaponry_ex.problems.none").getVisualOrderText(),
                        0x55FF55, "ok", false));
            }
            for (TierIssue issue : sorted) {
                String icon = switch (issue.severity()) {
                    case ERROR -> "error";
                    case WARN -> "warning";
                    case INFO -> "";
                };
                int color = switch (issue.severity()) {
                    case ERROR -> 0xFF7777;
                    case WARN -> 0xFFFF77;
                    case INFO -> 0xA0A0A0;
                };
                boolean first = true;
                for (FormattedCharSequence part : font.split(Component.literal(issue.message()), textWidth)) {
                    lines.add(new Line(part, color, first ? icon : "", false));
                    first = false;
                }
            }
        }
        EditorLayout.Footer footer = EditorLayout.footer(width, height,
                new int[] { EditorLayout.buttonWidth(font.width(CommonComponents.GUI_BACK), 70) }, new int[0]);
        Rect back = footer.left()[0];
        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, b -> onClose())
                .bounds(back.x(), back.y(), back.w(), back.h()).build());
    }

    private int lineHeight(Line line) {
        return line.heading() ? 16 : 11;
    }

    private int contentHeight() {
        return lines.stream().mapToInt(this::lineHeight).sum() + 6;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderDirtBackground(graphics);
        Vanilla.inset(graphics, 0, list.y() - 4, width, EditorLayout.footerTop(height) - 2);
        Vanilla.title(graphics, font, title, width / 2, EditorLayout.TITLE_Y, width - 16);
        Vanilla.box(graphics, list.x(), list.y(), list.right(), list.bottom());
        bar.update(list, contentHeight(), list.h());
        graphics.enableScissor(list.x() + 1, list.y() + 1, list.right() - 1, list.bottom() - 1);
        int y = list.y() + 4 - bar.offset();
        for (Line line : lines) {
            if (y > list.bottom()) {
                break;
            }
            if (y + lineHeight(line) >= list.y()) {
                if (line.heading()) {
                    graphics.drawString(font, line.text(), list.x() + 6, y + 5, line.color(), false);
                } else {
                    if (!line.icon().isEmpty()) {
                        graphics.blit(IconButton.texture(line.icon()), list.x() + 8, y, 10, 10, 0.0F, 0.0F, 16, 16, 16, 16);
                    }
                    graphics.drawString(font, line.text(), list.x() + 22, y + 1, line.color(), false);
                }
            }
            y += lineHeight(line);
        }
        graphics.disableScissor();
        bar.render(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return bar.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return bar.mouseDragged(mouseY) || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        bar.release();
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        bar.scroll((int) (-amount * 22));
        return true;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
