package com.glodblock.github;

import net.minecraft.util.ResourceLocation;

import com.glodblock.github.common.Config;
import com.glodblock.github.crossmod.opencomputers.OCDriverInit;
import com.glodblock.github.crossmod.waila.WailaInit;
import com.glodblock.github.inventory.InventoryHandler;
import com.glodblock.github.loader.ChannelLoader;
import com.glodblock.github.loader.ItemAndBlockHolder;
import com.glodblock.github.loader.RecipeLoader;
import com.glodblock.github.proxy.CommonProxy;
import com.glodblock.github.util.FluidCellHandler;
import com.glodblock.github.util.ModAndClassUtil;

import appeng.api.AEApi;
import appeng.core.BuildTags;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.event.FMLMissingMappingsEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.registry.GameRegistry;

@Mod(
        modid = FluidCraft.MODID,
        version = FluidCraft.VERSION,
        name = FluidCraft.MODNAME,
        dependencies = "required-after:appliedenergistics2;after:waila;after:thaumicenergistics")
public class FluidCraft {

    public static final String MODID = "ae2fc";
    public static final String VERSION = BuildTags.VERSION;
    public static final String MODNAME = "AE2 Fluid Crafting";

    @Mod.Instance(MODID)
    public static FluidCraft INSTANCE;

    @SidedProxy(
            clientSide = "com.glodblock.github.proxy.ClientProxy",
            serverSide = "com.glodblock.github.proxy.CommonProxy",
            modId = FluidCraft.MODID)
    public static CommonProxy proxy;

    @Mod.EventHandler
    public static void preInit(FMLPreInitializationEvent event) {
        Config.run();
        ChannelLoader.INSTANCE.run();
        proxy.preInit(event);
    }

    @Mod.EventHandler
    public static void init(FMLInitializationEvent event) {
        if (ModAndClassUtil.OC) {
            OCDriverInit.run();
        }
        if (ModAndClassUtil.WAILA) {
            WailaInit.run();
        }
        proxy.init(event);
    }

    @Mod.EventHandler
    public static void postInit(FMLPostInitializationEvent event) {
        NetworkRegistry.INSTANCE.registerGuiHandler(FluidCraft.INSTANCE, new InventoryHandler());
        AEApi.instance().registries().cell().addCellHandler(new FluidCellHandler());
        ItemAndBlockHolder.loadSetting();

        if (!Config.removeRecipe) {
            RecipeLoader.INSTANCE.run();
        }
        if (!ModAndClassUtil.NEW_HORIZONS_CORE_MOD) {
            RecipeLoader.addTerminalCards();
            RecipeLoader.addInfiniteWaterCell();
        }
        RecipeLoader.runTerminalRecipe();
        RecipeLoader.addDisassembleRecipe();

        proxy.postInit(event);
    }

    @Mod.EventHandler
    public void onLoadComplete(FMLLoadCompleteEvent event) {
        proxy.onLoadComplete(event);
    }

    @Mod.EventHandler
    public void onMissingMappings(FMLMissingMappingsEvent event) {
        for (FMLMissingMappingsEvent.MissingMapping mapping : event.getAll()) {
            if (mapping.type != GameRegistry.Type.ITEM) continue;
            switch (mapping.name) {
                case "ae2wct:wirelessCraftingTerminal", "ae2fc:wirelessCraftingTerminal" -> mapping
                        .remap(ItemAndBlockHolder.WIRELESS_CRAFTING_TERM);
                case "ae2wct:infinityBoosterCard", "ae2fc:infinityBoosterCard" -> mapping
                        .remap(ItemAndBlockHolder.INFINITY_BOOSTER_CARD);
                case "ae2wct:magnetCard", "ae2fc:magnetCard" -> mapping.remap(ItemAndBlockHolder.MAGNET_CARD);
                case "ae2wct:infinityBoosterIcon", "ae2wct:boosterBG" -> mapping.ignore();
            }
        }
    }

    public static ResourceLocation resource(String path) {
        return new ResourceLocation(MODID, path);
    }
}
