/*
 * Layout and rendering adapted from aaronmahlke's AE2 Lattice (TreeModel and TreeOverlay, a9bc843, MIT)
 */
package appeng.client.gui.widgets;

import java.text.NumberFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.color.ColorResource;

import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.client.gui.AEBaseGui;
import appeng.container.implementations.CraftingCpuEntry;
import appeng.core.AEConfig;
import appeng.core.localization.ColorUtils;
import appeng.core.localization.GuiText;
import appeng.util.Platform;
import appeng.util.ReadableNumberConverter;

/** Draws the compact graph for a crafting plan or a running CPU job. */
public final class GuiCraftingDependencyGraph extends Gui {

    public static final int LEFT = 8;
    public static final int TOP = 19;
    private static final int NODE_W = 120, NODE_H = 30, COL_W = 185, ROW_H = 56;
    static final String TEXTURE = "guis/craftinggraph.png";
    private static final int WINDOW_TEXTURE_SIZE = 96;
    private static final int FLIGHT_MS = 450, ENDPOINT_HOLD_MS = 25, STAGGER_MS = 70, MAX_FLIGHTS = 120;
    private final List<Node> nodes = new ArrayList<>();
    private final List<Flight> flights = new ArrayList<>();
    private Node goal;
    private String goalProgress;
    private float camX, camY, zoom = 1;
    private float minY, maxY, maxX;
    private int byproductLaneY;
    private boolean needFit = true;
    private int dragX, dragY;
    private boolean dragging, panned;
    private int pressX, pressY;
    private int viewportWidth, viewportHeight;
    private Node selected;
    private final GraphConnectionsPanel connections = new GraphConnectionsPanel();
    private int inputDepth = 1, outputDepth = 1;
    private boolean planning;
    private final GuiButton outputDepthButton = new GuiButton(1, LEFT + 3, TOP + 3, 0, 20, "");
    private final GuiButton inputDepthButton = new GuiButton(0, LEFT + 3, TOP + 3, 0, 20, "");

    public static final class Node {

        public final IAEStack<?> stack;
        private final ItemStack itemIcon;
        public boolean pattern, multiplePatterns, separateOutput;
        private boolean highlighted;
        private boolean external, byproduct;
        private long planned, available, missing, emitted, requested;
        public long runsRemaining;
        private final List<String> recipeDetails = new ArrayList<>();
        public long pushes;
        public long returns;
        long receivedAt;
        final List<Edge> in = new ArrayList<>(), out = new ArrayList<>();
        int rank, x, y;
        int visit, nextInput;
        float desired;
        String label;
        private CraftingCpuEntry displayedEntry;
        private boolean statusDirty = true;
        private String firstLine, secondLine;
        private ColorResource background, firstColor, secondColor;

        Node(NBTTagCompound tag) {
            stack = Platform.readStackNBT(tag);
            itemIcon = stack instanceof IAEItemStack item ? item.getItemStack() : null;
        }

        void drawIcon(AEBaseGui gui, int x, int y) {
            if (itemIcon != null) {
                gui.drawItem(x, y, itemIcon);
            } else {
                GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
                stack.drawInGui(Minecraft.getMinecraft(), x, y);
                GL11.glPopAttrib();
            }
        }

        private void readDefinition(NBTTagCompound tag) {
            pattern = tag.getBoolean("pattern");
            external = tag.getBoolean("external");
            multiplePatterns = tag.getBoolean("multiplePatterns");
            separateOutput = tag.getBoolean("separateOutput");
            planned = tag.getLong("planned");
            available = tag.getLong("available");
            missing = tag.getLong("missing");
            emitted = tag.getLong("emitted");
            recipeDetails.clear();
            if (pattern) {
                addRecipeLine(recipeDetails, GuiText.GraphInputs, tag.getTagList("inputs", 10));
                addRecipeLine(recipeDetails, GuiText.GraphOutputs, tag.getTagList("outputs", 10));
            }
        }

        public CraftingCpuEntry statusEntry(Map<IAEStack<?>, CraftingCpuEntry> entries) {
            return separateOutput || external ? null : entries.get(stack);
        }

        public boolean isByproduct() {
            return byproduct;
        }

        public String exactAmount(long amount) {
            return NumberFormat.getIntegerInstance().format(amount) + (stack.isFluid() ? " mB" : "");
        }

        String shortAmount(long amount) {
            return ReadableNumberConverter.INSTANCE.toWideReadableForm(amount) + (stack.isFluid() ? " mB" : "");
        }

