package thaumicenergistics.common.integration;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;

import com.gtnewhorizon.gtnhlib.util.ServerThreadUtil;

import appeng.api.networking.storage.IStackWatcher;
import appeng.api.networking.storage.IStackWatcherHost;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.stacks.AEKey;
import appeng.me.GridAccessException;
import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.ILuaObject;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import thaumcraft.api.aspects.Aspect;
import thaumicenergistics.common.storage.AEEssentiaKey;
import thaumicenergistics.common.tiles.TileEssentiaProvider;

/**
 * Treats an Essentia Provider as a ComputerCraft peripheral.
 *
 * @author Nividica
 *
 */
public class EssentiaProviderPeripheral implements IPeripheral, IEssentiaProviderWatcher {

    private static enum CCEvents {

        /**
         * A watched for aspect has changed amounts.
         */
        AspectUpdate(1),

        /**
         * The provider has powered on or off.
         */
        PowerChange(2),

        /**
         * The computer has detached from the peripheral, or the peripheral has detached from the provider.
         */
        Detached(3);

        /**
         * ID of the event passed into CC
         */
        public final int eventID;

        private CCEvents(final int ID) {
            this.eventID = ID;
        }
    }

    private static class CCHelpObject implements ILuaObject {

        /**
         * Singleton
         */
        private static CCHelpObject INSTANCE;

        /**
         * Private constructor
         */
        private CCHelpObject() {}

        /**
         * Returns the help object.
         */
        public static CCHelpObject Instance() {
            if (CCHelpObject.INSTANCE == null) {
                CCHelpObject.INSTANCE = new CCHelpObject();
            }

            return CCHelpObject.INSTANCE;
        }

        @Override
        public Object[] callMethod(final ILuaContext context, final int method, final Object[] arguments)
                throws LuaException, InterruptedException {
            String helpText = null;

            if (method == 6) {
                helpText = "\nEvent name: essentia" + "\nEvent Structure: [Index] [Arg1] [Arg2]\n"
                        + "\nEssentia Event:[1] [aspectName] [changeAmount]\n"
                        + "Power Event:   [2] [true(on)|false(off)]\n"
                        + "Detach Event:  [3]\n"
                        + "\nExample:\n"
                        + "event = { os.pullEvent(\"essentia\") }\n";
            } else {
                // Determine which method was called.
                switch (CCMethods.VALUES[method]) {
                    case isOnline:
                        helpText = "\nNo arguments.\n"
                                + "Returns true if the provider is powered on and connected, false otherwise.\n"
                                + "\nExample:\n"
                                + "if( ep.isOnline() ) then\n";
                        break;

                    case getAspects:
                        helpText = "\nNo arguments.\n"
                                + "Returns the name then the amount of each essentia type stored.\n"
                                + "Note: You will probably want to wrap the results into a table.\n"
                                + "\nExample:\n"
                                + "essTable = {ep.getAspects()}\n"
                                + "name = essTable[1]\n"
                                + "amount = essTable[2]\n";
                        break;

                    case getAmount:
                        helpText = "\nArguments: AspectName1, AspectName2, ...\n"
                                + "Returns the amount(s) of essentia stored in the system for the specified aspect(s).\n"
                                + "\nExample:\n"
                                + "ordoAmt = ep.getAmount(\"ordo\")\n"
                                + "ordoAmt, metoAmt = ep.getAmount(\"ordo\",\"meto\")\n";
                        break;

                    case registerAsWatcher:
                        helpText = "\nOptional Arguments: AspectName1, AspectName2, ...\n"
                                + "Registers this computer for essentia events. When essentia amounts on the network changes, this computer will receive a notification event.\n"
                                + "If aspect arguments are provided, only events for those aspects will be generated. If no arguments are provided, any change will generate an event.\n"
                                + "Note: Run help.events() for details about the events.\n"
                                + "\nExamples:\n"
                                + "ep.registerAsWatcher()\n"
                                + "ep.registerAsWatcher(\"ordo\")\n"
                                + "ep.registerAsWatcher(\"ordo\",\"meto\")\n";
                        break;

                    case unregisterAsWatcher:
                        helpText = "\nOptional Arguments: AspectName1, AspectName2, ...\n"
                                + "Unregisters this computer for essentia events.\n"
                                + "If aspect arguments are provided, only unregister for those aspects. If no arguments are provided, unregister for all.\n"
                                + "\nExamples:\n"
                                + "ep.unregisterAsWatcher()\n"
                                + "ep.unregisterAsWatcher(\"ordo\")\n"
                                + "ep.unregisterAsWatcher(\"meto\",\"ordo\")\n";
                        break;

                    case help:
                        helpText = "\nDisplays help for the following:\n"
                                + StringUtils.join("()\n", this.getMethodNames())
                                + "()\n";
                        break;
                }
            }

            return new Object[] { helpText };
        }

