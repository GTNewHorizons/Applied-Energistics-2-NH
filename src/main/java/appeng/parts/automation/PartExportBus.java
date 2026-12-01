/*
 * This file is part of Applied Energistics 2. Copyright (c) 2013 - 2014, AlgorithmX2, All rights reserved. Applied
 * Energistics 2 is free software: you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any
 * later version. Applied Energistics 2 is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General
 * Public License for more details. You should have received a copy of the GNU Lesser General Public License along with
 * Applied Energistics 2. If not, see <http://www.gnu.org/licenses/lgpl>.
 */

package appeng.parts.automation;

import static appeng.util.item.AEItemStackType.ITEM_STACK_TYPE;

import java.util.function.Predicate;

import net.minecraft.item.ItemStack;

import appeng.api.config.FuzzyMode;
import appeng.api.config.Settings;
import appeng.api.config.Upgrades;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageCandidateQuery;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStackType;
import appeng.helpers.Reflected;
import appeng.me.GridAccessException;
import appeng.util.InventoryAdaptor;
import appeng.util.partitionlist.OreFilterPartitionList;

public class PartExportBus extends PartBaseExportBus<IAEItemStack> implements ICraftingRequester {

    @Reflected
    public PartExportBus(final ItemStack is) {
        super(is);

        this.getConfigManager().registerSetting(Settings.FUZZY_MODE, FuzzyMode.IGNORE_ALL);
    }

    @Override
    public int calculateAmountToSend() {
        int toSend = switch (this.getInstalledUpgrades(Upgrades.SPEED)) {
            case 1 -> 8;
            case 2 -> 32;
            case 3 -> 64;
            case 4 -> 96;
            default -> 1;
        };

        switch (this.getInstalledUpgrades(Upgrades.SUPERSPEED)) {
            case 1 -> toSend += 16;
            case 2 -> toSend += 16 * 8;
            case 3 -> toSend += 16 * 8 * 8;
            case 4 -> toSend += 16 * 8 * 8 * 8;
        }

        switch (this.getInstalledUpgrades(Upgrades.SUPERLUMINALSPEED)) {
            case 1 -> toSend += 131_072;
            case 2 -> toSend += 131_072 * 8;
            case 3 -> toSend += 131_072 * 8 * 8;
            case 4 -> toSend += 131_072 * 8 * 8 * 8;
        }

        return toSend;
    }

    @Override
    protected boolean supportFuzzy() {
        return true;
    }

    @Override
    protected boolean supportOreDict() {
        return true;
    }

    @Override
    protected void doFuzzy(IAEItemStack aes, FuzzyMode fzMode, IEnergyGrid energy, MEStorage gridInv) {
        this.pushCandidates(StorageCandidateQuery.fuzzy(aes.getKey(), fzMode), energy, gridInv);
    }

    @Override
    protected void doOreDict(IEnergyGrid energy, MEStorage gridInv) {
        if (!oreFilterString.isEmpty()) {
            if (filterPredicate == null) filterPredicate = OreFilterPartitionList.makeFilter(oreFilterString);
            final Predicate<AEItemKey> predicate = this.filterPredicate;
            if (predicate == null) return;

            this.pushCandidates(
                    StorageCandidateQuery.filter(key -> key instanceof AEItemKey itemKey && predicate.test(itemKey)),
                    energy,
                    gridInv);
        }
    }

    private void pushCandidates(StorageCandidateQuery query, IEnergyGrid energy, MEStorage gridInv) {
        try {
            this.getProxy().getStorage().forEachStoredCandidate(query, (key, amount) -> {
                this.pushItemIntoTarget(energy, gridInv, (IAEItemStack) key.toAEStack(amount));
                return this.itemToSend > 0;
            });
        } catch (final GridAccessException e) {
            // :P
        }
    }

    @Override
    protected int getAdaptorFlags() {
        return InventoryAdaptor.ALLOW_ITEMS | InventoryAdaptor.FOR_INSERTS;
    }

    @Override
    public IAEStackType<IAEItemStack> getStackType() {
        return ITEM_STACK_TYPE;
    }
}