        public void addDetails(List<String> lines) {
            if (byproduct) lines.add(GuiText.GraphByproduct.getLocal());
            if (multiplePatterns) lines.add(GuiText.GraphPatternConflict.getLocal());
            lines.addAll(recipeDetails);
            if (requested > 0) lines.add(GuiText.GraphRequested.getLocal(exactAmount(requested)));
            if (planned > 0) lines.add(GuiText.ToCraft.getLocal() + ": " + exactAmount(planned));
            if (available > 0) lines.add(GuiText.FromStorage.getLocal() + ": " + exactAmount(available));
            if (missing > 0) lines.add(GuiText.Missing.getLocal() + ": " + exactAmount(missing));
            if (emitted > 0) lines.add(GuiText.GraphEmitted.getLocal() + ": " + exactAmount(emitted));
        }

        private static void addRecipeLine(List<String> lines, GuiText title, NBTTagList stacks) {
            for (int i = 0; i < stacks.tagCount(); i++) {
                IAEStack<?> stack = Platform.readStackNBT(stacks.getCompoundTagAt(i));
                if (stack == null) continue;
                lines.add(
                        title.getLocal(stack.getStackSize() + (stack.isFluid() ? " mB" : ""), stack.getDisplayName()));
            }
        }

        Edge edgeTo(Node target) {
            for (Edge edge : out) {
                if (edge.to == target) return edge;
            }
            Edge edge = new Edge(this, target);
            out.add(edge);
            target.in.add(edge);
            return edge;
        }
    }

    /** Draws the window around the graph, including the frame and canvas behind it. */
    public static void drawWindow(AEBaseGui gui, int x, int y, int width, int height) {
        gui.bindTexture(TEXTURE);
        gui.drawTextured9PatchRect(x, y, width, height, 0, 0, WINDOW_TEXTURE_SIZE, WINDOW_TEXTURE_SIZE);
    }

    /** Places the footer buttons in an evenly spaced row, starting at the left edge of the graph. */
    public static void alignFooter(int guiLeft, GuiButton... buttons) {
        int x = guiLeft + LEFT;
        for (GuiButton button : buttons) {
            button.xPosition = x;
            x += button.width + 2;
        }
    }

    public void reset() {
        nodes.clear();
        flights.clear();
        goal = null;
        selected = null;
        connections.reset();
        planning = false;
        goalProgress = null;
        needFit = true;
        dragging = false;
    }

    public void apply(NBTTagCompound data) {
        boolean full = data.getBoolean("full");
        boolean baseline = full && (!data.getBoolean("continuation") || nodes.isEmpty());
        if (baseline) reset();
        else if (!full && nodes.isEmpty()) return;
        NBTTagList entries = data.getTagList("nodes", 10);
        long now = Minecraft.getSystemTime();
        boolean animate = !baseline && AEConfig.instance.animateCraftingGraph;
        expireFlights(now);
        for (int i = 0; i < entries.tagCount(); i++) {
            NBTTagCompound tag = entries.getCompoundTagAt(i);
            int index = full ? i : tag.getInteger("nodeIndex");
            if (full && index == nodes.size()) nodes.add(new Node(tag));
            Node node = nodes.get(index);
            node.statusDirty = true;
            if (full) node.readDefinition(tag);
            node.runsRemaining = tag.getLong("runsRemaining");
            long received = tag.getLong("returns");
            if (!baseline && received > node.returns) {
                node.receivedAt = now;
                // The CPU reports receipts by item and cannot distinguish between competing producers
                if (animate && !full
                        && node.byproduct
                        && node.in.size() == 1
                        && node.stack != null
                        && flights.size() < MAX_FLIGHTS) {
                    flights.add(new Flight(node.in.get(0), now));
                }
            }
            node.returns = received;
            node.pushes = tag.getLong("pushes");
        }
        NBTTagList edges = data.getTagList("edges", 10);
        for (int i = 0; i < edges.tagCount(); i++) {
            NBTTagCompound tag = edges.getCompoundTagAt(i);
            Node source = nodes.get(tag.getInteger("from"));
            Node target = nodes.get(tag.getInteger("to"));
            Edge edge = source.edgeTo(target);
            edge.product = tag.getBoolean("product");
            long pushes = tag.getLong("pushes");
            if (animate && source.stack != null) {
                int count = (int) Math.min(3L, pushes - edge.pushes);
                for (int j = 0; j < count && flights.size() < MAX_FLIGHTS; j++) {
                    flights.add(new Flight(edge, now + j * STAGGER_MS));
                }
            }
            edge.pushes = pushes;
            edge.remaining = tag.getLong("remaining");
        }
        if (full) {
            int index = data.getInteger("goal");
            goal = index < 0 || index >= nodes.size() ? null : nodes.get(index);
            planning = data.getBoolean("planning");
            if (planning && goal != null) goal.requested = data.getLong("goalTotal");
            layout();
            if (selected != null) highlight();
        }
        if (goal != null && !planning) {
            goal.statusDirty = true;
            long total = data.getLong("goalTotal");
            long remaining = data.getLong("goalRemaining");
            goalProgress = remaining < 0 ? null
                    : GuiText.GraphGoalProgress.getLocal(goal.shortAmount(total - remaining), goal.shortAmount(total));
        }
    }

