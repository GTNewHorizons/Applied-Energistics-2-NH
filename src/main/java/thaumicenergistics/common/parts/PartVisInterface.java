package thaumicenergistics.common.parts;

import java.io.IOException;
import java.util.function.BiConsumer;

import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.ForgeEventFactory;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.implementations.items.IMemoryCard;
import appeng.api.implementations.items.MemoryCardMessages;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.networking.ticking.TickingRequest;
import appeng.api.parts.IPartCollisionHelper;
import appeng.api.parts.IPartRenderHelper;
import appeng.api.util.AEColor;
import appeng.api.util.DimensionalCoord;
import appeng.parts.PartBasicState;
import appeng.util.Platform;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.visnet.VisNetHandler;
import thaumcraft.common.tiles.TileVisRelay;
import thaumicenergistics.api.grid.IDigiVisSource;
import thaumicenergistics.client.textures.BlockTextureManager;
import thaumicenergistics.common.integration.tc.DigiVisSourceData;
import thaumicenergistics.common.integration.tc.VisLinkHandler;
import thaumicenergistics.common.integration.tc.VisLinkHelper;
import thaumicenergistics.common.integration.tc.VisProviderProxy;
import thaumicenergistics.common.registries.Renderers;

/**
 * Interfaces with a {@link TileVisRelay}.
 *
 * @author Nividica
 *
 */
public class PartVisInterface extends PartBasicState implements IGridTickable, IDigiVisSource {

    /**
     * NBT key for the unique ID
     */
    private static final String NBT_KEY_UID = "uid";

    /**
     * NBT key for if the interface is a source or not.
     */
    private static final String NBT_KEY_IS_PROVIDER = "isProvider";

    /**
     * NBT key for the source of this provider.
     */
    private static final String NBT_KEY_PROVIDER_SOURCE = "linkedSource";

    /**
     * The amount of time to display the color when not receiving updates
     */
    private static final int TIME_TO_CLEAR = 500;

    private static final int POWER_PER_REQUEST = 4;

    /**
     * Unique ID for this interface
     */
    private long UID;

    /**
     * The aspect color we are currently draining
     */
    private int visDrainingColor = 0;

    /**
     * The last time the color was refreshed.
     */
    private long lastColorUpdate = 0;

    /**
     * True if this end of the P2P is a vis provider.
     */
    private boolean isProvider = false;

    /**
     * If this end is a provider, this stores the source.
     */
    private final DigiVisSourceData visP2PSourceInfo = new DigiVisSourceData();

    /**
     * If this end is a provider, this interacts with the vis network.
     */
    private VisProviderProxy visProviderSubTile = null;

    public PartVisInterface(final ItemStack is) {
        super(is);
        this.getProxy().setIdlePowerUsage(0);
        this.UID = System.currentTimeMillis() ^ this.hashCode();
    }

    /**
     * How often should we tick?
     */
    @Override
    public TickingRequest getTickingRequest(final IGridNode node) {
        return new TickingRequest(30, 30, false, false);
    }

    /**
     * Called when the interface ticks
     */
    @Override
    public TickRateModulation tickingRequest(final IGridNode node, final int TicksSinceLastCall) {
        if (this.visDrainingColor != 0 && System.currentTimeMillis() - this.lastColorUpdate > TIME_TO_CLEAR) {
            this.setDrainColor(0);
        }

        if (this.isProvider) {
            if (!this.isP2PSourceValid() || this.getRelay() == null) {
                this.removeProvider();
            } else if (this.visProviderSubTile == null) {
                this.visProviderSubTile = new VisProviderProxy(this);
                VisNetHandler.addSource(this.getTile().getWorldObj(), this.visProviderSubTile);
            } else {
                this.visProviderSubTile.updateEntity();
            }
        }

        return TickRateModulation.SAME;
    }

    /**
     * Requests that the interface drain vis from the relay
     */
    protected int consumeVisFromVisNetwork(final Aspect digiVisAspect, final int amount) {
        TileVisRelay relay = this.getRelay();
        IGrid grid = this.getGrid();
        if (relay == null || grid == null) return 0;

        IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
        if (energy == null) return 0;
        double available = energy.extractAEPower(POWER_PER_REQUEST, Actionable.SIMULATE, PowerMultiplier.CONFIG);
        if (available < POWER_PER_REQUEST) return 0;

        // The grid charges a flat fee per successful request, regardless of the amount transferred.
        int received = relay.consumeVis(digiVisAspect, amount);
        if (received > 0) {
            energy.extractAEPower(POWER_PER_REQUEST, Actionable.MODULATE, PowerMultiplier.CONFIG);
        }
        return received;
    }

