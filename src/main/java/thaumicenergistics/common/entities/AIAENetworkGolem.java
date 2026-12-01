package thaumicenergistics.common.entities;

import net.minecraft.entity.ai.EntityAIBase;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;

import org.jspecify.annotations.Nullable;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.common.entities.golems.EntityGolemBase;
import thaumicenergistics.common.grid.WirelessAELink;
import thaumicenergistics.common.integration.tc.GolemUpgradeTypes;
import thaumicenergistics.common.items.ItemGolemWirelessBackpack;
import thaumicenergistics.common.storage.AEEssentiaKey;

/**
 * Base AI script for golems wearing the {@link ItemGolemWirelessBackpack}.
 *
 * @author Nividica
 *
 */
public abstract class AIAENetworkGolem extends EntityAIBase {

    protected class NetworkHandler extends WirelessAELink {

        /**
         * The maximum number of items the golem can inject/extract per update.
         */
        private final int maxItemRate;

        /**
         * The maximum amount of fluid, in mb, the golem can inject/extract per update.
         */
        private final int maxFluidRate;

        /**
         * The maximum amount of essentia the golem can inject/extract per update.
         */
        private final int maxEssentiaRate;

        /**
         * Data associated with the wireless state of the backpack.
         */
        public final WirelessGolemHandler.WirelessServerData wirelessStateData;

        public NetworkHandler(final WirelessGolemHandler.WirelessServerData wsd, final int maxItems,
                final int maxFluids, final int maxEssentia) {
            // Call super
            super(null, wsd.encryptionKey);

            // Set maximums
            this.maxItemRate = maxItems;
            this.maxFluidRate = maxFluids;
            this.maxEssentiaRate = maxEssentia;

            // Set state data
            this.wirelessStateData = wsd;

            // Attempt to connect to AP
            this.isConnected();
        }

        @Override
        protected int getUserPositionX() {
            return (int) AIAENetworkGolem.this.golem.posX;
        }

        @Override
        protected int getUserPositionY() {
            return (int) AIAENetworkGolem.this.golem.posY;
        }

        @Override
        protected int getUserPositionZ() {
            return (int) AIAENetworkGolem.this.golem.posZ;
        }

        @Override
        protected World getUserWorld() {
            return AIAENetworkGolem.this.golem.worldObj;
        }

        @Override
        protected boolean hasPowerToCommunicate() {
            // MAGIC GOLEM POWER! YEAH!!
            return true;
        }

        /**
         * Reduces {@code stack.stackSize} by the deposited amount.
         */
        public void depositStack(final ItemStack stack) {
            MEStorage storage = this.getInventory();
            if (storage == null) {
                return;
            }

            final long deposited = StorageHelper.poweredInsert(
                    this.getEnergyGrid(),
                    storage,
                    AEItemKey.of(stack),
                    Math.min(stack.stackSize, this.maxItemRate),
                    this.actionSource,
                    Actionable.MODULATE);
            stack.stackSize -= (int) deposited;
        }

        public long extractEssentia(final Aspect aspect, final int amount, final Actionable mode) {
            MEStorage storage = this.getInventory();
            if (storage == null) {
                return 0;
            }

            return storage
                    .extract(AEEssentiaKey.of(aspect), Math.min(amount, this.maxEssentiaRate), mode, this.actionSource);
        }

        public @Nullable FluidStack extractFluid(final FluidStack target) {
            MEStorage storage = this.getInventory();
            if (storage == null) {
                return null;
            }

            IEnergyGrid eGrid = this.getEnergyGrid();
            if (eGrid == null) {
                return null;
            }

            long requestSize = Math.min(target.amount, this.maxFluidRate);
            double pwrReq = requestSize / 100.0;
            if (eGrid.extractAEPower(pwrReq, Actionable.SIMULATE, PowerMultiplier.CONFIG) < pwrReq) {
                return null;
            }

            final long extracted = storage
                    .extract(AEFluidKey.of(target), requestSize, Actionable.MODULATE, this.actionSource);
            if (extracted <= 0) {
                return null;
            }

            pwrReq = extracted / 100.0;
            eGrid.extractAEPower(pwrReq, Actionable.MODULATE, PowerMultiplier.CONFIG);

            final FluidStack result = target.copy();
            result.amount = (int) extracted;
            return result;
        }

