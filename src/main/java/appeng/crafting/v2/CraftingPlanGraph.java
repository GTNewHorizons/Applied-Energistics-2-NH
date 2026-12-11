package appeng.crafting.v2;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.github.bsideup.jabel.Desugar;

import appeng.api.storage.data.IAEStack;
import appeng.crafting.v2.CraftingRequest.UsedResolverEntry;
import appeng.crafting.v2.resolvers.CraftableItemResolver.CraftFromPatternTask;
import appeng.crafting.v2.resolvers.EmitableItemResolver.EmitItemTask;
import appeng.crafting.v2.resolvers.ExtractItemResolver.ExtractItemTask;
import appeng.crafting.v2.resolvers.IgnoreMissingItemResolver.IgnoreMissingItemTask;
import appeng.crafting.v2.resolvers.SimulateMissingItemResolver.ConjureItemTask;
import appeng.util.Platform;
import appeng.util.item.AEItemStack;

/** Projects the resolver choices of a finished plan into the dependency graph's static snapshot. */
public final class CraftingPlanGraph {

    private final List<Card> cards = new ArrayList<>();
    private final Map<Recipe, Card> recipes = new LinkedHashMap<>();
    private final Map<IAEStack<?>, Card> materials = new HashMap<>(), external = new HashMap<>();
    private final Map<IAEStack<?>, List<Card>> producers = new LinkedHashMap<>();
    private final Set<IAEStack<?>> secondaryOutputs = new LinkedHashSet<>();
    private final Map<CraftFromPatternTask, Card> resolvedRecipes = new IdentityHashMap<>();
    private final ArrayDeque<Branch> branches = new ArrayDeque<>();
    private final List<Branch> resolved = new ArrayList<>();
    private final Map<Card, Long> roots = new LinkedHashMap<>();

    @Desugar
    private record Branch(CraftingRequest request, Card consumer) {}

    @Desugar
    private record Recipe(IAEStack<?> encoded, NBTTagList inputs, NBTTagList outputs) {}

    private static final class Card {

        final int id;
        final IAEStack<?> stack;
        final NBTTagCompound tag;
        final Map<Card, Long> demand = new LinkedHashMap<>();
        final List<Card> products = new ArrayList<>();

        Card(int id, IAEStack<?> stack) {
            this.id = id;
            this.stack = stack;
            tag = Platform.writeStackNBT(stack.copy().setStackSize(1), new NBTTagCompound());
        }

        void add(String field, long amount) {
            tag.setLong(field, tag.getLong(field) + amount);
        }
    }

    public static NBTTagCompound snapshot(CraftingJobV2<?> job) {
        return new CraftingPlanGraph().build(job.originalRequest);
    }

    private Card card(IAEStack<?> stack) {
        Card card = new Card(cards.size(), stack);
        cards.add(card);
        return card;
    }

    private Card recipe(CraftFromPatternTask task) {
        Recipe identity = new Recipe(
                AEItemStack.create(task.pattern.getPattern()),
                stacks(task.recipeInputs),
                stacks(task.recipeOutputs));
        Card recipe = recipes.computeIfAbsent(identity, key -> {
            IAEStack<?>[] outputs = task.recipeOutputs;
            Card card = card(outputs[0]);
            card.tag.setBoolean("pattern", true);
            card.tag.setTag("inputs", key.inputs);
            card.tag.setTag("outputs", key.outputs);
            for (int i = 0; i < outputs.length; i++) {
                producers.computeIfAbsent(outputs[i], ignored -> new ArrayList<>()).add(card);
                if (i > 0) secondaryOutputs.add(outputs[i]);
            }
            return card;
        });
        // Each run of a complex recipe can return a tool with different damage
        if (task.isComplex) {
            for (IAEStack<?> stack : task.getByproducts()) {
                List<Card> sources = producers.computeIfAbsent(stack, ignored -> new ArrayList<>());
                if (!sources.contains(recipe)) sources.add(recipe);
            }
        }
        return recipe;
    }

    private static NBTTagList stacks(IAEStack<?>[] stacks) {
        NBTTagList list = new NBTTagList();
        for (IAEStack<?> stack : stacks) list.appendTag(Platform.writeStackNBT(stack, new NBTTagCompound()));
        return list;
    }

    private Card product(IAEStack<?> stack) {
        List<Card> sources = producers.get(stack);
        if (sources != null && sources.size() == 1 && sources.get(0).stack.isSameType(stack)) return sources.get(0);
        return materials.computeIfAbsent(stack, key -> {
            Card material = card(key);
            if (sources != null) {
                for (Card producer : sources) {
                    producer.products.add(material);
                    if (producer.stack.isSameType(key)) producer.tag.setBoolean("separateOutput", true);
                }
            }
            return material;
        });
    }