    private static final class Flight {

        final Edge edge;
        final long startedAt;

        Flight(Edge edge, long startedAt) {
            this.edge = edge;
            this.startedAt = startedAt;
        }
    }

    private void expireFlights(long now) {
        flights.removeIf(flight -> now - flight.startedAt >= FLIGHT_MS + 2 * ENDPOINT_HOLD_MS);
    }

    static final class Edge {

        final Node from, to;
        int x1, y1, xm, x2, y2;
        long pushes, remaining;
        boolean highlighted, backEdge, product;

        Edge(Node from, Node to) {
            this.from = from;
            this.to = to;
        }

        int exitX() {
            return to.byproduct ? x1 + 8 : x1;
        }

        int turnY(int byproductLaneY) {
            return to.byproduct ? byproductLaneY : y1;
        }
    }

    private void layout() {
        if (nodes.isEmpty()) return;
        List<Node> ordered = new ArrayList<>(nodes.size());
        ArrayDeque<Node> path = new ArrayDeque<>();
        List<Node> byproducts = new ArrayList<>();
        for (Node node : nodes) {
            node.byproduct = node != goal && !node.pattern
                    && !node.external
                    && node.out.isEmpty()
                    && !node.in.isEmpty()
                    && node.in.stream().allMatch(edge -> edge.product);
            if (node.byproduct) byproducts.add(node);
            node.visit = node.nextInput = 0;
            node.rank = 0;
        }
        if (goal != null) orderInputs(goal, ordered, path);
        for (Node node : nodes) {
            if (node.visit == 0) orderInputs(node, ordered, path);
        }
        int maxRank = 0;
        for (int i = ordered.size() - 1; i >= 0; i--) {
            Node node = ordered.get(i);
            if (node.byproduct) continue;
            for (Edge edge : node.in) {
                if (edge.backEdge) continue;
                Node input = edge.from;
                input.rank = Math.max(input.rank, node.rank + 1);
                maxRank = Math.max(maxRank, input.rank);
            }
        }
        List<List<Node>> ranks = new ArrayList<>();
        for (int i = 0; i <= maxRank; i++) ranks.add(new ArrayList<>());
        for (Node node : nodes) {
            if (!node.byproduct) ranks.get(node.rank).add(node);
        }
        minY = Float.MAX_VALUE;
        maxY = -Float.MAX_VALUE;
        maxX = maxRank * COL_W + NODE_W;
        for (List<Node> column : ranks) {
            for (Node node : column) {
                float sum = 0;
                int consumers = 0;
                for (Edge edge : node.out) {
                    if (edge.to.byproduct) continue;
                    sum += edge.to.y;
                    consumers++;
                }
                node.desired = consumers == 0 ? 0 : sum / consumers;
            }
            column.sort(Comparator.comparingDouble(n -> n.desired));
            int prev = Integer.MIN_VALUE;
            float shift = 0;
            for (Node node : column) {
                node.y = Math.max(Math.round(node.desired), prev + ROW_H);
                prev = node.y;
                shift += node.desired - node.y;
            }
            for (Node node : column) {
                node.x = (maxRank - node.rank) * COL_W;
                node.y += Math.round(shift / column.size());
                minY = Math.min(minY, node.y);
                maxY = Math.max(maxY, node.y + NODE_H);
            }
        }
        if (!byproducts.isEmpty()) placeByproducts(byproducts);
        for (Node node : nodes) {
            node.out.sort(Comparator.comparingInt((Edge e) -> e.to.y).thenComparingInt(e -> e.to.x));
            node.in.sort(Comparator.comparingInt((Edge e) -> e.from.y).thenComparingInt(e -> e.from.x));
            routePorts(node, node.out, true);
            routePorts(node, node.in, false);
        }
    }

    private void placeByproducts(List<Node> byproducts) {
        int columns = (int) Math.ceil(Math.sqrt(byproducts.size()));
        int rows = (byproducts.size() + columns - 1) / columns;
        int width = (columns - 1) * COL_W + NODE_W;
        int left = Math.max(0, ((int) maxX - width) / 2);
        int top = (int) maxY + 2 * ROW_H;
        byproductLaneY = top - ROW_H;
        for (int i = 0; i < byproducts.size(); i++) {
            Node node = byproducts.get(i);
            node.x = left + i % columns * COL_W;
            node.y = top + i / columns * ROW_H;
        }
        maxX = Math.max(maxX, left + width);
        maxY = top + (rows - 1) * ROW_H + NODE_H;
    }