        public @Nullable ItemStack extractStack(final ItemStack target) {
            MEStorage storage = this.getInventory();
            if (storage == null) {
                return null;
            }

            final long extracted = StorageHelper.poweredExtract(
                    this.getEnergyGrid(),
                    storage,
                    AEItemKey.of(target),
                    Math.min(target.stackSize, this.maxItemRate),
                    this.actionSource,
                    Actionable.MODULATE);
            if (extracted <= 0) {
                return null;
            }

            final ItemStack result = target.copy();
            result.stackSize = (int) extracted;
            return result;
        }

        public long insertEssentia(final Aspect aspect, final int amount) {
            MEStorage storage = this.getInventory();
            if (storage == null) {
                return 0;
            }

            return storage.insert(
                    AEEssentiaKey.of(aspect),
                    Math.min(amount, this.maxEssentiaRate),
                    Actionable.MODULATE,
                    this.actionSource);
        }

        /**
         * Checks if the network can be interacted with.
         *
         * @return
         */
        @Override
        public boolean isConnected() {
            // Connected to network?
            this.wirelessStateData.isInRange = super.isConnected();
            return this.wirelessStateData.isInRange;
        }
    }

    private static final int NETWORK_COOLDOWN = 20;

    /**
     * <PRE>
     * Base     100, 250, 500
     * Advanced 200, 500, 1000
     * </PRE>
     */
    private static final int[] FLUID_RATES = new int[] { 100, 250, 500 };

    /**
     * <PRE>
     * Base      8, 24, 32
     * Advanced 16, 48, 64
     * </PRE>
     */
    private static final int[] ITEM_RATES = new int[] { 8, 24, 32 };

    /**
     * <PRE>
     * Base     4, 12, 16
     * Advanced 8, 24, 32
     * </PRE>
     */
    private static final int[] ESS_RATES = new int[] { 4, 12, 16 };

    /**
     * How many ticks until the golem can interact with the network again.
     */
    private int actionTimer = 0;

    /**
     * Handles AE network communication.
     */
    public final NetworkHandler network;

    /**
     * The golem the script is attached to.
     */
    protected final EntityGolemBase golem;

    public AIAENetworkGolem(final EntityGolemBase golem, final WirelessGolemHandler.WirelessServerData wsd) {
        // Set the golem
        this.golem = golem;

        // Get rate multiplier
        int rateMult = (golem.advanced ? 2 : 1);

        // Get number of order upgrades
        int orderUpgrades = this.golem.getUpgradeAmount(GolemUpgradeTypes.Order.upgradeID);
        if (orderUpgrades > 2) {
            orderUpgrades = 2;
        } else if (orderUpgrades < 0) {
            orderUpgrades = 0;
        }

        // Set interaction maximums
        int maxItems = AIAENetworkGolem.ITEM_RATES[orderUpgrades] * rateMult;
        int maxEssentia = AIAENetworkGolem.ESS_RATES[orderUpgrades] * rateMult;
        int maxFluids = AIAENetworkGolem.FLUID_RATES[orderUpgrades] * rateMult;

        // Create the network handler
        this.network = new NetworkHandler(wsd, maxItems, maxFluids, maxEssentia);
    }

    /**
     * Called to decrement the action timer.
     *
     * @return True if cooled down.
     */
    private boolean cooledDown() {
        if (this.actionTimer > 0) {
            --this.actionTimer;
            return false;
        }
        return true;
    }

    /**
     *
     */
    private void restartNetworkCooldown() {
        // Reset network timer
        this.actionTimer = AIAENetworkGolem.NETWORK_COOLDOWN;
    }

    /**
     * Return true if network interaction is required this update.
     *
     * @return
     */
    protected abstract boolean needsNetworkNow();

    @Override
    public final boolean shouldExecute() {
        // Check the network timer
        if (this.cooledDown()) {
            this.restartNetworkCooldown();

            // IsConnected needs to be checked before needsNetwork
            // This ensures the wireless state data is kept up-to-date
            if (this.network.isConnected()) {
                return this.needsNetworkNow();
            }
        }
        return false;
    }

    @Override
    public abstract void updateTask();
}
