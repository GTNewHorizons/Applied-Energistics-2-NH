package thaumicenergistics.common.network.packet.server;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.oredict.OreDictionary;

import appeng.api.config.Actionable;
import appeng.api.config.FuzzyMode;
import appeng.api.config.PowerMultiplier;
import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.items.storage.ItemViewCell;
import appeng.util.InventoryAdaptor;
import appeng.util.Platform;
import appeng.util.item.AEItemStack;
import appeng.util.item.OreHelper;
import appeng.util.item.OreReference;
import appeng.util.partitionlist.IPartitionList;
import cpw.mods.fml.common.network.ByteBufUtils;
import io.netty.buffer.ByteBuf;
import thaumcraft.api.crafting.IArcaneRecipe;
import thaumcraft.common.tiles.TileMagicWorkbench;
import thaumicenergistics.common.container.ContainerInternalCrafting;
import thaumicenergistics.common.container.ContainerPartArcaneCraftingTerminal;
import thaumicenergistics.common.integration.tc.ArcaneRecipeHelper;

public class Packet_S_NEIRecipe extends ThEServerPacket {

    private ItemStack[][] recipe = null;
    private NBTTagCompound nbt = null;

    @Override
    protected void readData(ByteBuf stream) {
        setRecipe(ByteBufUtils.readTag(stream));
    }

    public void setRecipe(NBTTagCompound comp) {
        nbt = comp;
        if (comp != null) {
            this.recipe = new ItemStack[9][];
            for (int x = 0; x < this.recipe.length; x++) {
                final NBTTagList list = comp.getTagList("#" + x, 10);
                if (list.tagCount() > 0) {
                    this.recipe[x] = new ItemStack[list.tagCount()];
                    for (int y = 0; y < list.tagCount(); y++) {
                        this.recipe[x][y] = ItemStack.loadItemStackFromNBT(list.getCompoundTagAt(y));
                    }
                }
            }
        }
    }

    /**
     * Allows subclasses to write data into the specified stream.
     *
     * @param stream
     */
    @Override
    protected void writeData(ByteBuf stream) {
        if (nbt != null) ByteBufUtils.writeTag(stream, nbt);
    }

