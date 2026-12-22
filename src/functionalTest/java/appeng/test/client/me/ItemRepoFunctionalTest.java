package appeng.test.client.me;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;

import org.junit.jupiter.api.Test;

import appeng.api.config.SortDir;
import appeng.api.config.SortOrder;
import appeng.api.config.ViewItems;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.client.gui.widgets.ISortSource;
import appeng.client.me.ItemRepo;
import appeng.me.cache.ItemFlowGridCache.FlowRate;
import appeng.util.ItemSorters;

public class ItemRepoFunctionalTest {

    private static class MutableSortSource implements ISortSource {

        Enum sortBy = SortOrder.NAME;
        Enum sortDir = SortDir.ASCENDING;
        Enum display = ViewItems.ALL;

        @Override
        public Enum getSortBy() {
            return sortBy;
        }

        @Override
        public Enum getSortDir() {
            return sortDir;
        }

        @Override
        public Enum getSortDisplay() {
            return display;
        }
    }

    private static class Fixture {

        final MutableSortSource sort = new MutableSortSource();
        final ItemRepo repo = new ItemRepo(() -> 0, sort);
    }

    private static Fixture newFixture() {
        final Fixture fixture = new Fixture();
        fixture.repo.postUpdate(AEItemKey.of(Items.stick), 5, false);
        fixture.repo.postUpdate(AEItemKey.of(Items.apple), 3, false);
        fixture.repo.postUpdate(AEItemKey.of(Item.getItemFromBlock(Blocks.dirt)), 1, false);
        fixture.repo.updateView();
        return fixture;
    }

    private static List<AEKey> viewList(final ItemRepo repo) {
        final List<AEKey> view = new ArrayList<>();
        for (int i = 0; i < repo.size(); i++) {
            view.add(repo.getReferenceKey(i));
        }
        return view;
    }

    private static AEKey findItem(final ItemRepo repo, final Item item) {
        for (int i = 0; i < repo.size(); i++) {
            if (repo.getReferenceKey(i) instanceof AEItemKey itemKey && itemKey.getItem() == item) {
                return itemKey;
            }
        }
        return null;
    }

    private static void assertNameSorted(final ItemRepo repo) {
        final List<AEKey> view = viewList(repo);
        final List<AEKey> expected = new ArrayList<>(view);
        expected.sort(ItemSorters.CONFIG_BASED_SORT_BY_NAME);
        assertEquals(expected, view);
    }

    @Test
    void nameSortMatchesUncachedComparator() {
        final Fixture fixture = newFixture();

        assertNameSorted(fixture.repo);
    }

    @Test
    void countOnlyUpdateSkipsRebuild() {
        final Fixture fixture = newFixture();

        fixture.repo.postUpdate(AEItemKey.of(Items.stick), 7, false);
        assertFalse(fixture.repo.updateViewIfChanged());

        assertNotNull(findItem(fixture.repo, Items.stick));
        assertEquals(7, fixture.repo.getStoredAmount(AEItemKey.of(Items.stick)));
    }

    @Test
    void visibilityChangesRebuild() {
        final Fixture fixture = newFixture();

        fixture.repo.postUpdate(AEItemKey.of(Items.stick), 0, false);
        assertTrue(fixture.repo.updateViewIfChanged());
        assertNull(findItem(fixture.repo, Items.stick));

        fixture.repo.postUpdate(AEItemKey.of(Items.bread), 2, false);
        assertTrue(fixture.repo.updateViewIfChanged());
        assertNotNull(findItem(fixture.repo, Items.bread));

        assertNameSorted(fixture.repo);
    }

    @Test
    void amountSortRebuildsOnCountChange() {
        final Fixture fixture = newFixture();
        fixture.sort.sortBy = SortOrder.AMOUNT;
        fixture.repo.updateView();

        final AEKey dirt = AEItemKey.of(Item.getItemFromBlock(Blocks.dirt));
        fixture.repo.postUpdate(dirt, 10, false);
        assertTrue(fixture.repo.updateViewIfChanged());

        assertEquals(dirt, fixture.repo.getReferenceKey(0));
    }

