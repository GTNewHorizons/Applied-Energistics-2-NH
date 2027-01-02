package appeng.me.cluster.implementations;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEStack;
import appeng.util.Platform;
import appeng.util.item.AEItemStack;

/** Dependencies and confirmed activity of the patterns participating in one CPU job. */
public final class CraftingDependencyGraph {

    private final Map<ICraftingPatternDetails, Integer> patterns = new HashMap<>();
    private final Map<IAEStack<?>, List<Integer>> unboundPatterns = new HashMap<>();
    private final Map<IAEStack<?>, Integer> sources = new HashMap<>();
    private final Map<IAEStack<?>, Integer> primaryCounts = new HashMap<>();
    private final Map<IAEStack<?>, Integer> externalInputs = new HashMap<>();
    private final Map<IAEStack<?>, ToolReturn> reusableReturns = new HashMap<>();
    private final List<Node> nodes = new ArrayList<>();
    private long revision;
    private long topologyRevision;
    private long rewiredRevision;

    private static final class ToolReturn {

        final int producer;
        long received;

        ToolReturn(int producer) {
            this.producer = producer;
        }
    }

    private static final class Node {

        final IAEStack<?> stack;
        final Map<Integer, Edge> consumers = new LinkedHashMap<>();
        IAEStack<?> encoded;
        List<IAEStack<?>> declaredInputs;
        List<IAEStack<?>> expandedInputs;
        IAEStack<?>[] outputs;
        boolean external;
        boolean hasIndependentProducer;
        long runsRemaining;
        long pushes;
        long returns;
        long changed;

        Node(IAEStack<?> stack) {
            this.stack = stack.copy().setStackSize(1);
        }
    }

    private static final class Edge {

        boolean product;
        long pushes;
        long lastDispatch;
        long remaining;
        long changed;
    }

    private int add(Node node) {
        int id = nodes.size();
        nodes.add(node);
        topologyRevision = ++revision;
        return id;
    }

    private int source(IAEStack<?> stack) {
        Integer known = sources.get(stack);
        return known != null ? known : addSource(stack, reusableReturns.remove(stack));
    }

    private int addSource(IAEStack<?> stack, ToolReturn tool) {
        Node node = new Node(stack);
        int id = add(node);
        sources.put(node.stack, id);
        if (tool != null) {
            linkProduct(tool.producer, id);
            node.returns = tool.received;
        }
        return id;
    }

    private Edge edge(int from, int to) {
        Map<Integer, Edge> edges = nodes.get(from).consumers;
        Edge edge = edges.get(to);
        if (edge == null) {
            edge = new Edge();
            edges.put(to, edge);
            topologyRevision = ++revision;
        }
        return edge;
    }

    private int inputSource(IAEStack<?> input, int recipe) {
        int source = source(input);
        Edge product = nodes.get(recipe).consumers.get(source);
        if (source != recipe) {
            if (product == null || !product.product) return source;
            // With a separate source for the first catalyst, a return edge would form a cycle
            if (nodes.get(source).hasIndependentProducer) {
                nodes.get(recipe).consumers.remove(source);
                rewiredRevision = topologyRevision = ++revision;
                return source;
            }
        }
        Integer known = externalInputs.get(input);
        if (known != null) return known;
        Node external = new Node(input);
        external.external = true;
        int id = add(external);
        externalInputs.put(external.stack, id);
        return id;
    }

    void register(ICraftingPatternDetails pattern) {
        if (patterns.containsKey(pattern)) return;
        IAEStack<?>[] outputs = pattern.getCondensedAEOutputs();
        if (outputs.length == 0) return;
        IAEStack<?> encoded = AEItemStack.create(pattern.getPattern());
        List<Integer> saved = unboundPatterns.get(encoded);
        if (saved != null) {
            for (Iterator<Integer> candidates = saved.iterator(); candidates.hasNext();) {
                int id = candidates.next();
                Node node = nodes.get(id);
                if (saved.size() > 1 && (!sameRecipeStacks(Arrays.asList(node.outputs), Arrays.asList(outputs))
                        || !sameRecipeStacks(node.declaredInputs, Arrays.asList(pattern.getCondensedAEInputs())))) {
                    continue;
                }
                patterns.put(pattern, id);
                candidates.remove();
                if (saved.isEmpty()) unboundPatterns.remove(encoded);
                return;
            }
        }

        Node recipe = new Node(outputs[0]);
        recipe.encoded = encoded;
        recipe.declaredInputs = Arrays.asList(pattern.getCondensedAEInputs());
        recipe.outputs = outputs;
        int id = add(recipe);
        patterns.put(pattern, id);
        primaryCounts.merge(recipe.stack, 1, Integer::sum);
        for (int i = 0; i < outputs.length; i++) {
            addProduct(id, outputs[i], i == 0);
        }
    }