        @Override
        public String[] getMethodNames() {
            int staticLen = CCMethods.NAMES.length;

            String[] names = new String[staticLen + 1];

            System.arraycopy(CCMethods.NAMES, 0, names, 0, staticLen);

            names[staticLen] = "events";

            return names;
        }
    }

    private static enum CCMethods {

        /**
         * Is the provider active and online?
         */
        isOnline,

        /**
         * Gets the list of aspects stored in the network. Stored in pairs of (name,amount)
         */
        getAspects,

        /**
         * Gets how much of the specified essentias are in the network. Args: Param array of aspect names
         */
        getAmount,

        /**
         * Register for network changes Args: aspect names, can be null for all aspects
         */
        registerAsWatcher,

        /**
         * Unregister for network changes Args: aspect names, can be null for all aspects
         */
        unregisterAsWatcher,

        /**
         * Gets help object.
         */
        help;

        /**
         * List of methods.
         */
        public static final EssentiaProviderPeripheral.CCMethods[] VALUES;

        /**
         * List of LUA method names.
         */
        public static final String[] NAMES;

        /**
         * Static initializer block to ensure VALUES and NAMES maintains order
         */
        static {
            // Cache the values
            VALUES = CCMethods.values();

            // Create the array
            NAMES = new String[CCMethods.VALUES.length];

            // Populate the array
            for (int i = 0; i < CCMethods.NAMES.length; ++i) {
                CCMethods.NAMES[i] = CCMethods.VALUES[i].name();
            }
        }
    }

    private class EssentiaWatcher implements IStackWatcherHost {

        /**
         * Computers that are listening for specific updates. The Boolean value specifies if the computer is watching
         * for all changes(false) or specific aspects(true)
         */
        private final HashMap<IComputerAccess, Boolean> computerWatchers;

        /**
         * A mapping of Aspect->Computer(s).
         */
        private final HashMap<Aspect, Set<IComputerAccess>> aspectWatchers;

        /**
         * Computers watching for any change.
         */
        private final HashSet<IComputerAccess> anyWatchers;

        /**
         * Used to ensure concurrency.
         */
        private final Object threadLock = new Object();

        private @Nullable IStorageGrid watchedGrid;
        private @Nullable IStackWatcher stackWatcher;

        private final Map<AEKey, Long> lastAmounts = new HashMap<>();

        public EssentiaWatcher() {
            // Setup the lists
            this.computerWatchers = new HashMap<IComputerAccess, Boolean>();
            this.aspectWatchers = new HashMap<Aspect, Set<IComputerAccess>>();
            this.anyWatchers = new HashSet<IComputerAccess>();
        }

        public void addComputerWatch(final IComputerAccess computer, final @Nullable Set<Aspect> aspectsOfInterest)
                throws LuaException, InterruptedException {
            synchronized (this.threadLock) {
                if (this.computerWatchers.containsKey(computer)) {
                    if (this.computerWatchers.get(computer)) {
                        this.removeComputerWatcher(computer);
                    }
                }

                boolean specificWatches = false;
                if (((aspectsOfInterest != null) && (aspectsOfInterest.size() > 0))) {
                    specificWatches = true;

                    for (Aspect watchAspect : aspectsOfInterest) {
                        if (!this.aspectWatchers.containsKey(watchAspect)) {
                            this.aspectWatchers.put(watchAspect, new HashSet<IComputerAccess>());
                        }

                        this.aspectWatchers.get(watchAspect).add(computer);
                    }
                } else {
                    this.anyWatchers.add(computer);
                }

                this.computerWatchers.put(computer, specificWatches);
            }
            this.updateWatchedGrid();
        }

        @Override
        public void updateWatcher(final IStackWatcher newWatcher) {
            this.lastAmounts.clear();
            if (this.watchedGrid != null) {
                this.watchedGrid.getInventory().forEachAmount((key, amount) -> {
                    if (key instanceof AEEssentiaKey) {
                        this.lastAmounts.put(key, amount);
                    }
                });
            }
            newWatcher.watchAll(true);
        }

