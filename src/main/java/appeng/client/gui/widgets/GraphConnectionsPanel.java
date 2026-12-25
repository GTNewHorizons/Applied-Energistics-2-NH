package appeng.client.gui.widgets;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.AEBaseGui;
import appeng.client.gui.widgets.GuiCraftingDependencyGraph.Edge;
import appeng.client.gui.widgets.GuiCraftingDependencyGraph.Node;
import appeng.core.localization.ColorUtils;
import appeng.core.localization.GuiText;

/** Lists the direct neighbors of the selected crafting card in viewport coordinates. */
final class GraphConnectionsPanel extends Gui {

    private static final int HEADER = 19, ROW = 18;
    final GuiScrollbar scrollbar = new GuiScrollbar();
    int left;
    private int top, width, visibleRows, rows;

    void reset() {
        width = 0;
        scrollbar.release();
        scrollbar.setCurrentScroll(0);
    }

    private int listTop() {
        return top + HEADER;
    }

    private int bottom() {
        return listTop() + visibleRows * ROW + 2;
    }

    boolean contains(int x, int y) {
        return width > 0 && x >= left && x < left + width && y >= top && y < bottom();
    }

    boolean onClose(int x, int y) {
        return x >= left + width - HEADER && y < listTop();
    }

    boolean onScrollbar(int x, int y) {
        return visibleRows > 0 && rows > visibleRows && scrollbar.contains(x, y);
    }

    private int suppliesHeader(Node node) {
        return node.in.isEmpty() ? 0 : node.in.size() + 1;
    }

    private Edge edgeAt(Node node, int row) {
        if (row > 0 && row <= node.in.size()) return node.in.get(row - 1);
        int output = row - suppliesHeader(node) - 1;
        return output >= 0 && output < node.out.size() ? node.out.get(output) : null;
    }

    Node neighborAt(Node node, int x, int y) {
        if (y < listTop() || y >= bottom() - 2 || onScrollbar(x, y)) return null;
        int row = scrollbar.getCurrentScroll() + (y - listTop()) / ROW;
        Edge edge = edgeAt(node, row);
        if (edge == null) return null;
        Node neighbor = edge.from == node ? edge.to : edge.from;
        return neighbor.stack == null ? null : neighbor;
    }

    void draw(AEBaseGui gui, Node node, int viewportWidth, int viewportHeight, boolean planning, int mx, int my) {
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        width = Math.min(196, viewportWidth / 2);
        left = GuiCraftingDependencyGraph.LEFT + viewportWidth - width - 3;
        top = GuiCraftingDependencyGraph.TOP + (planning ? 25 : 3);
        rows = suppliesHeader(node) + (node.out.isEmpty() ? 0 : node.out.size() + 1);
        int capacity = (GuiCraftingDependencyGraph.TOP + viewportHeight - listTop() - 5) / ROW;
        visibleRows = Math.min(Math.max(1, rows), Math.max(0, capacity));
        scrollbar.setRange(0, rows - visibleRows, 1);
        int right = left + width;
        boolean scrollable = rows > visibleRows && visibleRows > 0;
        int textRight = right - (scrollable ? 18 : 5);
        // Reset depth inside the panel so graph items cannot show through the background or icons
        GL11.glPushAttrib(GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_VIEWPORT_BIT);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_ALWAYS);
        GL11.glDepthMask(true);
        GL11.glDepthRange(1, 1);
        GL11.glColor4f(1, 1, 1, 1);
        gui.bindTexture(GuiCraftingDependencyGraph.TEXTURE);
        // The 57 px texture splits into thirds, so the header keeps its 19 px height
        gui.drawTextured9PatchRect(left, top, width, bottom() - top, 96, 0, 27, 57);
        GL11.glPopAttrib();
        String title = node.stack.getDisplayName();
        int textColor = ColorUtils.craftingGraphText.getColor();
        int mutedColor = ColorUtils.craftingGraphMutedText.getColor();
        int accentColor = ColorUtils.craftingGraphAccent.getColor();
        font.drawString(font.trimStringToWidth(title, width - HEADER - 7), left + 5, top + 5, textColor);
        boolean closeHovered = contains(mx, my) && onClose(mx, my);
        font.drawString(
                "×",
                right - 13,
                top + 5,
                closeHovered ? accentColor : ColorUtils.craftingGraphCloseText.getColor());
        if (rows == 0 && visibleRows > 0) {
            font.drawString(GuiText.GraphNoConnections.getLocal(), left + 5, listTop() + 5, mutedColor);
        }
        String tooltip = null;
        for (int i = 0; i < visibleRows && rows > 0; i++) {
            int row = scrollbar.getCurrentScroll() + i;
            int y = listTop() + i * ROW;
            Edge edge = edgeAt(node, row);
            if (edge == null) {
                GuiText heading = row == suppliesHeader(node) ? GuiText.GraphSuppliesTo : GuiText.GraphReceivesFrom;
                font.drawString(heading.getLocal(), left + 5, y + 5, accentColor);
                continue;
            }
            Node neighbor = edge.from == node ? edge.to : edge.from;
            if (neighbor.stack == null) continue;
            boolean hovered = mx >= left + 1 && mx < textRight + 3 && my >= y && my < y + ROW;
            if (hovered) drawRect(left + 1, y, textRight + 3, y + ROW, ColorUtils.craftingGraphRowHover.getColor());
            neighbor.drawIcon(gui, left + 3, y + 1);
            String name = neighbor.stack.getDisplayName();
            int nameRight = textRight;
            if (!edge.product && edge.from.stack != null) {
                String amount = edge.from.shortAmount(edge.remaining);
                int amountX = textRight - font.getStringWidth(amount);
                font.drawString(amount, amountX, y + 5, mutedColor);
                nameRight = amountX - 4;
            }
            font.drawString(
                    font.trimStringToWidth(name, Math.max(0, nameRight - left - 22)),
                    left + 22,
                    y + 5,
                    textColor);
            if (hovered) {
                tooltip = name;
                if (!edge.product && edge.from.stack != null) {
                    tooltip += "\n" + GuiText.GraphConnectionDemand
                            .getLocal(edge.from.exactAmount(edge.remaining), edge.from.stack.getDisplayName());
                }
            }
        }
        if (scrollable) {
            scrollbar.setLeft(right - 14).setTop(listTop()).setHeight(visibleRows * ROW);
            drawRect(
                    scrollbar.getLeft(),
                    listTop(),
                    right - 2,
                    bottom() - 2,
                    ColorUtils.craftingGraphScrollbarTrack.getColor());
            scrollbar.draw(gui);
        }
        if (contains(mx, my) && my < listTop() && !onClose(mx, my) && font.getStringWidth(title) > width - HEADER - 7)
            tooltip = title;
        if (tooltip != null) gui.drawTooltip(mx + 10, my, tooltip);
    }
}
