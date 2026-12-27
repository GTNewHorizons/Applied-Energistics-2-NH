package appeng.container.implementations;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;

import appeng.api.config.Settings;
import appeng.api.config.YesNo;
import appeng.container.slot.AppEngSlot;
import appeng.container.sync.handlers.ConfigEnumSyncHandler;
import appeng.tile.misc.TileCrystalGrowthChamber;
import appeng.util.Platform;

public class ContainerCrystalGrowthChamber extends ContainerUpgradeable {

    private final TileCrystalGrowthChamber ti;
    private final ConfigEnumSyncHandler<YesNo> autoEjectSync;

    public ContainerCrystalGrowthChamber(final InventoryPlayer ip, final TileCrystalGrowthChamber te) {
        super(ip, te);
        ti = te;
        autoEjectSync = syncRegistrar()
                .configEnum("autoEject", Settings.AUTO_EJECT, YesNo.class, te.getConfigManager());

        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 9; x++) {
                this.addSlotToContainer(new AppEngSlot(ti, x + y * 9, 8 + x * 18, 17 + y * 18) {

                    @Override
                    public boolean isItemValid(ItemStack is) {
                        return ti.isItemValidForSlot(0, is);
                    }

                });
            }
        }
    }

    @Override
    public void detectAndSendChanges() {
        if (Platform.isServer()) {
            autoEjectSync.syncFromConfig();
        }
        standardDetectAndSendChanges();
    }

    public YesNo getAutoEject() {
        return autoEjectSync.get();
    }

    public void toggleAutoEject() {
        autoEjectSync.rotate(false);
    }

    @Override
    protected int getHeight() {
        return 166;
    }

    @Override
    /**
     * Overridden super.setupConfig to prevent setting up the fake slots
     */
    protected void setupConfig() {
        setupUpgrades();
    }

    @Override
    protected boolean supportCapacity() {
        return false;
    }

    @Override
    public int availableUpgrades() {
        return 3;
    }
}