        private void updateWatchedGrid() {
            final IStorageGrid grid = EssentiaProviderPeripheral.this.getProviderStorageGrid();
            if (grid == null || grid == this.watchedGrid) {
                return;
            }
            this.stopReceiving();
            this.watchedGrid = grid;
            this.stackWatcher = grid.createStackWatcher(this);
        }

        private void stopReceiving() {
            if (this.watchedGrid != null && this.stackWatcher != null) {
                this.watchedGrid.destroyStackWatcher(this.stackWatcher);
            }
            this.watchedGrid = null;
            this.stackWatcher = null;
            this.lastAmounts.clear();
        }

        private boolean hasComputers() {
            synchronized (this.threadLock) {
                return !this.computerWatchers.isEmpty();
            }
        }

        public void onProviderBroken() {
            synchronized (this.threadLock) {
                this.anyWatchers.clear();
                this.aspectWatchers.clear();
                this.computerWatchers.clear();
            }
            this.stopReceiving();
        }

        @Override
        public void onStackChange(final AEKey what, final long amount) {
            if (!(what instanceof AEEssentiaKey essentia)) {
                return;
            }

            TileEssentiaProvider provider = EssentiaProviderPeripheral.this.getProvider();
            if (provider == null) {
                this.onProviderBroken();
                return;
            }

            IStorageGrid providerGrid;
            try {
                providerGrid = provider.getProxy().getStorage();
            } catch (GridAccessException e) {
                providerGrid = null;
            }

            if (!this.hasComputers() || providerGrid != this.watchedGrid) {
                this.stopReceiving();
                return;
            }

            final Long previous = this.lastAmounts.put(what, amount);
            final long change = amount - (previous == null ? 0 : previous);
            if (amount == 0) {
                this.lastAmounts.remove(what);
            }

            if (change == 0 || !provider.isActive()) {
                return;
            }

            // Sending an event takes a lock that a detaching computer holds while it waits for threadLock.
            final Set<IComputerAccess> interestedComputers;
            synchronized (this.threadLock) {
                interestedComputers = new HashSet<>(this.anyWatchers);
                final Set<IComputerAccess> specificWatchers = this.aspectWatchers.get(essentia.getAspect());
                if (specificWatchers != null) {
                    interestedComputers.addAll(specificWatchers);
                }
            }

            for (IComputerAccess computer : interestedComputers) {
                try {
                    EssentiaProviderPeripheral.this
                            .sendEvent(computer, CCEvents.AspectUpdate, essentia.getAspect().getName(), change);
                } catch (Exception e) {
                    this.removeComputerWatcher(computer);
                }
            }
        }

        public void removeComputerWatcher(final IComputerAccess computer) {
            synchronized (this.threadLock) {
                if (this.computerWatchers.containsKey(computer)) {
                    if (this.computerWatchers.get(computer)) {
                        for (Set<IComputerAccess> watchSet : this.aspectWatchers.values()) {
                            watchSet.remove(computer);
                        }
                    } else {
                        this.anyWatchers.remove(computer);
                    }

                    this.computerWatchers.remove(computer);
                }
            }
            // onStackChange stops watching on the server thread once no computer is left.
        }
    }

    /**
     * Name of the peripheral.
     */
    private static final String CC_PERIPHERAL_NAME = "EssentiaProvider";

    /**
     * Name of the event to pass into CC.
     */
    private static final String CC_EVENT_NAME = "essentia";

    /**
     * Maps an aspects name to an Aspect.
     */
    private static final Hashtable<String, Aspect> aspectNameReverseMap = new Hashtable<String, Aspect>();

    /**
     * What world is the provider in?
     */
    private final WeakReference<World> epWorld;

    /**
     * Where in the world is the provider?
     */
    private final int epX, epY, epZ;

    /**
     * Watches the network for essentia changes.
     */
    private final EssentiaWatcher watcher;

    /**
     * Computers attached to this peripheral.
     */
    private final HashSet<IComputerAccess> attachedComputers = new HashSet<IComputerAccess>();

    /**
     * True if the peripheral is listening to the provider.
     */
    private boolean isRegisteredAsBlockListener = false;