    /**
     * Packet has been read and action can now take place.
     */
    @Override
    public void execute() {
        if (this.recipe == null) return;

        final EntityPlayerMP pmp = (EntityPlayerMP) player;
        final Container con = pmp.openContainer;

        if (con instanceof ContainerPartArcaneCraftingTerminal act) {

            InventoryCrafting testInv = new InventoryCrafting(new ContainerInternalCrafting(), 3, 3);
            for (int x = 0; x < 9; x++) {
                if (this.recipe[x] != null && this.recipe[x].length > 0) {
                    testInv.setInventorySlotContents(x, this.recipe[x][0]);
                }
            }
            IRecipe r = Platform.findMatchingRecipe(testInv, player.worldObj);
            IArcaneRecipe arcaneRecipe = r == null
                    ? ArcaneRecipeHelper.INSTANCE.findMatchingArcaneResult(testInv, 0, 9, this.player)
                    : null;
            IGrid grid = act.terminal.getGrid();
            if (grid == null) return;
            final IStorageGrid inv = grid.getCache(IStorageGrid.class);
            final IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
            final ISecurityGrid security = grid.getCache(ISecurityGrid.class);
            TileMagicWorkbench workbenchTile = ArcaneRecipeHelper.INSTANCE.createBridgeInventory(testInv, 0, 9);
            workbenchTile.setWorldObj(player.worldObj);
            if ((r != null || arcaneRecipe != null) && security != null
                    && security.hasPermission(player, SecurityPermissions.EXTRACT)) {
                final ItemStack is = r != null ? r.getCraftingResult(testInv)
                        : arcaneRecipe.getCraftingResult(workbenchTile);
                if (is == null) return;
                final MEStorage storage = inv.getInventory();
                final IPartitionList filter = ItemViewCell.createFilter(act.getViewCells());
                final IInventory craftMatrix = act.terminal.craftingGridInventory;
                final IInventory playerInventory = player.inventory;
                BaseActionSource as = new PlayerSource(player, act.terminal);
                for (int x = 0; x < 9; x++) {
                    final ItemStack patternItem = testInv.getStackInSlot(x);
                    ItemStack currentItem = craftMatrix.getStackInSlot(x);
                    if (currentItem != null) {
                        testInv.setInventorySlotContents(x, currentItem);
                        workbenchTile.setInventorySlotContents(x, currentItem);
                        final ItemStack newItemStack = r != null
                                ? (r.matches(testInv, pmp.worldObj) ? r.getCraftingResult(testInv) : null)
                                : (arcaneRecipe.matches(workbenchTile, pmp.worldObj, pmp)
                                        ? arcaneRecipe.getCraftingResult(workbenchTile)
                                        : null);
                        testInv.setInventorySlotContents(x, patternItem);
                        workbenchTile.setInventorySlotContents(x, patternItem);

                        if (newItemStack == null || !Platform.isSameItemPrecise(newItemStack, is)) {
                            final long inserted = StorageHelper.poweredInsert(
                                    energy,
                                    storage,
                                    AEItemKey.of(currentItem),
                                    currentItem.stackSize,
                                    as,
                                    Actionable.MODULATE);
                            craftMatrix.setInventorySlotContents(x, StorageHelper.notInserted(currentItem, inserted));
                            currentItem = craftMatrix.getStackInSlot(x);
                        }
                    }
                    if (patternItem != null && currentItem == null) {
                        ItemStack whichItem = r != null
                                ? Platform.extractItemsByRecipe(
                                        energy,
                                        as,
                                        storage,
                                        player.worldObj,
                                        r,
                                        is,
                                        testInv,
                                        patternItem,
                                        x,
                                        Actionable.MODULATE,
                                        filter)
                                : extractItemsByArcaneRecipe(
                                        energy,
                                        as,
                                        storage,
                                        player.worldObj,
                                        arcaneRecipe,
                                        is,
                                        workbenchTile,
                                        patternItem,
                                        x,
                                        Actionable.MODULATE,
                                        filter);
                        if (whichItem == null && this.recipe[x] != null) {
                            for (int y = 0; y < this.recipe[x].length; y++) {
                                final ItemStack candidate = this.recipe[x][y];
                                if (candidate == null || !this.isCandidateValidForSlot(
                                        r,
                                        arcaneRecipe,
                                        testInv,
                                        workbenchTile,
                                        pmp,
                                        x,
                                        candidate,
                                        is))
                                    continue;
                                final AEItemKey request = AEItemKey.of(candidate);
                                if (request != null && (filter == null || filter.isListed(request))) {
                                    final long extracted = StorageHelper
                                            .poweredExtract(energy, storage, request, 1, as, Actionable.MODULATE);
                                    if (extracted > 0) {
                                        whichItem = request.toStack(extracted);
                                        break;
                                    }
                                }
                            }
                        }

                        if (whichItem == null && playerInventory != null)
                            whichItem = extractItemFromPlayerInventory(player, patternItem);

                        craftMatrix.setInventorySlotContents(x, whichItem);
                    }
                    con.onCraftMatrixChanged(craftMatrix);
                }
            }
        }
    }