    private @Nullable PartVisInterface resolveInput(DigiVisSourceData link) {
        IDigiVisSource source = link.tryGetSource(this.getGrid());
        // Linking two outputs could send a vis request back to its starting point.
        if (source instanceof PartVisInterface input && input != this && !input.isVisProvider()) {
            return input;
        }
        return null;
    }

    /** Checks whether the link points to another interface in input mode on the same grid. */
    public boolean isP2PSourceValid() {
        return this.resolveInput(this.visP2PSourceInfo) != null;
    }

    /**
     * Sets the color we are draining.
     */
    private void setDrainColor(final int color) {
        if (color != 0) {
            long now = System.currentTimeMillis();
            if (color == this.visDrainingColor) {
                this.lastColorUpdate = now;
                return;
            }
            if (now - this.lastColorUpdate <= TIME_TO_CLEAR / 2) return;
            this.lastColorUpdate = now;
        }
        this.visDrainingColor = color;
        this.getHost().markForUpdate();
    }

    private void removeProvider() {
        if (this.visProviderSubTile == null) return;
        this.visProviderSubTile.invalidate();
        this.visProviderSubTile = null;
    }

    @Override
    public void removeFromWorld() {
        this.removeProvider();
        super.removeFromWorld();
    }

    /**
     * Drains vis from either the vis relay network, or from the p2p source.
     */
    @Override
    public int consumeVis(final @NonNull Aspect digiVisAspect, final int amount) {
        if (!this.getProxy().isActive()) return 0;

        int received;
        if (this.isProvider) {
            PartVisInterface input = this.resolveInput(this.visP2PSourceInfo);
            if (input == null) return 0;
            received = input.consumeVis(digiVisAspect, amount);
        } else {
            received = this.consumeVisFromVisNetwork(digiVisAspect, amount);
        }

        if (received > 0) this.setDrainColor(digiVisAspect.getColor());
        return received;
    }

    /** Returns the relay facing this interface, or {@code null} if none matches. */
    public @Nullable TileVisRelay getRelay() {
        TileEntity host = this.getTile();
        if (host == null) return null;
        World world = host.getWorldObj();
        if (world == null) return null;

        ForgeDirection face = this.getSide();
        TileEntity tile = world
                .getTileEntity(host.xCoord + face.offsetX, host.yCoord + face.offsetY, host.zCoord + face.offsetZ);
        return tile instanceof TileVisRelay relay && !relay.isInvalid() && relay.orientation == face.ordinal() ? relay
                : null;
    }

    /**
     * @return the unique ID for this interface
     */
    @Override
    public long getUID() {
        return this.UID;
    }

    /** Returns true when this interface acts as the output of a vis tunnel. */
    public Boolean isVisProvider() {
        return this.isProvider;
    }

    /**
     * If this end is a provider, the source it draws from.
     */
    public DigiVisSourceData getP2PSourceData() {
        return this.visP2PSourceInfo;
    }

    /** Counts devices on this grid whose saved links point to this interface. */
    public int countLinkedDevices() {
        IGrid grid = this.getGrid();
        return grid == null ? 0 : VisLinkHelper.countLinkedDevices(grid, this);
    }

    /** Reports each resolved link on this grid in source-to-consumer order. */
    public static void addVisLinks(final IGrid grid, final BiConsumer<DimensionalCoord, DimensionalCoord> out) {
        VisLinkHelper.addVisLinks(grid, out);
    }

    @Override
    public @Nullable IGrid getGrid() {
        IGridNode gridNode = this.getGridNode();
        if (gridNode == null) return null;
        return gridNode.getGrid();
    }

    @Override
    protected boolean useMemoryCard(EntityPlayer player) {
        final ItemStack hand = player.inventory.getCurrentItem();
        if (hand == null || !(hand.getItem() instanceof IMemoryCard memoryCard)) return false;

        // Client-side interaction must succeed so AE2 sends the part interaction packet, but only the server may
        // mutate the authoritative held stack and part state.
        if (Platform.isClient()) return true;

        if (ForgeEventFactory.onItemUseStart(player, hand, 1) <= 0) return false;

        if (player.isSneaking()) {
            DigiVisSourceData data = new DigiVisSourceData(this);
            memoryCard.setMemoryCardContents(hand, DigiVisSourceData.SOURCE_UNLOC_NAME, data.writeToNBT());
            memoryCard.notifyUser(player, MemoryCardMessages.SETTINGS_SAVED);
            this.visP2PSourceInfo.clearData();
        } else if (!VisLinkHandler.applyCard(
                player,
                memoryCard,
                hand,
                this.visP2PSourceInfo,
                this.isProvider,
                candidate -> this.resolveInput(candidate) != null)) {
                    return true;
                }

        // Thaumcraft checks isSource() while removing the node.
        if (!this.visP2PSourceInfo.hasSourceData()) this.removeProvider();
        this.isProvider = this.visP2PSourceInfo.hasSourceData();
        this.saveChanges();
        return true;
    }