    private NBTTagCompound build(CraftingRequest root) {
        branches.add(new Branch(root, null));
        while (!branches.isEmpty()) {
            Branch branch = branches.remove();
            resolved.add(branch);
            for (UsedResolverEntry use : branch.request.usedResolvers) {
                if (use == null || use.resolvedStack == null || use.resolvedStack.getStackSize() <= 0) continue;
                if (use.task instanceof CraftFromPatternTask task) {
                    Card recipe = recipe(task);
                    resolvedRecipes.put(task, recipe);
                    long runs = task.getTotalCraftsDone();
                    recipe.add("planned", runs * recipe.stack.getStackSize());
                    recipe.add("runsRemaining", runs);
                    for (CraftingRequest child : task.getChildRequests()) branches.add(new Branch(child, recipe));
                }
            }
        }
        for (Map.Entry<IAEStack<?>, List<Card>> entry : producers.entrySet()) {
            long primaryCount = entry.getValue().stream().filter(card -> card.stack.isSameType(entry.getKey())).count();
            for (Card source : entry.getValue()) {
                if (source.stack.isSameType(entry.getKey())) {
                    source.tag.setBoolean("multiplePatterns", primaryCount > 1);
                }
            }
        }
        for (IAEStack<?> output : secondaryOutputs) product(output);
        for (Branch branch : resolved) connect(branch);
        Card goal;
        if (roots.size() == 1) goal = roots.keySet().iterator().next();
        else {
            goal = materials.computeIfAbsent(root.stack, this::card);
            for (Card source : roots.keySet())
                if (source != goal && !source.products.contains(goal)) source.products.add(goal);
        }
        NBTTagList nodes = new NBTTagList(), edges = new NBTTagList();
        for (Card card : cards) {
            nodes.appendTag(card.tag);
            card.demand.forEach((to, amount) -> edge(edges, card, to, amount, false));
            for (Card to : card.products) edge(edges, card, to, 0, true);
        }
        NBTTagCompound snapshot = new NBTTagCompound();
        snapshot.setBoolean("full", true);
        snapshot.setBoolean("planning", true);
        snapshot.setInteger("goal", goal.id);
        snapshot.setLong("goalTotal", root.stack.getStackSize());
        snapshot.setTag("nodes", nodes);
        snapshot.setTag("edges", edges);
        return snapshot;
    }

    private void connect(Branch branch) {
        Map<IAEStack<?>, Long> byproducts = new HashMap<>();
        boolean countedByproducts = false;
        for (UsedResolverEntry use : branch.request.usedResolvers) {
            if (use == null || use.resolvedStack == null || use.resolvedStack.getStackSize() <= 0) continue;
            IAEStack<?> stack = use.resolvedStack;
            long amount = stack.getStackSize();
            if (use.task instanceof CraftFromPatternTask task) {
                Card recipe = resolvedRecipes.get(task);
                Card supplier = branch.consumer != null && recipe.stack.isSameType(stack) ? recipe : product(stack);
                supply(supplier, branch.consumer, amount);
                continue;
            }
            if (use.task instanceof ExtractItemTask<?>extract) {
                if (!countedByproducts) {
                    // One extract task per request can fulfill several concrete stacks
                    for (IAEStack<?> part : extract.removedFromByproducts)
                        byproducts.merge(part, part.getStackSize(), Long::sum);
                    countedByproducts = true;
                }
                long fromPlan = Math.min(amount, byproducts.getOrDefault(stack, 0L));
                if (fromPlan > 0) {
                    supplyByproduct(stack, branch.consumer, fromPlan);
                    byproducts.put(stack, byproducts.get(stack) - fromPlan);
                    amount -= fromPlan;
                }
            }
            if (amount <= 0) continue;
            Card leaf = external.computeIfAbsent(stack, this::card);
            leaf.tag.setBoolean("external", true);
            if (use.task instanceof ExtractItemTask<?>) leaf.add("available", amount);
            else if (use.task instanceof EmitItemTask) leaf.add("emitted", amount);
            else if (use.task instanceof ConjureItemTask || use.task instanceof IgnoreMissingItemTask)
                leaf.add("missing", amount);
            supply(leaf, branch.consumer, amount);
        }
    }

    private void supplyByproduct(IAEStack<?> stack, Card consumer, long amount) {
        // Reusing a tool between runs of the same recipe requires no link to another card
        List<Card> sources = producers.get(stack);
        if (sources != null && sources.size() == 1 && sources.get(0) == consumer) return;
        supply(product(stack), consumer, amount);
    }

    private void supply(Card source, Card consumer, long amount) {
        if (consumer == null) roots.merge(source, amount, Long::sum);
        else if (source != consumer) source.demand.merge(consumer, amount, Long::sum);
    }

    private static void edge(NBTTagList edges, Card from, Card to, long amount, boolean product) {
        NBTTagCompound edge = new NBTTagCompound();
        edge.setInteger("from", from.id);
        edge.setInteger("to", to.id);
        edge.setLong("remaining", amount);
        edge.setBoolean("product", product);
        edges.appendTag(edge);
    }
}