    public EssentiaProviderPeripheral(final World world, final int x, final int y, final int z) {
        // Mark the world
        this.epWorld = new WeakReference<World>(world);

        // Mark the position
        this.epX = x;
        this.epY = y;
        this.epZ = z;

        // Create the watcher
        this.watcher = new EssentiaWatcher();

        // Setup the block listener
        this.getProvider();
    }

    @SuppressWarnings("null")
    private Object[] ccGetAmount(final Object[] args) throws LuaException, InterruptedException {
        List<Aspect> aspects = this.getAspectsFromArguments(args);

        return callOnServerThread(() -> this.getAmounts(aspects));
    }

    private Object[] getAmounts(final List<Aspect> aspects) {
        TileEssentiaProvider provider = this.getProvider();

        Object[] results = new Object[aspects.size()];

        boolean providerActive = (provider != null ? provider.isActive() : false);

        for (int index = 0; index < results.length; ++index) {
            if (providerActive) {
                results[index] = provider.getAspectAmountInNetwork(aspects.get(index));
            } else {
                results[index] = 0;
            }
        }

        return results;
    }

    private Object[] ccGetAspects() throws LuaException, InterruptedException {
        return callOnServerThread(this::getStoredAspects);
    }

    private Object @Nullable [] getStoredAspects() {
        final IStorageGrid grid = this.getProviderStorageGrid();
        if (grid == null) {
            return null;
        }

        final List<Object> ccList = new ArrayList<>();
        grid.getInventory().forEachAmount((key, amount) -> {
            if (key instanceof AEEssentiaKey essentia) {
                ccList.add(essentia.getAspect().getName());
                ccList.add(amount);
            }
        });

        return ccList.isEmpty() ? null : ccList.toArray();
    }

    private static <T> T callOnServerThread(final Callable<T> task) throws InterruptedException {
        try {
            return ServerThreadUtil.callFromMainThread(task).get();
        } catch (ExecutionException e) {
            throw new RuntimeException(e.getCause());
        }
    }

    private Object[] ccGetOnline() throws LuaException, InterruptedException {
        return new Object[] { callOnServerThread(this::isProviderAvailable) };
    }

    private boolean ccRegisterAsWatcher(final IComputerAccess computer, final Object[] args)
            throws LuaException, InterruptedException {
        final Set<Aspect> aspects = args != null && args.length > 0 ? new HashSet<>(this.getAspectsFromArguments(args))
                : null;

        return callOnServerThread(() -> {
            if (!this.isProviderAvailable()) {
                return false;
            }
            this.watcher.addComputerWatch(computer, aspects);
            return true;
        });
    }

    /**
     * Gets an aspect based on its friendly name.
     *
     * @param name
     * @return
     */
    private Aspect getAspectFromName(final String name) {
        // Get the name, in lowercase
        String aspectName = name.toLowerCase();

        // Does the map contain this entry?
        if (EssentiaProviderPeripheral.aspectNameReverseMap.contains(aspectName)) {
            // Get the aspect
            return EssentiaProviderPeripheral.aspectNameReverseMap.get(aspectName);
        }

        // Search all aspects
        for (Aspect searchAspect : Aspect.aspects.values()) {
            // Do the names match?
            if (searchAspect.getName().equalsIgnoreCase(aspectName)) {
                // Update the map
                EssentiaProviderPeripheral.aspectNameReverseMap.put(aspectName, searchAspect);

                // Break the search
                return searchAspect;
            }
        }

        return null;
    }

    /**
     * Gets a list of aspects based on the arguments passed in from the computer.
     *
     * @param args
     * @return
     * @throws LuaException
     * @throws InterruptedException
     */
    private List<Aspect> getAspectsFromArguments(final Object[] args) throws LuaException, InterruptedException {
        // Ensure there are arguments
        if ((args == null) || (args.length == 0)) {
            throw new LuaException("Expected argument: <string>AspectName");
        }

        List<Aspect> results = new ArrayList<Aspect>();

        // For each argument, attempt to get the aspect
        for (Object arg : args) {
            // Ensure the argument is a string
            if (arg instanceof String) {
                // The aspect to look up
                Aspect aspect = this.getAspectFromName((String) arg);

                // Was an aspect found?
                if (aspect != null) {
                    // Add to the results
                    results.add(aspect);
                } else {
                    throw new LuaException(String.format("Invalid aspect name '%s'", arg));
                }
            } else {
                throw new LuaException(String.format("Invalid argument '%s'", arg));
            }
        }

        return results;
    }