    private static void routePorts(Node node, List<Edge> edges, boolean outgoing) {
        int count = edges.size();
        if (count == 0) return;
        // A busy side shares five ports: far up, near up, level, near down, far down
        Edge first = edges.get(0), last = edges.get(count - 1);
        int upperSplit = Math.max(ROW_H, (node.y - (outgoing ? first.to.y : first.from.y)) / 2);
        int lowerSplit = Math.max(ROW_H, ((outgoing ? last.to.y : last.from.y) - node.y) / 2);
        for (int i = 0; i < count; i++) {
            Edge edge = edges.get(i);
            int dy = (outgoing ? edge.to.y : edge.from.y) - node.y;
            int offset;
            if (count <= 4) {
                offset = NODE_H * (i + 1) / (count + 1);
            } else if (count == 5) {
                offset = 3 + i * 6;
            } else {
                int port = Math.abs(dy) <= NODE_H / 2 ? 0 : Integer.signum(dy);
                if (dy < -upperSplit || dy > lowerSplit) port *= 2;
                offset = NODE_H / 2 + port * 6;
            }
            if (outgoing) {
                edge.x1 = node.x + NODE_W;
                edge.y1 = node.y + offset;
            } else {
                edge.x2 = node.x;
                edge.y2 = node.y + offset;
                int lane = count <= 5 ? (dy < 0 ? i : count - i - 1) : (dy < 0 ? offset : NODE_H - offset) / 6;
                edge.xm = node.x - 8 - lane * 4;
            }
        }
    }

    // Keep return paths visible, but exclude them from the column ordering
    private static void orderInputs(Node root, List<Node> ordered, ArrayDeque<Node> path) {
        root.visit = 1;
        path.push(root);
        while (!path.isEmpty()) {
            Node node = path.peek();
            if (node.nextInput == node.in.size()) {
                node.visit = 2;
                ordered.add(path.pop());
                continue;
            }
            Edge edge = node.in.get(node.nextInput++);
            Node input = edge.from;
            edge.backEdge = input.visit == 1;
            if (input.visit == 0) {
                input.visit = 1;
                path.push(input);
            }
        }
    }

    public void fit() {
        needFit = true;
    }

    private float fitScale() {
        return Math.min(Math.max(1, viewportWidth) / (maxX + 40), Math.max(1, viewportHeight) / (maxY - minY + 40));
    }

    public void zoomAt(int x, int y, int wheel) {
        if (connections.contains(x, y)) {
            connections.scrollbar.wheel(wheel);
            return;
        }
        float minZoom = Math.min(0.125f, fitScale());
        float next = Math.max(minZoom, Math.min(3f, zoom * (wheel > 0 ? 1.15f : 1 / 1.15f)));
        camX += (x - LEFT) * (1 / zoom - 1 / next);
        camY += (y - TOP) * (1 / zoom - 1 / next);
        zoom = next;
    }

    public void beginDrag(AEBaseGui gui, int x, int y) {
        if (connections.contains(x, y)) {
            if (connections.onClose(x, y)) select(null);
            else if (connections.onScrollbar(x, y)) connections.scrollbar.click(gui, x, y);
            else {
                Node next = connections.neighborAt(selected, x, y);
                if (next != null) {
                    camX = next.x + NODE_W / 2f - (connections.left - LEFT) / (2 * zoom);
                    camY = next.y + NODE_H / 2f - viewportHeight / (2 * zoom);
                    select(next);
                }
            }
            return;
        }
        if (planning && (onButton(inputDepthButton, x, y) || onButton(outputDepthButton, x, y))) {
            if (onButton(inputDepthButton, x, y)) inputDepth = 3 - inputDepth;
            else outputDepth = 3 - outputDepth;
            inputDepthButton.displayString = "";
            highlight();
            return;
        }
        dragging = true;
        panned = false;
        pressX = dragX = x;
        pressY = dragY = y;
    }

    public void dragScrollbar(int y) {
        connections.scrollbar.clickMove(y);
    }

    private void panTo(int x, int y) {
        if (!dragging) return;
        if (!panned && Math.abs(x - pressX) <= 2 && Math.abs(y - pressY) <= 2) return;
        panned = true;
        camX += (dragX - x) / zoom;
        camY += (dragY - y) / zoom;
        dragX = x;
        dragY = y;
    }

    public void endDrag(int x, int y) {
        connections.scrollbar.release();
        if (!dragging) return;
        panTo(x, y);
        dragging = false;
        if (panned || x < LEFT || y < TOP || x >= LEFT + viewportWidth || y >= TOP + viewportHeight) return;
        float worldX = (x - LEFT) / zoom + camX;
        float worldY = (y - TOP) / zoom + camY;
        Node hit = null;
        for (Node n : nodes) {
            if (n.stack != null && worldX >= n.x && worldX < n.x + NODE_W && worldY >= n.y && worldY < n.y + NODE_H)
                hit = n;
        }
        select(selected == hit ? null : hit);
    }