    @Override
    public void writeToNBT(NBTTagCompound data) {
        super.writeToNBT(data);

        data.setLong(NBT_KEY_UID, this.UID);
        if (this.isProvider) {
            data.setBoolean(NBT_KEY_IS_PROVIDER, true);
            this.visP2PSourceInfo.writeToNBT(data, NBT_KEY_PROVIDER_SOURCE);
        } else {
            data.removeTag(NBT_KEY_IS_PROVIDER);
            data.removeTag(NBT_KEY_PROVIDER_SOURCE);
        }
    }

    /**
     * Reads the interface data from the tag
     */
    @Override
    public void readFromNBT(final NBTTagCompound data) {
        this.removeProvider();
        super.readFromNBT(data);

        if (data.hasKey(NBT_KEY_UID)) this.UID = data.getLong(NBT_KEY_UID);
        this.isProvider = data.getBoolean(NBT_KEY_IS_PROVIDER);
        if (this.isProvider) {
            this.visP2PSourceInfo.readFromNBT(data, NBT_KEY_PROVIDER_SOURCE);
        } else {
            this.visP2PSourceInfo.clearData();
        }
    }

    private static final String NBT_KEY_OWNER = "Owner";

    @Override
    public void addToWorld() {
        super.addToWorld();

        // For back compatibility
        NBTTagCompound data = this.getItemStack().getTagCompound();
        if (data != null && data.hasKey(NBT_KEY_OWNER)) {
            int ownerID = data.getInteger(NBT_KEY_OWNER);
            this.getProxy().getNode().setPlayerID(ownerID);
        }
    }

    /**
     * Sends data to the client
     */
    @Override
    public void writeToStream(final ByteBuf data) throws IOException {
        // Call super
        super.writeToStream(data);

        // Write the drain color
        data.writeInt(this.visDrainingColor);
    }

    /**
     * Reads server-sent data
     */
    @Override
    public boolean readFromStream(final ByteBuf data) throws IOException {
        boolean redraw = false;

        // Call super
        redraw |= super.readFromStream(data);

        // Cache old color
        int oldColor = this.visDrainingColor;

        // Read the drain color
        this.visDrainingColor = data.readInt();

        // Redraw if colors changed
        redraw |= (this.visDrainingColor != oldColor);

        return redraw;
    }

    /**
     * How far to extend the cable.
     */
    @Override
    public int cableConnectionRenderTo() {
        return 2;
    }

    /**
     * Hit boxes.
     */
    @Override
    public void getBoxes(final IPartCollisionHelper helper) {
        // Face
        helper.addBox(6.0F, 6.0F, 15.0F, 10.0F, 10.0F, 16.0F);

        // Mid
        helper.addBox(4.0D, 4.0D, 14.0D, 12.0D, 12.0D, 15.0D);

        // Back
        helper.addBox(5.0D, 5.0D, 13.0D, 11.0D, 11.0D, 14.0D);
    }

    @Override
    public IIcon getBreakingTexture() {
        return BlockTextureManager.VIS_RELAY_INTERFACE.getTextures()[0];
    }

    /**
     * Produces a small amount of light.
     */
    @Override
    public int getLightLevel() {
        return 8;
    }

    @SideOnly(Side.CLIENT)
    private static void renderInventoryBusLights(final IPartRenderHelper helper, final RenderBlocks renderer) {
        // Set color to white
        helper.setInvColor(0xFFFFFF);

        IIcon busColorTexture = BlockTextureManager.BUS_COLOR.getTextures()[0];

        IIcon sideTexture = BlockTextureManager.BUS_COLOR.getTextures()[2];

        helper.setTexture(busColorTexture, busColorTexture, sideTexture, sideTexture, busColorTexture, busColorTexture);

        // Rend the box
        helper.renderInventoryBox(renderer);

        // Set the brightness
        Tessellator.instance.setBrightness(Renderers.PART_ACTIVE_FACE_BRIGHTNESS);

        helper.setInvColor(AEColor.Transparent.blackVariant);

        IIcon lightTexture = BlockTextureManager.BUS_COLOR.getTextures()[1];

        // Render the lights
        helper.renderInventoryFace(lightTexture, ForgeDirection.UP, renderer);
        helper.renderInventoryFace(lightTexture, ForgeDirection.DOWN, renderer);
        helper.renderInventoryFace(lightTexture, ForgeDirection.NORTH, renderer);
        helper.renderInventoryFace(lightTexture, ForgeDirection.EAST, renderer);
        helper.renderInventoryFace(lightTexture, ForgeDirection.SOUTH, renderer);
        helper.renderInventoryFace(lightTexture, ForgeDirection.WEST, renderer);
    }

