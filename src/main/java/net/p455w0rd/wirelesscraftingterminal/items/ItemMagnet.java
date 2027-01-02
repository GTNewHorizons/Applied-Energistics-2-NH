package net.p455w0rd.wirelesscraftingterminal.items;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerPickupXpEvent;
import net.minecraftforge.oredict.OreDictionary;
import net.p455w0rd.wirelesscraftingterminal.api.IWirelessCraftingTerminalItem;
import net.p455w0rd.wirelesscraftingterminal.common.WCTGuiHandler;
import net.p455w0rd.wirelesscraftingterminal.common.utils.RandomUtils;
import net.p455w0rd.wirelesscraftingterminal.core.sync.network.NetworkHandler;
import net.p455w0rd.wirelesscraftingterminal.core.sync.packets.PacketMagnetFilter;
import net.p455w0rd.wirelesscraftingterminal.handlers.KeybindHandler;
import net.p455w0rd.wirelesscraftingterminal.handlers.LocaleHandler;
import net.p455w0rd.wirelesscraftingterminal.helpers.WTCGuiObject;
import net.p455w0rd.wirelesscraftingterminal.reference.Reference;

import org.apache.commons.lang3.text.WordUtils;
import org.lwjgl.input.Keyboard;

import com.google.common.base.Splitter;
import com.gtnewhorizon.gtnhlib.item.ItemStackNBT;

import appeng.api.config.Actionable;
import appeng.api.config.SecurityPermissions;
import appeng.api.implementations.guiobjects.IPortableCell;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.api.storage.data.IAEItemStack;
import appeng.client.input.KeyBindingHelper;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Jotato's amazing magnet item from QuantumFlux adapted for use in the Wireless Crafting Terminal
 *
 * @author p455w0rd, Jotato
 *
 */
public class ItemMagnet extends Item {

    private int distanceFromPlayer;
    public WTCGuiObject obj;
    public IPortableCell civ;
    public IEnergySource powerSrc;
    public MEStorage storage;
    public BaseActionSource mySrc;
    private ItemStack thisItemStack;
    private int pickupTimer = 0;

    public ItemMagnet() {
        super();
        setMaxStackSize(1);
        distanceFromPlayer = 16;
        canRepair = false;
        setMaxDamage(0);
        setTextureName(Reference.MODID + ":magnetCard");
    }

    @SideOnly(Side.CLIENT)
    @Override
    public boolean hasEffect(ItemStack item) {
        return isActivated(item);
    }

    public void setItemStack(ItemStack is) {
        thisItemStack = is;
    }

    @Override
    public boolean isDamageable() {
        return false;
    }