    /**
     * Returns true if a provider is found, and it is powered up
     *
     * @return
     */
    private boolean isProviderAvailable() {
        TileEssentiaProvider provider = this.getProvider();
        return (provider != null ? provider.isActive() : false);
    }

    /**
     * Attempts to get the Essentia Provider
     *
     * @return
     */
    TileEssentiaProvider getProvider() {
        // Attempt to get the world
        World world;
        if ((this.epWorld == null) || ((world = this.epWorld.get()) == null)) {
            return null;
        }

        // Get the tile entity at the recorded location
        TileEntity te = world.getTileEntity(this.epX, this.epY, this.epZ);

        // Is the entity a provider?
        if (te instanceof TileEssentiaProvider) {
            // Is the peripheral registered as a block watcher?
            if (!this.isRegisteredAsBlockListener) {
                // Register
                ((TileEssentiaProvider) te).registerBlockWatcher(this);
                this.isRegisteredAsBlockListener = true;
            }

            // Return the provider
            return (TileEssentiaProvider) te;
        }

        return null;
    }

    @Nullable
    IStorageGrid getProviderStorageGrid() {
        TileEssentiaProvider provider = this.getProvider();

        if (provider == null || !provider.isActive()) {
            return null;
        }

        try {
            return provider.getActionableNode().getGrid().getCache(IStorageGrid.class);
        } catch (NullPointerException npe) {
            return null;
        }
    }

    /**
     * Sends an event to the specified computer
     *
     * @param computer
     * @param event
     * @param additionalData
     */
    void sendEvent(final IComputerAccess computer, final CCEvents event, final Object... additionalData) {
        // Create the arguments
        Object[] args = new Object[(additionalData == null ? 1 : 1 + additionalData.length)];

        // Set the ID
        args[0] = event.eventID;

        // Copy the rest of the data
        if (additionalData != null) {
            System.arraycopy(additionalData, 0, args, 1, additionalData.length);
        }

        computer.queueEvent(EssentiaProviderPeripheral.CC_EVENT_NAME, args);
    }

    @Override
    public void attach(final IComputerAccess computer) {
        // Add to the attach list
        this.attachedComputers.add(computer);
    }

    @Override
    public Object[] callMethod(final IComputerAccess computer, final ILuaContext context, final int method,
            final Object[] arguments) throws LuaException, InterruptedException {
        Object[] results = null;

        // Determine which method was called.
        switch (CCMethods.VALUES[method]) {
            case isOnline:
                results = this.ccGetOnline();
                break;

            case getAspects:
                results = this.ccGetAspects();
                break;

            case getAmount:
                results = this.ccGetAmount(arguments);
                break;

            case registerAsWatcher:
                results = new Object[] { this.ccRegisterAsWatcher(computer, arguments) };
                break;

            case unregisterAsWatcher:
                this.watcher.removeComputerWatcher(computer);
                results = new Object[] { true };
                break;
            case help:
                results = new Object[] { CCHelpObject.Instance() };
                break;
        }

        return results;
    }

    @Override
    public void detach(final IComputerAccess computer) {
        // Remove from the list
        this.attachedComputers.remove(computer);

        // Remove the computer from the watcher
        this.watcher.removeComputerWatcher(computer);

        // Send the detach event
        this.sendEvent(computer, CCEvents.Detached);
    }

    @Override
    public boolean equals(final IPeripheral other) {
        return this == other;
    }

    @Override
    public boolean equals(final Object other) {

        return super.equals(other);
    }

    @Override
    public String[] getMethodNames() {
        return CCMethods.NAMES;
    }

    @Override
    public String getType() {
        return EssentiaProviderPeripheral.CC_PERIPHERAL_NAME;
    }

    @Override
    public int hashCode() {
        return super.hashCode();
    }

    @Override
    public void onProviderBroken() {
        // No longer registered
        this.isRegisteredAsBlockListener = false;

        // Inform any attached computers that the link is going down
        for (IComputerAccess computer : this.attachedComputers) {
            this.sendEvent(computer, CCEvents.PowerChange, false);
        }
        this.watcher.onProviderBroken();
    }

    @Override
    public void onProviderPowerChange(final boolean isOnline) {
        // Inform computers that the power status changed
        for (IComputerAccess computer : this.attachedComputers) {
            this.sendEvent(computer, CCEvents.PowerChange, isOnline);
        }
    }
}