    @Test
    void flowRatesRebuildOnlyInFlowingMode() {
        final Fixture fixture = newFixture();

        final Map<AEKey, FlowRate> rates = new HashMap<>();
        rates.put(AEItemKey.of(Items.apple), new FlowRate(1, 0));
        fixture.repo.updateFlowRates(rates);
        assertFalse(fixture.repo.updateViewIfChanged());

        fixture.sort.display = ViewItems.FLOWING;
        fixture.repo.updateView();
        assertEquals(1, fixture.repo.size());
        assertNotNull(findItem(fixture.repo, Items.apple));

        fixture.repo.updateFlowRates(new HashMap<>());
        assertTrue(fixture.repo.updateViewIfChanged());
        assertEquals(0, fixture.repo.size());
    }

    @Test
    void pausedUpdateAppendsWithoutResort() {
        final Fixture fixture = newFixture();

        final List<AEKey> before = viewList(fixture.repo);
        fixture.repo.setPaused(true);
        fixture.repo.postUpdate(AEItemKey.of(Items.bread), 2, false);
        assertTrue(fixture.repo.updateViewIfChanged());

        final List<AEKey> after = viewList(fixture.repo);
        assertEquals(before, after.subList(0, 3));
        assertEquals(AEItemKey.of(Items.bread), after.get(after.size() - 1));
    }

    @Test
    void sortKeysPrunedAfterChurn() {
        final Fixture fixture = newFixture();

        for (int meta = 1; meta <= 600; meta++) {
            fixture.repo.postUpdate(AEItemKey.of(Items.stick, meta), 1, false);
        }
        fixture.repo.updateView();
        assertEquals(603, fixture.repo.getSortKeyCount());

        for (int meta = 1; meta <= 600; meta++) {
            fixture.repo.postUpdate(AEItemKey.of(Items.stick, meta), 0, false);
        }
        fixture.repo.updateView();
        assertEquals(3, fixture.repo.getSortKeyCount());
        assertNotNull(fixture.repo.peekSortKey(AEItemKey.of(Items.apple)));

        for (int meta = 601; meta <= 1200; meta++) {
            fixture.repo.postUpdate(AEItemKey.of(Items.stick, meta), 1, false);
        }
        fixture.repo.updateView();
        assertEquals(603, fixture.repo.getSortKeyCount());
        assertNameSorted(fixture.repo);
    }

    @Test
    void bouncingItemKeepsSortKey() {
        final Fixture fixture = newFixture();
        final Object keyBefore = fixture.repo.peekSortKey(AEItemKey.of(Items.stick));
        assertNotNull(keyBefore);

        fixture.repo.postUpdate(AEItemKey.of(Items.stick), 0, false);
        fixture.repo.updateView();
        assertNull(findItem(fixture.repo, Items.stick));

        fixture.repo.postUpdate(AEItemKey.of(Items.stick), 4, false);
        fixture.repo.updateView();
        assertSame(keyBefore, fixture.repo.peekSortKey(AEItemKey.of(Items.stick)));
    }

    @Test
    void pruneKeepsKeysOfFilteredLiveStacks() {
        final Fixture fixture = newFixture();
        final Object appleKey = fixture.repo.peekSortKey(AEItemKey.of(Items.apple));
        assertNotNull(appleKey);

        fixture.repo.postUpdate(AEItemKey.of(Items.apple), 0, true);
        fixture.sort.display = ViewItems.STORED;
        for (int meta = 1; meta <= 600; meta++) {
            fixture.repo.postUpdate(AEItemKey.of(Items.stick, meta), 1, false);
        }
        fixture.repo.updateView();
        assertNull(findItem(fixture.repo, Items.apple));

        for (int meta = 1; meta <= 600; meta++) {
            fixture.repo.postUpdate(AEItemKey.of(Items.stick, meta), 0, false);
        }
        fixture.repo.updateView();
        assertEquals(3, fixture.repo.getSortKeyCount());
        assertSame(appleKey, fixture.repo.peekSortKey(AEItemKey.of(Items.apple)));
    }
}