    ItemStack extractItemsByArcaneRecipe(final IEnergySource energySrc, final BaseActionSource mySrc,
            final MEStorage src, final World w, final IArcaneRecipe r, final ItemStack output,
            final TileMagicWorkbench workbenchTile, final ItemStack providedTemplate, final int slot,
            final Actionable realForFake, final IPartitionList filter) {
        if (energySrc.extractAEPower(1, Actionable.SIMULATE, PowerMultiplier.CONFIG) <= 0.9
                || providedTemplate == null) {
            return null;
        }

        final AEItemKey requestKey = AEItemKey.of(providedTemplate);
        if (filter == null || filter.isListed(requestKey)) {
            final long extracted = src.extract(requestKey, 1, realForFake, mySrc);
            if (extracted > 0) {
                energySrc.extractAEPower(1, realForFake, PowerMultiplier.CONFIG);
                return requestKey.toStack(extracted);
            }
        }

        final OreReference requestOres = OreHelper.INSTANCE.getReference(requestKey);
        if (requestOres == null && providedTemplate.getItemDamage() != OreDictionary.WILDCARD_VALUE
                && !providedTemplate.hasTagCompound()
                && !providedTemplate.isItemStackDamageable()) {
            return null;
        }

        final List<AEItemKey> substitutes = new ArrayList<>();
        src.visitAmounts((key, amount) -> {
            if (!(key instanceof AEItemKey candidate) || (filter != null && !filter.isListed(candidate))) {
                return true;
            }
            final ItemStack sh = candidate.getReadonlyStack();
            if ((Platform.isSameItemType(providedTemplate, sh)
                    || OreHelper.INSTANCE.sameOre(requestOres, OreHelper.INSTANCE.getReference(candidate)))
                    && !Platform.isSameItem(sh, output)) {
                workbenchTile.setInventorySlotContents(slot, candidate.toStack(1));
                if (r.matches(workbenchTile, w, player)
                        && Platform.isSameItem(r.getCraftingResult(workbenchTile), output)) {
                    substitutes.add(candidate);
                }
                workbenchTile.setInventorySlotContents(slot, providedTemplate);
            }
            return true;
        });

        for (AEItemKey substitute : substitutes) {
            final long extracted = src.extract(substitute, 1, realForFake, mySrc);
            if (extracted > 0) {
                workbenchTile.setInventorySlotContents(slot, substitute.toStack(1));
                energySrc.extractAEPower(1, realForFake, PowerMultiplier.CONFIG);
                return substitute.toStack(extracted);
            }
        }
        return null;
    }

    private ItemStack extractItemFromPlayerInventory(final EntityPlayer player, final ItemStack patternItem) {
        final InventoryAdaptor ia = InventoryAdaptor.getAdaptor(player, ForgeDirection.UNKNOWN);
        final AEItemStack request = AEItemStack.create(patternItem);
        final boolean checkFuzzy = request.isOre() || patternItem.getItemDamage() == OreDictionary.WILDCARD_VALUE
                || patternItem.hasTagCompound()
                || patternItem.isItemStackDamageable();
        return checkFuzzy ? ia.removeSimilarItems(1, patternItem, FuzzyMode.IGNORE_ALL, null)
                : ia.removeItems(1, patternItem, null);
    }

    private boolean isCandidateValidForSlot(final IRecipe recipe, final IArcaneRecipe arcaneRecipe,
            final InventoryCrafting testInv, final TileMagicWorkbench workbenchTile, final EntityPlayerMP player,
            final int slotIndex, final ItemStack candidate, final ItemStack expectedOutput) {
        final ItemStack originalTestSlot = testInv.getStackInSlot(slotIndex);
        final ItemStack originalWorkbenchSlot = workbenchTile.getStackInSlot(slotIndex);

        testInv.setInventorySlotContents(slotIndex, candidate);
        workbenchTile.setInventorySlotContents(slotIndex, candidate);

        final ItemStack candidateResult = recipe != null
                ? (recipe.matches(testInv, player.worldObj) ? recipe.getCraftingResult(testInv) : null)
                : (arcaneRecipe.matches(workbenchTile, player.worldObj, player)
                        ? arcaneRecipe.getCraftingResult(workbenchTile)
                        : null);

        testInv.setInventorySlotContents(slotIndex, originalTestSlot);
        workbenchTile.setInventorySlotContents(slotIndex, originalWorkbenchSlot);

        return candidateResult != null && Platform.isSameItemPrecise(candidateResult, expectedOutput);
    }
}