    void returnedContainer(ICraftingPatternDetails pattern, IAEStack<?> stack, boolean reusable) {
        Integer id = patterns.get(pattern);
        if (id == null) return;
        // A tool can come back with different damage on every run. Only draw a new product
        // when it leaves this recipe or another pattern actually uses it
        if (reusable && nodes.get(id).runsRemaining > 0 && !sources.containsKey(stack)) {
            ToolReturn previous = reusableReturns.putIfAbsent(stack, new ToolReturn(id));
            if (previous == null || previous.producer == id) return;
        }
        addProduct(id, stack, false);
    }

    private void addProduct(int id, IAEStack<?> output, boolean primary) {
        Node recipe = nodes.get(id);
        if (primary && !sources.containsKey(output) && !reusableReturns.containsKey(output)) {
            sources.put(recipe.stack, id);
            return;
        }
        int material = source(output);
        if (material == id) return;
        if (nodes.get(material).outputs != null) material = separateMaterial(material);
        Edge existing = recipe.consumers.get(material);
        if (existing != null && existing.product) return;
        Node target = nodes.get(material);
        if (target.hasIndependentProducer && target.consumers.containsKey(id)) return;
        linkProduct(id, material);
        // Crafting may first reveal a returned container after its input has already been sent
        Edge consumedHere = nodes.get(material).consumers.remove(id);
        if (consumedHere != null) {
            int external = inputSource(output, id);
            nodes.get(external).consumers.put(id, consumedHere);
            rewiredRevision = topologyRevision = ++revision;
        }
    }

    private void linkProduct(int producer, int material) {
        edge(producer, material).product = true;
        Node target = nodes.get(material);
        Node recipe = nodes.get(producer);
        List<IAEStack<?>> inputs = recipe.expandedInputs == null ? recipe.declaredInputs : recipe.expandedInputs;
        if (!target.consumers.containsKey(producer) && !inputs.contains(target.stack)) {
            target.hasIndependentProducer = true;
        }
    }