    /**
     * Draws the interface in the inventory.
     */
    @Override
    @SideOnly(Side.CLIENT)
    public void renderInventory(final IPartRenderHelper helper, final RenderBlocks renderer) {
        IIcon side = BlockTextureManager.VIS_RELAY_INTERFACE.getTextures()[2];
        helper.setTexture(side, side, side, BlockTextureManager.VIS_RELAY_INTERFACE.getTexture(), side, side);

        // Face
        helper.setBounds(6.0F, 6.0F, 15.0F, 10.0F, 10.0F, 16.0F);
        helper.renderInventoryBox(renderer);

        // Mid
        helper.setBounds(4.0F, 4.0F, 14.0F, 12.0F, 12.0F, 15.0F);
        helper.renderInventoryBox(renderer);

        // Back
        helper.setBounds(5.0F, 5.0F, 13.0F, 11.0F, 11.0F, 14.0F);
        renderInventoryBusLights(helper, renderer);
    }

    @SideOnly(Side.CLIENT)
    private void renderStaticBusLights(final int x, final int y, final int z, final IPartRenderHelper helper,
            final RenderBlocks renderer) {
        IIcon busColorTexture = BlockTextureManager.BUS_COLOR.getTextures()[0];

        IIcon sideTexture = BlockTextureManager.BUS_COLOR.getTextures()[2];

        helper.setTexture(busColorTexture, busColorTexture, sideTexture, sideTexture, busColorTexture, busColorTexture);

        // Render the box
        helper.renderBlock(x, y, z, renderer);

        // Are we active?
        if (this.isActive()) {
            // Set the brightness
            Tessellator.instance.setBrightness(Renderers.PART_ACTIVE_FACE_BRIGHTNESS);

            // Set the color to match the cable
            Tessellator.instance.setColorOpaque_I(this.host.getColor().blackVariant);
        } else {
            // Set the color to black
            Tessellator.instance.setColorOpaque_I(0);
        }

        IIcon lightTexture = BlockTextureManager.BUS_COLOR.getTextures()[1];

        // Render the lights
        helper.renderFace(x, y, z, lightTexture, ForgeDirection.UP, renderer);
        helper.renderFace(x, y, z, lightTexture, ForgeDirection.DOWN, renderer);
        helper.renderFace(x, y, z, lightTexture, ForgeDirection.NORTH, renderer);
        helper.renderFace(x, y, z, lightTexture, ForgeDirection.EAST, renderer);
        helper.renderFace(x, y, z, lightTexture, ForgeDirection.SOUTH, renderer);
        helper.renderFace(x, y, z, lightTexture, ForgeDirection.WEST, renderer);
    }

    /**
     * Draws the interface in the world.
     */
    @Override
    @SideOnly(Side.CLIENT)
    public void renderStatic(final int x, final int y, final int z, final IPartRenderHelper helper,
            final RenderBlocks renderer) {
        Tessellator tessellator = Tessellator.instance;

        IIcon side = BlockTextureManager.VIS_RELAY_INTERFACE.getTextures()[2];
        helper.setTexture(side, side, side, BlockTextureManager.VIS_RELAY_INTERFACE.getTexture(), side, side);

        // Face
        helper.setBounds(6.0F, 6.0F, 15.0F, 10.0F, 10.0F, 16.0F);
        helper.renderBlock(x, y, z, renderer);

        // Mid
        helper.setBounds(4.0F, 4.0F, 14.0F, 12.0F, 12.0F, 15.0F);
        helper.renderBlock(x, y, z, renderer); // Mid face

        if (this.visDrainingColor != 0) {
            tessellator.setColorOpaque_I(this.visDrainingColor);
            helper.renderFace(
                    x,
                    y,
                    z,
                    BlockTextureManager.VIS_RELAY_INTERFACE.getTextures()[1],
                    ForgeDirection.SOUTH,
                    renderer);
        }

        // Back (facing bus)
        helper.setBounds(5.0F, 5.0F, 13.0F, 11.0F, 11.0F, 14.0F);
        this.renderStaticBusLights(x, y, z, helper, renderer);
    }
}
