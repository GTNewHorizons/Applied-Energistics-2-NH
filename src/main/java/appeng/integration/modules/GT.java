package appeng.integration.modules;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.AEApi;
import appeng.api.crafting.IPatternTargetKey;
import appeng.api.exceptions.ModNotInstalled;
import appeng.helpers.Reflected;
import appeng.integration.IIntegrationModule;
import appeng.integration.IntegrationHelper;
import appeng.integration.IntegrationRegistry;
import appeng.integration.IntegrationType;
import appeng.integration.abstraction.IGT;
import appeng.spatial.NBTSpatialHandler;
import cpw.mods.fml.common.Loader;
import gregtech.api.enums.GTValues;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.ColoredBlockContainer;
import gregtech.api.util.GTUtility;
import gregtech.common.items.ItemIntegratedCircuit;
import gregtech.crossmod.ae2.PatternTargetKey;

public class GT implements IIntegrationModule, IGT {

    private static final Pattern MACHINE_TAG = Pattern
            .compile("^\\[(LCR|EBF)(?: ([A-Z][A-Z0-9+]*))?(?: ([0-9]{1,2}))?(?: ([0-9]+))?\\]");

    @Reflected
    public static GT instance;

    @Reflected
    public GT() throws Throwable {
        IntegrationHelper.testClassExistence(this, gregtech.api.interfaces.tileentity.IEnergyConnected.class);
        String ver = Loader.instance().getIndexedModList().get("gregtech").getVersion();
        if (ver.contains("GT6-MC1710")) throw new ModNotInstalled("gregtech");
    }

    @Override
    public void init() throws Throwable {
        if (IntegrationRegistry.INSTANCE.isEnabled(IntegrationType.GT)) {
            AEApi.instance().partHelper().registerNewLayer(
                    "appeng.parts.layers.LayerIEnergyConnected",
                    "gregtech.api.interfaces.tileentity.IEnergyConnected");
        }
    }

    @Override
    public void postInit() {
        AEApi.instance().registries().movable().addHandler(new NBTSpatialHandler(IGregTechTileEntity.class));
    }

    @Override
    public boolean isGTMachine(TileEntity te) {
        return te instanceof IGregTechTileEntity;
    }

    @Override
    public int getGTMachineHash(TileEntity te) {
        IGregTechTileEntity igte = (IGregTechTileEntity) te;

        return te.hashCode() ^ (igte.canAccessData() ? 1 : 0);
    }

    @Override
    public boolean removeColor(EntityPlayer player, int x, int y, int z, ForgeDirection side) {
        return ColoredBlockContainer.getInstance(player, x, y, z, side).removeColor();
    }

    @Override
    public IPatternTargetKey getTaggedPatternTarget(String name) {
        final Matcher tag = MACHINE_TAG.matcher(name.toUpperCase(Locale.ROOT));
        if (!tag.find()) return null;

        final String machine = tag.group(1);
        final String tier = tag.group(2);
        long maxRecipeEUt = Long.MAX_VALUE;
        if (tier != null) {
            int index = 0;
            while (index < GTValues.VN.length && !tier.equalsIgnoreCase(GTValues.VN[index])) {
                index++;
            }
            if (index >= GTValues.VN.length || index >= GTValues.V.length) return null;
            maxRecipeEUt = GTValues.V[index];
        }

        final String circuitNumber = tag.group(3);
        final List<ItemStack> extraInputs;
        if (circuitNumber == null) {
            extraInputs = Collections.emptyList();
        } else {
            final int circuit = Integer.parseInt(circuitNumber);
            if (circuit > ItemIntegratedCircuit.MAX_CIRCUIT_NUMBER) return null;
            extraInputs = Collections.singletonList(GTUtility.getIntegratedCircuit(circuit));
        }

        final String heatText = tag.group(4);
        final boolean blastFurnace = machine.equals("EBF");
        if (blastFurnace ? heatText == null : heatText != null) return null;
        if (heatText != null && heatText.length() > 9) return null;

        final RecipeMap<?> map = blastFurnace ? RecipeMaps.blastFurnaceRecipes
                : RecipeMaps.multiblockChemicalReactorRecipes;
        try {
            final PatternTargetKey.MaxSpecialValue heatFilter = blastFurnace
                    ? new PatternTargetKey.MaxSpecialValue(Long.parseLong(heatText))
                    : null;
            return PatternTargetKey.ofSets(
                    Collections.singletonList(map),
                    maxRecipeEUt,
                    Collections.singletonList(extraInputs),
                    null,
                    heatFilter);
        } catch (NoClassDefFoundError ignored) {
            return null;
        }
    }
}
