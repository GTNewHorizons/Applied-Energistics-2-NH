package thaumicenergistics.common.integration.tc;

import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.util.DimensionalCoord;
import thaumcraft.api.WorldCoordinates;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.visnet.TileVisNode;
import thaumcraft.api.visnet.VisNetHandler;
import thaumcraft.common.tiles.TileVisRelay;
import thaumicenergistics.common.parts.PartVisInterface;

public class VisProviderProxy extends TileVisNode {

    /**
     * How far vis can travel from the source. I think >.> TODO: Test vis range
     */
    private static final int VIS_RANGE = 1;

    private boolean consuming;

    /**
     * The interface associated with this source.
     */
    private final PartVisInterface visInterface;

    /**
     * Where in the world this provider is.
     */
    private final WorldCoordinates location;

    /**
     * What vis 'channel' does this node respond on?
     */
    private byte attunement = -1;

    public VisProviderProxy(final PartVisInterface parent) {
        // Set the interface
        this.visInterface = parent;

        // Get the location of the interface
        DimensionalCoord aeCoords = this.visInterface.getLocation();

        // Get the direction the interface is facing
        ForgeDirection face = this.visInterface.getSide();

        // Set the subtile's position to just infront of the interface.
        this.xCoord = aeCoords.x + face.offsetX;
        this.yCoord = aeCoords.y + face.offsetY;
        this.zCoord = aeCoords.z + face.offsetZ;
        this.worldObj = aeCoords.getWorld();
        this.location = new WorldCoordinates(this.xCoord, this.yCoord, this.zCoord, this.worldObj.provider.dimensionId);
    }

    /**
     * Updates should come from the source interface.
     */
    @Override
    public boolean canUpdate() {
        return true;
    }

    /**
     * Attempts to consume vis from the interface.
     */
    @Override
    public int consumeVis(final Aspect aspect, final int amountRequested) {
        // A loop in the relay network can route the same request back to this proxy.
        if (this.consuming || this.isInvalid()
                || !this.visInterface.isVisProvider()
                || this.visInterface.getRelay() == null)
            return 0;

        this.consuming = true;
        try {
            return this.visInterface.consumeVis(aspect, amountRequested);
        } finally {
            this.consuming = false;
        }
    }

    /**
     * Gets the attunement for this source.
     */
    @Override
    public byte getAttunement() {
        return this.attunement;
    }

    /**
     * Returns the location of the interface
     */
    @Override
    public WorldCoordinates getLocation() {
        return this.location;
    }

    /**
     * How far can vis travel from the interface?
     */
    @Override
    public int getRange() {
        return VisProviderProxy.VIS_RANGE;
    }

    @Override
    public boolean isSource() {
        // Thaumcraft checks this when removing the proxy after the interface clears its link.
        return true;
    }

    @Override
    public void updateEntity() {
        TileVisRelay relay = this.visInterface.getRelay();
        byte relayAttunement = relay == null ? -1 : relay.getAttunement();
        // Has the attunement changed?
        if (this.attunement != relayAttunement) {
            // Update our attunement
            this.attunement = relayAttunement;

            // Remove the node
            this.removeThisNode();

            // Mark for refresh
            this.nodeRefresh = true;

            // Re-register the node
            VisNetHandler.addSource(this.worldObj, this);
        }

        // Call super
        super.updateEntity();
    }
}
