package appeng.api.storage;

import net.minecraft.entity.player.EntityPlayer;

import appeng.api.networking.IGrid;
import appeng.items.contents.TerminalPins;

public interface ITerminalPins {

    TerminalPins getPins(EntityPlayer player);

    IGrid getGrid();
}