    public ItemStack getItemStack() {
        if (thisItemStack != null && (thisItemStack.getItem() instanceof ItemMagnet)) {
            return thisItemStack;
        }
        return null;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack is, EntityPlayer player, List list, boolean par4) {
        list.add(EnumChatFormatting.AQUA + "==============================");
        String shift = LocaleHandler.PressShift.getLocal().replace(
                "Shift",
                EnumChatFormatting.YELLOW + ""
                        + EnumChatFormatting.BOLD
                        + EnumChatFormatting.ITALIC
                        + "Shift"
                        + EnumChatFormatting.GRAY);
        if (isShiftKeyDown()) {
            ItemStack itemStack = getItemStack();

            String info = LocaleHandler.MagnetDesc.getLocal();
            for (String line : Splitter.on("\n").split(WordUtils.wrap(info, 37, "\n", false))) {
                list.add(line.trim());
            }

            list.add("");
            list.add(EnumChatFormatting.ITALIC + "" + LocaleHandler.MagnetDesc2.getLocal());

            if (isActivated(itemStack)) {
                if (KeybindHandler.openMagnetFilter.getKeyCode() != Keyboard.KEY_NONE) {
                    final String boundKey = KeyBindingHelper.getDisplayName(KeybindHandler.openMagnetFilter);
                    list.add(
                            EnumChatFormatting.ITALIC + LocaleHandler.OrPress.getLocal()
                                    + " "
                                    + EnumChatFormatting.YELLOW
                                    + EnumChatFormatting.BOLD
                                    + "["
                                    + boundKey
                                    + "]");
                }
                if (KeybindHandler.changeMagnetMode.getKeyCode() != Keyboard.KEY_NONE) {
                    final String boundKey2 = KeyBindingHelper.getDisplayName(KeybindHandler.changeMagnetMode);
                    list.add(
                            EnumChatFormatting.ITALIC + LocaleHandler.Press.getLocal()
                                    + " "
                                    + EnumChatFormatting.YELLOW
                                    + EnumChatFormatting.BOLD
                                    + "["
                                    + boundKey2
                                    + "] "
                                    + EnumChatFormatting.GRAY
                                    + EnumChatFormatting.ITALIC
                                    + LocaleHandler.ToSwitchMode.getLocal());
                }
            }

            list.add("");
            list.add(
                    LocaleHandler.Status.getLocal() + ": "
                            + (isActivated(is) ? EnumChatFormatting.GREEN + LocaleHandler.Active.getLocal()
                                    : EnumChatFormatting.RED + LocaleHandler.Inactive.getLocal()));
            if (is.getItemDamage() == 1) {
                list.add(EnumChatFormatting.WHITE + "  " + LocaleHandler.MagnetActiveDesc1.getLocal());
            } else if (is.getItemDamage() == 2) {
                list.add(EnumChatFormatting.WHITE + "  " + LocaleHandler.MagnetActiveDesc2.getLocal());
            }

            String white = LocaleHandler.Whitelisting.getLocal();
            String black = LocaleHandler.Blacklisting.getLocal();

            list.add(
                    LocaleHandler.FilterMode.getLocal() + ": "
                            + EnumChatFormatting.WHITE
                            + (getMode(is) ? white : black));
            String not = LocaleHandler.Not.getLocal();
            String ignoring = LocaleHandler.Ignoring.getLocal();
            String nbtData = LocaleHandler.NBTData.getLocal();
            String metaData = LocaleHandler.MetaData.getLocal();
            String usingOreDict = LocaleHandler.Using.getLocal() + " " + LocaleHandler.OreDict.getLocal();

            list.add((!doesMagnetUseOreDict() ? " " + not : EnumChatFormatting.GREEN) + " " + usingOreDict);
            list.add((!doesMagnetIgnoreNBT() ? " " + not : EnumChatFormatting.GREEN) + " " + ignoring + " " + nbtData);
            list.add(
                    (!doesMagnetIgnoreMeta() ? " " + not : EnumChatFormatting.GREEN) + " " + ignoring + " " + metaData);

            List<ItemStack> filteredItems = getFilteredItems(itemStack);

            if (filteredItems != null) {
                list.add("");
                list.add(EnumChatFormatting.GRAY + LocaleHandler.FilteredItems.getLocal() + ":");
                for (int i = 0; i < filteredItems.size(); i++) {
                    list.add("  " + filteredItems.get(i).getDisplayName());
                }
            }

            list.add("");
            String onlyWorks = LocaleHandler.OnlyWorks.getLocal();
            for (String line : Splitter.on("\n").split(WordUtils.wrap(onlyWorks, 27, "\n", false))) {
                list.add(
                        EnumChatFormatting.WHITE + ""
                                + EnumChatFormatting.BOLD
                                + EnumChatFormatting.ITALIC
                                + line.trim());
            }

        } else {
            list.add(shift);
        }
    }