    private static boolean sameRecipeStacks(List<IAEStack<?>> a, List<IAEStack<?>> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            IAEStack<?> left = a.get(i), right = b.get(i);
            if (!left.equals(right) || left.getStackSize() != right.getStackSize()) return false;
        }
        return true;
    }

    void expectExternal(IAEStack<?> stack) {
        if (stack.getStackSize() <= 0) return;
        int id = source(stack);
        if (nodes.get(id).outputs != null) separateMaterial(id);
    }

    void expectReturn(IAEStack<?> stack) {
        if (stack.getStackSize() > 0) source(stack);
    }

    // Multiple possible sources need a common material node for inventory and unattributed returns
    private int separateMaterial(int first) {
        Node recipe = nodes.get(first);
        Node material = new Node(recipe.stack);
        int id = add(material);
        sources.put(material.stack, id);
        material.returns = recipe.returns;
        recipe.returns = 0;
        Iterator<Map.Entry<Integer, Edge>> links = recipe.consumers.entrySet().iterator();
        while (links.hasNext()) {
            Map.Entry<Integer, Edge> link = links.next();
            if (!link.getValue().product) {
                material.consumers.put(link.getKey(), link.getValue());
                links.remove();
            }
        }
        linkProduct(first, id);
        rewiredRevision = revision;
        return id;
    }

    void resetDemand() {
        for (Node node : nodes) {
            node.runsRemaining = 0;
            for (Edge edge : node.consumers.values()) edge.remaining = 0;
        }
        topologyRevision = ++revision;
    }

    void include(ICraftingPatternDetails pattern, List<IAEStack<?>> inputs, long runs) {
        Integer to = patterns.get(pattern);
        if (to == null || runs <= 0) return;
        Node recipe = nodes.get(to);
        recipe.runsRemaining += Math.min(runs, Long.MAX_VALUE - recipe.runsRemaining);
        if (inputs == null) return;
        recipe.expandedInputs = sameRecipeStacks(recipe.declaredInputs, inputs) ? null : inputs;
        for (IAEStack<?> input : inputs) {
            int from = inputSource(input, to);
            Edge edge = edge(from, to);
            long units = input.getStackSize();
            if (units > 0) {
                edge.remaining = runs > (Long.MAX_VALUE - edge.remaining) / units ? Long.MAX_VALUE
                        : edge.remaining + runs * units;
            }
        }
    }

    void pushed(ICraftingPatternDetails pattern, List<IAEStack<?>> declared, IAEStack<?>[] actual,
            Predicate<IAEStack<?>> awaitingReturn) {
        Integer to = patterns.get(pattern);
        if (to == null) return;
        long dispatch = ++revision;
        Node recipe = nodes.get(to);
        recipe.runsRemaining = Math.max(0, recipe.runsRemaining - 1);
        recipe.pushes++;
        recipe.changed = dispatch;
        for (IAEStack<?> input : declared) {
            int from = inputSource(input, to);
            Edge edge = edge(from, to);
            edge.remaining = Math.max(0, edge.remaining - input.getStackSize());
            edge.changed = dispatch;
            if (actual == null) recordPush(edge, dispatch);
        }
        if (actual != null) {
            for (IAEStack<?> input : actual) {
                if (input == null) continue;
                ToolReturn tool = reusableReturns.get(input);
                if (tool != null && tool.producer == to && tool.received >= input.getStackSize()) {
                    // Reuse within a recipe is not a new delivery from the declared ingredient
                    tool.received -= input.getStackSize();
                    // A parallel craft may still return an identical tool
                    if (tool.received == 0 && !awaitingReturn.test(input)) reusableReturns.remove(input);
                    continue;
                }
                int from = inputSource(input, to);
                recordPush(edge(from, to), dispatch);
            }
            if (recipe.runsRemaining == 0 && !reusableReturns.isEmpty()) {
                // Parallel crafts may have left other tools unused when the last run started
                reusableReturns.entrySet().removeIf(entry -> {
                    if (entry.getValue().producer != to) return false;
                    addSource(entry.getKey(), entry.getValue());
                    return true;
                });
            }
        }
    }

    private static void recordPush(Edge edge, long dispatch) {
        if (edge.lastDispatch != dispatch) {
            edge.pushes++;
            edge.lastDispatch = dispatch;
        }
        edge.changed = dispatch;
    }

    void received(IAEStack<?> stack) {
        Integer id = sources.get(stack);
        if (id != null) {
            Node node = nodes.get(id);
            node.returns += stack.getStackSize();
            node.changed = ++revision;
        } else {
            ToolReturn tool = reusableReturns.get(stack);
            if (tool != null) tool.received += stack.getStackSize();
        }
    }

    public long revision() {
        return revision;
    }

    public boolean canContinue(long since) {
        return since >= rewiredRevision;
    }

    int nodeIndex(IAEStack<?> stack) {
        return sources.getOrDefault(stack, -1);
    }

    private static NBTTagList writeStacks(Iterable<IAEStack<?>> stacks) {
        NBTTagList list = new NBTTagList();
        for (IAEStack<?> stack : stacks) list.appendTag(Platform.writeStackNBT(stack, new NBTTagCompound()));
        return list;
    }

    private static List<IAEStack<?>> readStacks(NBTTagList list) {
        List<IAEStack<?>> stacks = new ArrayList<>(list.tagCount());
        for (int i = 0; i < list.tagCount(); i++) {
            IAEStack<?> stack = Platform.readStackNBT(list.getCompoundTagAt(i));
            if (stack != null) stacks.add(stack);
        }
        return stacks;
    }

    public NBTTagCompound snapshot(long since) {
        boolean full = since < topologyRevision;
        NBTTagCompound data = new NBTTagCompound();
        data.setBoolean("full", full);
        NBTTagList entries = new NBTTagList();
        NBTTagList edges = new NBTTagList();
        for (int id = 0; id < nodes.size(); id++) {
            Node node = nodes.get(id);
            for (Map.Entry<Integer, Edge> connection : node.consumers.entrySet()) {
                Edge edge = connection.getValue();
                if (!full && edge.changed <= since) continue;
                NBTTagCompound tag = new NBTTagCompound();
                tag.setInteger("from", id);
                tag.setInteger("to", connection.getKey());
                if (edge.product) tag.setBoolean("product", true);
                tag.setLong("remaining", edge.remaining);
                tag.setLong("pushes", edge.pushes);
                edges.appendTag(tag);
            }
            if (!full && node.changed <= since) continue;
            NBTTagCompound tag = new NBTTagCompound();
            if (full) {
                Platform.writeStackNBT(node.stack, tag);
                if (node.external) tag.setBoolean("external", true);
                if (!node.external && primaryCounts.getOrDefault(node.stack, 0) > 1) {
                    tag.setBoolean("multiplePatterns", true);
                }
                if (node.outputs != null) {
                    tag.setBoolean("pattern", true);
                    tag.setBoolean("separateOutput", nodeIndex(node.stack) != id);
                    tag.setTag(
                            "inputs",
                            writeStacks(node.expandedInputs == null ? node.declaredInputs : node.expandedInputs));
                    tag.setTag("outputs", writeStacks(Arrays.asList(node.outputs)));
                }
            } else {
                tag.setInteger("nodeIndex", id);
            }
            if (node.outputs != null) tag.setLong("runsRemaining", node.runsRemaining);
            tag.setLong("pushes", node.pushes);
            tag.setLong("returns", node.returns);
            entries.appendTag(tag);
        }
        data.setTag("nodes", entries);
        data.setTag("edges", edges);
        return data;
    }

    NBTTagCompound save() {
        NBTTagCompound data = snapshot(-1);
        data.setBoolean("patternGraph", true);
        NBTTagList entries = data.getTagList("nodes", 10);
        reusableReturns.forEach((stack, tool) -> {
            NBTTagCompound producer = entries.getCompoundTagAt(tool.producer);
            NBTTagList tools = producer.getTagList("reusableReturns", 10);
            tools.appendTag(Platform.writeStackNBT(stack.copy().setStackSize(tool.received), new NBTTagCompound()));
            producer.setTag("reusableReturns", tools);
        });
        for (int i = 0; i < nodes.size(); i++) {
            Node node = nodes.get(i);
            if (node.encoded != null) {
                NBTTagCompound tag = entries.getCompoundTagAt(i);
                tag.setTag("encoded", Platform.writeStackNBT(node.encoded, new NBTTagCompound()));
                if (node.expandedInputs != null) tag.setTag("declaredInputs", writeStacks(node.declaredInputs));
            }
        }
        return data;
    }

    static CraftingDependencyGraph restore(NBTTagCompound data) {
        CraftingDependencyGraph graph = new CraftingDependencyGraph();
        if (!data.getBoolean("patternGraph")) return null;
        NBTTagList entries = data.getTagList("nodes", 10);
        for (int i = 0; i < entries.tagCount(); i++) {
            NBTTagCompound tag = entries.getCompoundTagAt(i);
            IAEStack<?> stack = Platform.readStackNBT(tag);
            if (stack == null) return null;
            Node node = new Node(stack);
            graph.nodes.add(node);
            if (tag.getBoolean("pattern")) {
                if (tag.hasKey("reusableReturns")) {
                    for (IAEStack<?> returned : readStacks(tag.getTagList("reusableReturns", 10))) {
                        ToolReturn tool = new ToolReturn(i);
                        tool.received = returned.getStackSize();
                        graph.reusableReturns.put(returned, tool);
                    }
                }
                List<IAEStack<?>> inputs = readStacks(tag.getTagList("inputs", 10));
                if (tag.hasKey("declaredInputs")) {
                    node.expandedInputs = inputs;
                    node.declaredInputs = readStacks(tag.getTagList("declaredInputs", 10));
                } else node.declaredInputs = inputs;
                node.outputs = readStacks(tag.getTagList("outputs", 10)).toArray(new IAEStack<?>[0]);
                if (tag.hasKey("encoded")) {
                    node.encoded = Platform.readStackNBT(tag.getCompoundTag("encoded"));
                    if (node.encoded != null) {
                        graph.unboundPatterns.computeIfAbsent(node.encoded, unused -> new ArrayList<>()).add(i);
                    }
                }
                graph.sources.putIfAbsent(node.stack, i);
                graph.primaryCounts.merge(node.stack, 1, Integer::sum);
                node.runsRemaining = tag.getLong("runsRemaining");
            } else if (tag.getBoolean("external")) {
                node.external = true;
                graph.externalInputs.put(node.stack, i);
            } else {
                graph.sources.put(node.stack, i);
            }
            node.pushes = tag.getLong("pushes");
            node.returns = tag.getLong("returns");
        }
        NBTTagList edges = data.getTagList("edges", 10);
        for (int i = 0; i < edges.tagCount(); i++) {
            NBTTagCompound tag = edges.getCompoundTagAt(i);
            int from = tag.getInteger("from");
            int to = tag.getInteger("to");
            if (from < 0 || from >= graph.nodes.size() || to < 0 || to >= graph.nodes.size()) continue;
            Edge edge = new Edge();
            edge.product = tag.getBoolean("product");
            edge.pushes = tag.getLong("pushes");
            edge.remaining = tag.getLong("remaining");
            graph.nodes.get(from).consumers.put(to, edge);
            if (edge.product) {
                if (graph.nodes.get(from).outputs == null) return null;
                graph.linkProduct(from, to);
            }
        }
        return graph;
    }
}