    private void select(Node node) {
        selected = node;
        connections.reset();
        highlight();
    }

    private static boolean onButton(GuiButton depthButton, int x, int y) {
        return x >= depthButton.xPosition && x < depthButton.xPosition + depthButton.width
                && y >= depthButton.yPosition
                && y < depthButton.yPosition + depthButton.height;
    }

    private void highlight() {
        for (Node node : nodes) {
            node.highlighted = node == selected;
            for (Edge edge : node.out) edge.highlighted = false;
        }
        if (selected != null) {
            highlight(selected, true, inputDepth);
            highlight(selected, false, outputDepth);
        }
    }

    private static void highlight(Node node, boolean inputs, int levels) {
        for (Edge edge : inputs ? node.in : node.out) {
            Node next = inputs ? edge.from : edge.to;
            edge.highlighted = true;
            next.highlighted = true;
            if (levels > 1) highlight(next, inputs, levels - 1);
        }
    }

    public Node draw(AEBaseGui gui, int guiLeft, int guiTop, int width, int height, int mouseX, int mouseY,
            Map<IAEStack<?>, CraftingCpuEntry> status) {
        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer font = mc.fontRenderer;
        viewportWidth = width;
        viewportHeight = height;
        if (needFit && !nodes.isEmpty()) {
            zoom = Math.max(0.3f, Math.min(1.5f, fitScale()));
            camX = (maxX - width / zoom) / 2;
            camY = (minY + maxY - height / zoom) / 2;
            needFit = false;
        }
        panTo(mouseX, mouseY);
        int scale = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor();
        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT | GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(
                (guiLeft + LEFT) * scale,
                mc.displayHeight - (guiTop + TOP + height) * scale,
                width * scale,
                height * scale);
        drawDots(width, height);
        if (nodes.isEmpty()) {
            String message = GuiText.NoCraftingJobs.getLocal();
            font.drawString(
                    message,
                    LEFT + (width - font.getStringWidth(message)) / 2,
                    TOP + height / 2,
                    ColorUtils.craftingGraphMutedText.getColor());
        }
        GL11.glPushMatrix();
        GL11.glTranslatef(LEFT, TOP, 0);
        GL11.glScalef(zoom, zoom, 1);
        GL11.glTranslatef(-camX, -camY, 0);
        int mx = (int) Math.floor((mouseX - LEFT) / zoom + camX);
        int my = (int) Math.floor((mouseY - TOP) / zoom + camY);
        long now = Minecraft.getSystemTime();
        expireFlights(now);
        float right = camX + width / zoom, bottom = camY + height / zoom;
        float pixelsPerUnit = scale * zoom;
        float stroke = Math.max(1, Math.round(pixelsPerUnit)) / pixelsPerUnit;
        Tessellator t = Tessellator.instance;
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        t.startDrawingQuads();
        drawEdges(t, stroke, right, bottom, status, false);
        if (selected != null) drawEdges(t, stroke, right, bottom, status, true);
        t.draw();
        Node hovered = drawLayer(gui, mx, my, right, bottom, pixelsPerUnit, status, now, false);
        if (selected != null) {
            // Tint the rendered layer and clear its item depths before drawing the foreground
            GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_VIEWPORT_BIT);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthFunc(GL11.GL_ALWAYS);
            GL11.glDepthMask(true);
            GL11.glDepthRange(1, 1);
            drawRect(
                    (int) Math.floor(camX),
                    (int) Math.floor(camY),
                    (int) Math.ceil(right),
                    (int) Math.ceil(bottom),
                    ColorUtils.craftingGraphSelectionShade.getColor());
            GL11.glPopAttrib();
            Node foreground = drawLayer(gui, mx, my, right, bottom, pixelsPerUnit, status, now, true);
            if (foreground != null) hovered = foreground;
        }
        GL11.glPopMatrix();
        GL11.glPopAttrib();
        if (planning) {
            if (inputDepthButton.displayString.isEmpty()) {
                inputDepthButton.displayString = GuiText.GraphInputDepth.getLocal(inputDepth);
                outputDepthButton.displayString = GuiText.GraphOutputDepth.getLocal(outputDepth);
                inputDepthButton.width = font.getStringWidth(inputDepthButton.displayString) + 10;
                outputDepthButton.width = font.getStringWidth(outputDepthButton.displayString) + 10;
                outputDepthButton.xPosition = inputDepthButton.xPosition + inputDepthButton.width + 2;
            }
            inputDepthButton.drawButton(mc, mouseX, mouseY);
            outputDepthButton.drawButton(mc, mouseX, mouseY);
        }
        if (selected != null) {
            connections.draw(gui, selected, width, height, planning, mouseX, mouseY);
            if (connections.contains(mouseX, mouseY)) return null;
        }
        if (planning && (onButton(inputDepthButton, mouseX, mouseY) || onButton(outputDepthButton, mouseX, mouseY))) {
            gui.drawTooltip(mouseX + 10, mouseY, GuiText.GraphFocusHelp.getLocal());
            return null;
        }
        return mouseX >= LEFT && mouseX < LEFT + width && mouseY >= TOP && mouseY < TOP + height ? hovered : null;
    }

    private Node drawLayer(AEBaseGui gui, int mx, int my, float right, float bottom, float pixelsPerUnit,
            Map<IAEStack<?>, CraftingCpuEntry> status, long now, boolean highlighted) {
        FontRenderer font = Minecraft.getMinecraft().fontRenderer;
        Node hovered = null;
        // Use whole framebuffer pixels for both connections and borders at fractional zoom
        int normalPixels = Math.max(1, Math.round(pixelsPerUnit));
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        int relatedPixels = Math.max(normalPixels + 1, Math.round(1.6f * pixelsPerUnit));
        int selectedPixels = Math.max(relatedPixels + 1, Math.round(2.4f * pixelsPerUnit));
        int goalPixels = Math.max(normalPixels + 1, Math.round(2 * pixelsPerUnit));
        for (Node n : nodes) {
            if (n.highlighted != highlighted) continue;
            boolean output = n == goal;
            int pixels = normalPixels;
            if (n == selected) pixels = selectedPixels;
            else if (n.highlighted) pixels = relatedPixels;
            else if (selected == null && output) pixels = goalPixels;
            float border = pixels / pixelsPerUnit;
            if (n.stack == null || n.x + NODE_W + border < camX
                    || n.x - border > right
                    || n.y + NODE_H + border < camY
                    || n.y - border > bottom)
                continue;
            ColorResource borderColor = output ? ColorUtils.craftingGraphGoalBorder : ColorUtils.craftingGraphBorder;
            if (selected != null) borderColor = n.highlighted ? ColorUtils.craftingGraphSelectedBorder
                    : ColorUtils.craftingGraphDimmedBorder;
            t.setColorOpaque_I(borderColor.getColor());
            addQuad(t, n.x - border, n.y - border, n.x + NODE_W + border, n.y + NODE_H + border);
        }
        t.draw();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1, 1, 1, 1);
        // Give each sprite texel the same number of screen pixels while the icon fits beside the label
        int iconPixels = 16 * normalPixels;
        if (iconPixels > 22 * pixelsPerUnit) iconPixels = Math.max(1, Math.round(16 * pixelsPerUnit));
        float iconScale = iconPixels / (16 * pixelsPerUnit);
        for (Node n : nodes) {
            if (n.highlighted != highlighted) continue;
            if (n.x + NODE_W < camX || n.x > right || n.y + NODE_H < camY || n.y > bottom || n.stack == null) continue;
            drawCard(gui, font, n, n.statusEntry(status), now, pixelsPerUnit, iconScale);
            if (n.pattern && n.multiplePatterns) drawWarning(gui, n.x + NODE_W - 14, n.y + NODE_H - 12);
            if (mx >= n.x && mx < n.x + NODE_W && my >= n.y && my < n.y + NODE_H) hovered = n;
        }
        drawFlights(gui, now, right, bottom, highlighted);
        return hovered;
    }

    private void drawFlights(AEBaseGui gui, long now, float right, float bottom, boolean highlighted) {
        for (Flight flight : flights) {
            long elapsed = now - flight.startedAt;
            if (elapsed < 0) continue;
            Edge edge = flight.edge;
            if (edge.highlighted != highlighted) continue;
            int exitX = edge.exitX(), turnY = edge.turnY(byproductLaneY);
            int stub = exitX - edge.x1, drop = turnY - edge.y1;
            int across = Math.abs(edge.xm - exitX), vertical = Math.abs(edge.y2 - turnY);
            float progress = Math.max(0, Math.min(elapsed - ENDPOINT_HOLD_MS, FLIGHT_MS)) / (float) FLIGHT_MS;
            float tail = 1 - progress;
            progress = progress < 0.5f ? 2 * progress * progress : 1 - 2 * tail * tail;
            float d = (stub + drop + across + vertical + edge.x2 - edge.xm) * progress;
            float x, y;
            if (d < stub) {
                x = edge.x1 + d;
                y = edge.y1;
            } else if (d < stub + drop) {
                x = exitX;
                y = edge.y1 + (d - stub);
            } else if (d < stub + drop + across) {
                x = exitX + Math.signum(edge.xm - exitX) * (d - stub - drop);
                y = turnY;
            } else if (d < stub + drop + across + vertical) {
                x = edge.xm;
                y = turnY + Math.signum(edge.y2 - turnY) * (d - stub - drop - across);
            } else {
                x = edge.xm + (d - stub - drop - across - vertical);
                y = edge.y2;
            }
            if (x >= camX - 8 && x <= right + 8 && y >= camY - 8 && y <= bottom + 8) {
                GL11.glPushMatrix();
                // AEBaseGui.drawItem adds 201 to the depth of item icons
                Node item = edge.product ? edge.to : edge.from;
                GL11.glTranslatef(x, y, item.itemIcon == null ? 261 : 60);
                GL11.glScalef(0.7f, 0.7f, 1);
                item.drawIcon(gui, -8, -8);
                GL11.glPopMatrix();
            }
        }
    }

    private void drawEdges(Tessellator t, float stroke, float right, float bottom,
            Map<IAEStack<?>, CraftingCpuEntry> status, boolean highlighted) {
        for (Node node : nodes) {
            for (int i = 0; i < node.out.size(); i++) {
                Edge edge = node.out.get(i);
                if (edge.highlighted != highlighted) continue;
                int exitX = edge.exitX();
                if (Math.max(exitX, edge.x2) + stroke < camX || Math.min(edge.x1, edge.xm) > right
                        || Math.max(edge.y1, edge.y2) + stroke < camY
                        || Math.min(edge.y1, edge.y2) > bottom)
                    continue;
                ColorResource color;
                if (selected != null)
                    color = highlighted ? ColorUtils.craftingGraphAccent : ColorUtils.craftingGraphDimmedLine;
                else if (edge.product) color = ColorUtils.craftingGraphProductLine;
                else {
                    CraftingCpuEntry target = edge.to.statusEntry(status);
                    color = edge.remaining > 0 || (target != null && target.hasActiveAmount())
                            ? ColorUtils.craftingGraphLine
                            : ColorUtils.craftingGraphIdleLine;
                }
                t.setColorOpaque_I(color.getColor());
                int turnY = edge.turnY(byproductLaneY);
                if (edge.to.byproduct) {
                    // Drop through the producer's column gap, then cross below the main graph
                    addQuad(t, edge.x1, edge.y1, exitX + stroke, edge.y1 + stroke);
                    addQuad(t, exitX, edge.y1, exitX + stroke, byproductLaneY + stroke);
                }
                addQuad(t, Math.min(exitX, edge.xm), turnY, Math.max(exitX, edge.xm) + stroke, turnY + stroke);
                addQuad(t, edge.xm, Math.min(turnY, edge.y2), edge.xm + stroke, Math.max(turnY, edge.y2) + stroke);
                addQuad(t, edge.xm, edge.y2, edge.x2 + stroke, edge.y2 + stroke);
            }
        }
    }

    private static void drawWarning(AEBaseGui gui, int x, int y) {
        GL11.glColor4f(1, 1, 1, 1);
        gui.bindTexture(TEXTURE);
        gui.drawTexturedModalRect(x, y, 96, 64, 12, 10);
    }

    private void drawDots(int width, int height) {
        int step = Math.max(6, Math.round(20 * zoom));
        int ox = Math.floorMod(Math.round(-camX * zoom), step), oy = Math.floorMod(Math.round(-camY * zoom), step);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        t.setColorOpaque_I(ColorUtils.craftingGraphDots.getColor());
        for (int x = LEFT + ox; x < LEFT + width; x += step) {
            for (int y = TOP + oy; y < TOP + height; y += step) {
                addQuad(t, x, y, x + 1, y + 1);
            }
        }
        t.draw();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1, 1, 1, 1);
    }

    private static void addQuad(Tessellator t, float left, float top, float right, float bottom) {
        t.addVertex(left, bottom, 0);
        t.addVertex(right, bottom, 0);
        t.addVertex(right, top, 0);
        t.addVertex(left, top, 0);
    }

    private void drawCard(AEBaseGui gui, FontRenderer font, Node n, CraftingCpuEntry entry, long now,
            float pixelsPerUnit, float iconScale) {
        if (n.statusDirty || n.displayedEntry != entry) updateCardStatus(font, n, entry);
        drawRect(n.x, n.y, n.x + NODE_W, n.y + NODE_H, n.background.getColor());
        long age = now - n.receivedAt;
        if (n.receivedAt != 0 && age >= 0 && age < 300) drawRect(
                n.x,
                n.y,
                n.x + NODE_W,
                n.y + NODE_H,
                (int) (144 * (300 - age) / 300) << 24 | ColorUtils.craftingGraphReceivedFlash.getColor() & 0xffffff);
        float iconLeft = (n.x + 12 - camX - 8 * iconScale) * pixelsPerUnit;
        float iconTop = (n.y + 15 - camY - 8 * iconScale) * pixelsPerUnit;
        GL11.glPushMatrix();
        GL11.glTranslatef(camX + Math.round(iconLeft) / pixelsPerUnit, camY + Math.round(iconTop) / pixelsPerUnit, 0);
        GL11.glScalef(iconScale, iconScale, 1);
        n.drawIcon(gui, 0, 0);
        GL11.glPopMatrix();
        if (n.label == null) n.label = font.trimStringToWidth(n.stack.getDisplayName(), NODE_W - 26);
        ColorResource labelColor = n.background == ColorUtils.craftingGraphDone ? ColorUtils.craftingGraphDoneText
                : ColorUtils.craftingGraphText;
        font.drawString(n.label, n.x + 23, n.y + 4, labelColor.getColor());
        if (n.firstLine == null && n.secondLine == null) return;
        GL11.glPushMatrix();
        GL11.glTranslatef(n.x + 23, n.y + 15, 0);
        GL11.glScalef(0.68f, 0.68f, 1);
        if (n.firstLine != null) font.drawString(n.firstLine, 0, 0, n.firstColor.getColor());
        if (n.secondLine != null)
            font.drawString(n.secondLine, 0, n.firstLine == null ? 0 : 10, n.secondColor.getColor());
        GL11.glPopMatrix();
    }

    private void updateCardStatus(FontRenderer font, Node n, CraftingCpuEntry entry) {
        n.statusDirty = false;
        n.displayedEntry = entry;
        boolean active = entry != null && entry.hasActiveAmount();
        boolean pending = entry != null && entry.hasPendingAmount();
        boolean stored = entry != null && entry.hasStoredAmount();
        n.background = active ? ColorUtils.craftingGraphCrafting
                : pending ? ColorUtils.craftingGraphScheduled
                        : stored ? ColorUtils.craftingGraphIdle : ColorUtils.craftingGraphDone;
        if (planning) n.background = n.missing > 0 ? ColorUtils.craftingGraphMissing
                : n.pattern ? ColorUtils.craftingGraphScheduled : ColorUtils.craftingGraphIdle;
        else if (n.separateOutput && n.runsRemaining > 0) n.background = ColorUtils.craftingGraphScheduled;
        boolean showProgress = n == goal && goalProgress != null;
        String first = null, second = null;
        ColorResource color = ColorUtils.guiTextColorGray, secondColor = ColorUtils.craftingGraphScheduledText;
        if (n.byproduct) {
            n.background = ColorUtils.craftingGraphIdle;
            first = GuiText.GraphByproduct.getLocal();
            if (!planning) {
                long amount = entry == null ? 0 : entry.getStoredAmount();
                second = GuiText.Stored.getLocal() + ": " + n.shortAmount(amount);
            }
            secondColor = color;
        } else if (planning) {
            GuiText label = n.missing > 0 ? GuiText.Missing
                    : n.planned > 0 ? GuiText.ToCraft : n.available > 0 ? GuiText.FromStorage : GuiText.GraphEmitted;
            long amount = n.missing > 0 ? n.missing
                    : n.planned > 0 ? n.planned : n.available > 0 ? n.available : n.emitted;
            if (amount > 0) first = label.getLocal() + ": " + n.shortAmount(amount);
            else if (n.requested > 0) first = GuiText.GraphRequested.getLocal(n.shortAmount(n.requested));
        } else {
            if (showProgress) first = goalProgress;
            else if (active) {
                first = GuiText.Crafting.getLocal() + ": " + n.shortAmount(entry.getActiveAmount());
                color = ColorUtils.craftingGraphCraftingText;
            } else if (stored) first = GuiText.Stored.getLocal() + ": " + n.shortAmount(entry.getStoredAmount());
            if (n.separateOutput) {
                second = n.runsRemaining > 0
                        ? GuiText.GraphRuns
                                .getLocal(ReadableNumberConverter.INSTANCE.toWideReadableForm(n.runsRemaining))
                        : GuiText.GraphSeeOutput.getLocal();
            } else if (pending) second = GuiText.Scheduled.getLocal() + ": " + n.shortAmount(entry.getPendingAmount());
            else if (showProgress && active) {
                second = GuiText.Crafting.getLocal() + ": " + n.shortAmount(entry.getActiveAmount());
                secondColor = ColorUtils.craftingGraphCraftingText;
            }
        }
        int width = (int) ((NODE_W - 26 - (n.pattern && n.multiplePatterns ? 13 : 0)) / 0.68f);
        n.firstLine = first == null ? null : font.trimStringToWidth(first, width);
        n.secondLine = second == null ? null : font.trimStringToWidth(second, width);
        n.firstColor = color;
        n.secondColor = secondColor;
    }
}