    @SideOnly(Side.CLIENT)
    public static boolean isShiftKeyDown() {
        return Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);

    }

    @Override
    public ItemStack onItemRightClick(ItemStack item, World world, EntityPlayer player) {
        if (player.isSneaking()) {
            // The mode is synced to the client with the item, so switching it on the client would show the message
            // twice.
            if (!world.isRemote) {
                switchMagnetMode(item, player);
            }
        } else if (world.isRemote) {
            if (!RandomUtils.isMagnetInitialized(item)) {
                NetworkHandler.instance.sendToServer(new PacketMagnetFilter(0, true));
            }
        } else {
            int x = (int) player.posX;
            int y = (int) player.posY;
            int z = (int) player.posZ;
            WCTGuiHandler.launchGui(Reference.GUI_MAGNET, player, world, x, y, z);
        }
        return item;
    }

    public void switchMagnetMode(ItemStack item, EntityPlayer player) {
        if (item.getItemDamage() == 0) {
            item.setItemDamage(1);
            player.addChatMessage(new ChatComponentTranslation(LocaleHandler.MagnetMode2.getUnlocalized()));
        } else if (item.getItemDamage() == 1) {
            item.setItemDamage(2);
            player.addChatMessage(new ChatComponentTranslation(LocaleHandler.MagnetMode3.getUnlocalized()));
        } else {
            item.setItemDamage(0);
            player.addChatMessage(new ChatComponentTranslation(LocaleHandler.MagnetMode1.getUnlocalized()));
        }
    }

    public void doMagnet(ItemStack item, World world, EntityPlayer player, ItemStack wirelessTerm) {
        if (world.isRemote) {
            return;
        }
        if (getItemStack() == null) {
            return;
        }
        if (!isActivated(item)) {
            return;
        }
        if (player == null) {
            return;
        }
        if (player.isSneaking()) {
            return;
        }

        final List<EntityItem> entityItems = getEntitiesInRange(
                EntityItem.class,
                world,
                (int) player.posX,
                (int) player.posY,
                (int) player.posZ,
                distanceFromPlayer);
        for (EntityItem itemToGet : entityItems) {
            // func_145800_j = player that dropped the item if any
            if (itemToGet.func_145800_j() != null && itemToGet.func_145800_j().equals(player.getCommandSenderName())) {
                continue;
            }

            EntityPlayer closestPlayer = world.getClosestPlayerToEntity(itemToGet, distanceFromPlayer);

            if (closestPlayer != null && closestPlayer != player) {
                continue;
            }

            if (itemToGet.delayBeforeCanPickup > 0) {
                itemToGet.delayBeforeCanPickup = 0;
            }
            itemToGet.motionX = itemToGet.motionY = itemToGet.motionZ = 0;
            itemToGet.setPosition(
                    player.posX - 0.2 + (world.rand.nextDouble() * 0.4),
                    player.posY - 0.6,
                    player.posZ - 0.2 + (world.rand.nextDouble() * 0.4));
            // EntityTracker only syncs item positions every 20 ticks and skips small velocity changes,
            // so force both; otherwise the client keeps simulating the item with its old motion.
            itemToGet.isAirBorne = true; // force position update
            itemToGet.velocityChanged = true; // force velocity update
        }

        // xp
        final List<EntityXPOrb> xpOrbs = getEntitiesInRange(
                EntityXPOrb.class,
                world,
                (int) player.posX,
                (int) player.posY,
                (int) player.posZ,
                distanceFromPlayer);
        for (EntityXPOrb orb : xpOrbs) {
            if (orb.field_70532_c == 0 && orb.isEntityAlive()) {
                if (MinecraftForge.EVENT_BUS.post(new PlayerPickupXpEvent(player, orb))) continue;
                world.playSoundAtEntity(
                        player,
                        "random.orb",
                        0.1F,
                        0.5F * ((world.rand.nextFloat() - world.rand.nextFloat()) * 0.7F + 1.8F));
                player.onItemPickup(orb, 1);
                player.addExperience(orb.xpValue);
                orb.setDead();
            }
        }
    }

    public void doVanillaPickup(EntityItem itemToGet, EntityPlayer player, ItemStack itemStackToGet, World world,
            int stackSize) {
        if (pickupTimer < 100) {
            pickupTimer++;
            return;
        }
        pickupTimer = 0;
        if (itemToGet.getDistanceToEntity(player) <= 2.0F) {
            if (player.inventory.addItemStackToInventory(itemStackToGet)) {
                player.onItemPickup(itemToGet, stackSize);
                world.playSoundAtEntity(
                        player,
                        "random.pop",
                        0.15F,
                        ((world.rand.nextFloat() - world.rand.nextFloat()) * 0.7F + 1.0F) * 2.0F);
            }
        }
    }

    private boolean doesMagnetIgnoreNBT() {
        final ItemStack is = getItemStack();
        return is != null && ItemStackNBT.getBoolean(is, "IgnoreNBT");
    }

    private boolean doesMagnetIgnoreMeta() {
        final ItemStack is = getItemStack();
        return is != null && ItemStackNBT.getBoolean(is, "IgnoreMeta");
    }

    private boolean doesMagnetUseOreDict() {
        final ItemStack is = getItemStack();
        return is != null && ItemStackNBT.getBoolean(is, "UseOreDict");
    }

    private boolean areOresEqual(ItemStack is1, ItemStack is2) {
        int[] list1 = OreDictionary.getOreIDs(is1);
        int[] list2 = OreDictionary.getOreIDs(is2);
        for (int element : list1) {
            for (int element2 : list2) {
                if (element == element2) {
                    return true;
                }
            }
        }
        return false;
    }

    public boolean isItemFiltered(ItemStack is, List<ItemStack> itemList) {
        if (is != null && itemList != null) {
            for (int i = 0; i < itemList.size(); i++) {
                ItemStack thisStack = itemList.get(i);
                // use oredict
                if (doesMagnetUseOreDict()) {
                    if (areOresEqual(is, thisStack)) {
                        // if (OreDictionary.itemMatches(is, thisStack, false)) {
                        return true;
                    }
                }
                // ignore meta & nbt
                if (doesMagnetIgnoreMeta() && doesMagnetIgnoreNBT()) {
                    if (is.getItem().equals(thisStack.getItem())) {
                        return true;
                    }
                }
                // ignore meta only
                else if (doesMagnetIgnoreMeta() && !doesMagnetIgnoreNBT()) {
                    if (ItemStack.areItemStackTagsEqual(is, thisStack) && is.getItem() == thisStack.getItem()) {
                        return true;
                    }
                }
                // ignore nbt only
                else if (!doesMagnetIgnoreMeta() && doesMagnetIgnoreNBT() && is.getItem() == thisStack.getItem()) {
                    if (isMetaEqual(is, thisStack)) {
                        return true;
                    }
                }
                // ignore nothing/don't use oredict--must be exact match
                else {
                    if (isMetaEqual(is, thisStack) && ItemStack.areItemStackTagsEqual(is, thisStack)
                            && is.getItem() == thisStack.getItem()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean isMetaEqual(ItemStack is1, ItemStack is2) {
        return is1.getItemDamage() == is2.getItemDamage();
    }

    public boolean hasNetworkAccess(final SecurityPermissions perm, final boolean requirePower, EntityPlayer player,
            ItemStack wirelessTerm) {
        if (player.capabilities.isCreativeMode) {
            return true;
        }
        final IGrid g = obj.getGrid();
        if (g != null) {
            if (requirePower) {
                final IEnergyGrid eg = g.getCache(IEnergyGrid.class);
                if (!eg.isNetworkPowered()) {
                    return false;
                }
            }

            final ISecurityGrid sg = g.getCache(ISecurityGrid.class);
            if (sg.hasPermission(player, perm)) {
                return true;
            }
        }
        return false;
    }

    public List<ItemStack> getFilteredItems(ItemStack magnetItem) {
        if (magnetItem == null) {
            return null;
        }
        if (magnetItem.getItem() instanceof ItemMagnet) {
            if (magnetItem.hasTagCompound()) {
                NBTTagCompound nbtTC = magnetItem.getTagCompound();
                if (!nbtTC.hasKey("MagnetFilter")) {
                    return null;
                }
                NBTTagList tagList = nbtTC.getTagList("MagnetFilter", 10);
                if (tagList.tagCount() > 0 && tagList != null) {
                    List<ItemStack> itemList = new ArrayList<ItemStack>();
                    for (int i = 0; i < tagList.tagCount(); i++) {
                        itemList.add(ItemStack.loadItemStackFromNBT(tagList.getCompoundTagAt(i)));
                    }
                    return itemList;
                }
            }
        }
        return null;
    }

    public boolean doInject(IAEItemStack ais, int stackSize, EntityPlayer player, EntityItem itemToGet,
            ItemStack itemStackToGet, World world) {
        final long inserted = StorageHelper
                .poweredInsert(powerSrc, storage, ais.getKey(), ais.getStackSize(), mySrc, Actionable.MODULATE);
        if (inserted <= 0 || inserted < ais.getStackSize()) {
            player.onItemPickup(itemToGet, stackSize);
            player.inventory.addItemStackToInventory(itemStackToGet);
            world.playSoundAtEntity(
                    player,
                    "random.pop",
                    0.15F,
                    ((world.rand.nextFloat() - world.rand.nextFloat()) * 0.7F + 1.0F) * 2.0F);
            return false;
        }
        return true;
    }

    public boolean isBoosterInstalled(ItemStack wirelessTerm) {
        if (wirelessTerm.getItem() instanceof IWirelessCraftingTerminalItem) {
            if (wirelessTerm.hasTagCompound()) {
                NBTTagList boosterNBTList = wirelessTerm.getTagCompound().getTagList("BoosterSlot", 10);
                if (boosterNBTList != null) {
                    NBTTagCompound boosterTagCompound = boosterNBTList.getCompoundTagAt(0);
                    if (boosterTagCompound != null) {
                        ItemStack boosterCard = ItemStack.loadItemStackFromNBT(boosterTagCompound);
                        if (boosterCard != null) {
                            return (boosterCard.getItem() instanceof ItemInfinityBooster);
                        }
                    }
                }
            }
        }
        return false;
    }

    // true=whitelist (default:whitelist)
    public boolean getMode(ItemStack magnetItem) {
        if (magnetItem.getItem() instanceof ItemMagnet) {
            if (magnetItem.hasTagCompound()) {
                NBTTagCompound nbtTC = magnetItem.getTagCompound();
                if (nbtTC.hasKey("Whitelisting")) {
                    return nbtTC.getBoolean("Whitelisting");
                }
            }
        }
        return true;
    }

    public static <T extends Entity> List<T> getEntitiesInRange(Class<T> entityType, World world, int x, int y, int z,
            int distance) {
        return world.getEntitiesWithinAABB(
                entityType,
                AxisAlignedBB.getBoundingBox(
                        x - distance,
                        y - distance,
                        z - distance,
                        x + distance,
                        y + distance,
                        z + distance));
    }

    public ItemStack getStack() {
        return this.getStack(1);
    }

    public ItemStack getStack(final int size) {
        return new ItemStack(this, size);
    }

    public boolean isActivated(ItemStack item) {
        if (item == null) {
            return false;
        }
        return item.getItemDamage() != 0;
    }

    @Override
    public int getMaxItemUseDuration(ItemStack stack) {
        return 1;
    }

}
